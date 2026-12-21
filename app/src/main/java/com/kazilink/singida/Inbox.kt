package com.kazilink.singida

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.*
import kotlinx.coroutines.*
import androidx.lifecycle.compose.LifecycleStartEffect

fun chatId(a: String, b: String) = listOf(a, b).sorted().joinToString("_")

class Inbox(app: Application) : AndroidViewModel(app) {
    val me = requireNotNull(FirebaseAuth.getInstance().uid)
    val store = Local.open(app, me)
    val users = store.users()
    val chats = store.chats()
    val cloud = FirebaseFirestore.getInstance()
    val listeners = mutableListOf<ListenerRegistration>()
    var error by mutableStateOf("")
    var peer by mutableStateOf<String?>(null)

    private val watching = mutableSetOf<String>()
    private val repo = Repository(app, store, me, viewModelScope) { error = it }

    init {
        viewModelScope.launch {
            try {
                val publicKey = withContext(Dispatchers.IO) { Crypto.encode(Identity.get(app, me).public.encoded) }
                cloud.collection("users").document(me).update("publicKey", publicKey)
                    .addOnFailureListener { error = "Could not publish encryption key." }
            } catch (_: Exception) { error = "Encryption key unavailable." }
        }
        listeners += cloud.collection("chats").whereArrayContains("participants", me)
            .addSnapshotListener { snapshot, failure ->
                if (failure != null) error = "Unable to sync chats."
                snapshot?.documentChanges?.forEach { change ->
                    val doc = change.document
                    val other = (doc.get("participants") as? List<*>)?.firstOrNull { it != me } as? String
                        ?: return@forEach
                    if (watching.add(doc.id)) listeners += repo.watch(doc.reference, other)
                    viewModelScope.launch {
                        store.save(ChatEntity(doc.id, other,
                            doc.getTimestamp("lastMessageTime")?.toDate()?.time ?: 0,
                            doc.getLong("unread.$me") ?: 0, doc.getBoolean("typing.$other") == true,
                            doc.getString("lastMessageType").orEmpty()))
                    }
                }
            }
        viewModelScope.launch { store.queued().forEach { schedule(it) } }

        listeners += cloud.collection("users").addSnapshotListener { snapshot, failure ->
            if (failure != null) error = "Unable to sync users."
            viewModelScope.launch {
                snapshot?.documentChanges?.forEach { change ->
                    val doc = change.document
                    store.save(UserEntity(doc.id, doc.getString("name").orEmpty(),
                        doc.getString("email").orEmpty(), doc.getString("publicKey").orEmpty(),
                        doc.getBoolean("online") == true, doc.getTimestamp("lastSeen")?.toDate()?.time ?: 0, doc.getString("accountType").orEmpty()))
                }
            }
        }
    }

    private var typingJob: Job? = null
    private var typingChat: String? = null

    fun typing(chat: String, active: Boolean) {
        if (active && typingChat == null && typingJob?.isActive == true) return
        typingJob?.cancel()
        if (!active) {
            typingChat?.let { cloud.collection("chats").document(it).update("typing.$me", false) }
            typingChat = null
            return
        }
        typingJob = viewModelScope.launch {
            if (typingChat == null) {
                delay(200)
                typingChat = chat
                cloud.collection("chats").document(chat).update("typing.$me", true)
            }
            delay(3000)
            typing(chat, false)
        }
    }

    fun presence(online: Boolean) {
        val values = mutableMapOf<String, Any>("online" to online)
        if (!online) {
            values["lastSeen"] = FieldValue.serverTimestamp()
            typing("", false)
        }
        cloud.collection("users").document(me).update(values)
    }

    fun read(chat: String, ids: List<String>) {
        val ref = cloud.collection("chats").document(chat)
        ids.forEach { ref.collection("messages").document(it).update("status", "read") }
    }

    private fun schedule(message: MessageEntity) {
        SendWorker.enqueue(getApplication(), me, message.id)
    }

    fun change(message: MessageEntity, other: String, replacement: String?) {
        if (message.sender != me || message.deleted) return
        val ref = cloud.collection("chats").document(message.chat).collection("messages").document(message.id)
        viewModelScope.launch {
            try {
                val fields = mutableMapOf<String, Any>()
                if (replacement == null) {
                    fields["deleted"] = true
                    for (field in listOf("cipherText", "iv", "mediaUrl")) fields[field] = FieldValue.delete()
                } else {
                    val key = withTimeout(10000) { chatKey(getApplication(), store, me, other) }
                    fields.putAll(Crypto.seal(key, replacement.toByteArray(), "${message.chat}/${message.id}/$me"))
                    fields["editedAt"] = FieldValue.serverTimestamp()
                }
                ref.update(fields).addOnFailureListener { error = "Message update failed." }
            } catch (_: Exception) { error = "Cannot update message." }
        }
    }

    fun send(other: String, text: String, type: String = "text", path: String = "", duration: Long = 0) {
        if (type != "text" && (BuildConfig.CLOUD_NAME.isBlank() || BuildConfig.UPLOAD_PRESET.isBlank())) {
            error = "Configure Cloudinary before sending attachments."
            java.io.File(path).delete()
            return
        }
        val id = cloud.collection("chats").document().id
        val message = MessageEntity(id, chatId(me, other), me, text, System.currentTimeMillis(), "queued",
            type = type, url = path, duration = duration)
        viewModelScope.launch {
            store.save(message)
            schedule(message)
        }
    }

    fun open(other: String) {
        peer = other
        val members = listOf(me, other).sorted()
        val ref = cloud.collection("chats").document(chatId(me, other))
        ref.set(mapOf("participants" to members, "typing" to mapOf(me to false),
            "unread" to mapOf(me to 0)), SetOptions.merge())
            .addOnFailureListener { error = "Unable to open chat." }
    }

    override fun onCleared() = disconnect()
    fun disconnect() { listeners.forEach { it.remove() } }
}

@Composable
fun Home(id: String, logout: () -> Unit, inbox: Inbox = viewModel(key = rememberSaveable(id) { id + java.util.UUID.randomUUID() })) {
    var foreground by remember { mutableStateOf(false) }
    LifecycleStartEffect(id) {
        foreground = true
        inbox.presence(true)
        onStopOrDispose { foreground = false; inbox.presence(false) }
    }
    val chats by inbox.chats.collectAsState(emptyList())
    Notifications(inbox, chats)
    val people by inbox.users.collectAsState(emptyList())
    var page by remember { mutableStateOf("Chats") }
    val other = inbox.peer
    if (inbox.error.isNotEmpty()) TextButton(onClick = { inbox.error = "" }) { Text(inbox.error) }
    if (other != null) {
        BackHandler { inbox.peer = null }
        TextButton(onClick = { inbox.peer = null }) { Text("‹  Back") }
        val user = people.find { it.uid == other }
        val current = chats.find { it.peer == other }
        LaunchedEffect(foreground, other, current?.unread) {
            if (foreground && current != null && current.unread > 0)
                inbox.cloud.collection("chats").document(current.id).update("unread.$id", 0)
        }
        val presence = when {
            current?.typing == true -> "typing…"
            user?.online == true -> "online"
            user != null && user.lastSeen > 0 -> "last seen " + java.text.DateFormat.getDateTimeInstance().format(java.util.Date(user.lastSeen))
            else -> ""
        }
        Text(user?.name.orEmpty() + "  " + presence)
        key(other) { Conversation(inbox, other) }
        return
    }
    Row {
        listOf("Chats", "People", "Profile").forEach {
            TextButton(onClick = { page = it }) { Text(it) }
        }
    }
    if (page == "Chats") {
        if (chats.isEmpty()) Text("Choose someone in People to start a chat.")
        LazyColumn {
            items(chats, key = { it.id }) { chat ->
                val person = people.find { it.uid == chat.peer }
                ListItem(headlineContent = { Text(person?.name ?: "Chat") },
                    supportingContent = { Text(if (chat.typing) "typing…" else chat.type) },
                    trailingContent = {
                        if (chat.time > 0) Text(timeLabel(chat.time))
                        if (chat.unread > 0) Badge { Text(chat.unread.toString()) }
                    }, modifier = Modifier.clickable { inbox.open(chat.peer) })
            }
        }
    } else if (page == "Profile") {
        people.find { it.uid == id }?.let { Text(it.name); Text(it.email) }
        Button(onClick = {
            inbox.cloud.collection("users").document(id).update("fcmToken", FieldValue.delete())
            inbox.presence(false)
            inbox.disconnect()
            logout()
        }) { Text("Log out") }
    } else {
        var query by remember { mutableStateOf("") }
        OutlinedTextField(query, { query = it }, label = { Text("Find people") })
        LazyColumn {
            items(people.filter { it.uid != id && it.name.contains(query, true) }, key = { it.uid }) {
                ListItem(headlineContent = { Text(it.name) }, supportingContent = { Text(it.email) },
                    modifier = Modifier.clickable { inbox.open(it.uid) })
            }
        }
    }
}
