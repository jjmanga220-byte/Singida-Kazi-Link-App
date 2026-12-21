package com.kazilink.singida

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.*
import kotlinx.coroutines.launch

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
    private val repo = Repository(store, me, viewModelScope) { error = it }

    init {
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
                        doc.getBoolean("online") == true, doc.getTimestamp("lastSeen")?.toDate()?.time ?: 0))
                }
            }
        }
    }

    private fun schedule(message: MessageEntity) {
        SendWorker.enqueue(getApplication(), me, message.id)
    }

    fun send(other: String, text: String) {
        val id = cloud.collection("chats").document().id
        val message = MessageEntity(id, chatId(me, other), me, text, System.currentTimeMillis(), "queued")
        viewModelScope.launch {
            store.save(message)
            schedule(message)
        }
    }

    fun open(other: String) {
        peer = other
        val members = listOf(me, other).sorted()
        val ref = cloud.collection("chats").document(chatId(me, other))
        ref.set(mapOf("participants" to members), SetOptions.merge())
            .addOnFailureListener { error = "Unable to open chat." }
    }

    override fun onCleared() { listeners.forEach { it.remove() } }
}

@Composable
fun Home(id: String, logout: () -> Unit, inbox: Inbox = viewModel(key = id)) {
    val people by inbox.users.collectAsState(emptyList())
    var page by remember { mutableStateOf("People") }
    val other = inbox.peer
    if (inbox.error.isNotEmpty()) TextButton(onClick = { inbox.error = "" }) { Text(inbox.error) }
    if (other != null) {
        BackHandler { inbox.peer = null }
        TextButton(onClick = { inbox.peer = null }) { Text("‹  Back") }
        Text(people.find { it.uid == other }?.name.orEmpty())
        Conversation(inbox, other)
        return
    }
    Row {
        listOf("People", "Profile").forEach {
            TextButton(onClick = { page = it }) { Text(it) }
        }
    }
    if (page == "Profile") {
        people.find { it.uid == id }?.let { Text(it.name); Text(it.email) }
        Button(onClick = logout) { Text("Log out") }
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
