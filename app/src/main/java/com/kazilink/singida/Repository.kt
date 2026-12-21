package com.kazilink.singida

import android.content.Context
import androidx.work.*
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.*
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

suspend fun chatKey(context: Context, store: Store, me: String, other: String) =
    withContext(Dispatchers.IO) {
        val peer = store.users().first { rows -> rows.any { it.uid == other && it.publicKey.isNotBlank() } }
            .first { it.uid == other }
        Crypto.derive(Identity.get(context, me), peer.publicKey, chatId(me, other))
    }

class Repository(private val context: Context, private val store: Store, private val me: String,
    private val scope: CoroutineScope, private val error: (String) -> Unit) {
    private val locks = mutableMapOf<String, Mutex>()
    fun watch(chat: DocumentReference, other: String) =
        chat.collection("messages").addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, failure ->
            if (failure != null) error("Unable to sync messages.")
            val lock = locks.getOrPut(chat.id) { Mutex() }
            scope.launch { lock.withLock {
                snapshot?.getDocumentChanges(MetadataChanges.INCLUDE)?.forEach { change ->
                    val doc = change.document
                    if (doc.metadata.hasPendingWrites()) return@forEach
                    val sender = doc.getString("senderId") ?: return@forEach
                    val status = doc.getString("status") ?: return@forEach
                    if (sender != me && status == "sent") doc.reference.update("status", "delivered")
                    val body = if (doc.getBoolean("deleted") == true || doc.getString("type") != "text") ""
                    else try {
                        val key = withTimeout(10000) { chatKey(context, store, me, other) }
                        withContext(Dispatchers.Default) {
                            Crypto.unseal(key, doc.getString("cipherText")!!, doc.getString("iv")!!,
                                "${chat.id}/${doc.id}/$sender").decodeToString()
                        }
                    } catch (_: Exception) { "Unable to decrypt message" }
                    store.save(MessageEntity(doc.id, chat.id, sender, body,
                        doc.getTimestamp("createdAt")?.toDate()?.time ?: 0, status,
                        doc.getTimestamp("editedAt") != null, doc.getBoolean("deleted") == true,
                        doc.getString("type") ?: "text", doc.getString("mediaUrl").orEmpty(),
                        doc.getLong("durationMs") ?: 0))
                }
            } }
        }
}

class SendWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    companion object {
        fun enqueue(context: Context, me: String, id: String) {
            val work = OneTimeWorkRequestBuilder<SendWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInputData(workDataOf("uid" to me, "id" to id)).build()
            WorkManager.getInstance(context).enqueueUniqueWork(id, ExistingWorkPolicy.KEEP, work)
        }
    }

    override suspend fun doWork(): Result {
        val me = inputData.getString("uid") ?: return Result.failure()
        if (FirebaseAuth.getInstance().uid != me) return Result.failure()
        val store = Local.open(applicationContext, me)
        val message = store.message(requireNotNull(inputData.getString("id"))) ?: return Result.success()
        if (message.status != "queued" || message.sender != me) return Result.success()
        val other = if (message.chat.startsWith(me + "_")) message.chat.removePrefix(me + "_")
            else message.chat.removeSuffix("_" + me)
        val db = FirebaseFirestore.getInstance()
        val chat = db.collection("chats").document(message.chat)
        val ref = chat.collection("messages").document(message.id)
        return try {
            val fields = mutableMapOf<String, Any>("senderId" to me, "type" to message.type,
                "createdAt" to FieldValue.serverTimestamp(), "status" to "sent", "deleted" to false)
            if (message.type != "text") {
                fields["mediaUrl"] = upload(java.io.File(message.url), message.type == "voice")
                if (message.type == "voice") fields["durationMs"] = message.duration
            } else {
                val key = withTimeoutOrNull(10000) { chatKey(applicationContext, store, me, other) }
                    ?: return Result.retry()
                fields.putAll(Crypto.seal(key, message.body.toByteArray(), "${message.chat}/${message.id}/$me"))
            }
            val created = db.runTransaction { tx ->
                if (tx.get(ref).exists()) return@runTransaction false
                tx.set(ref, fields)
                tx.update(chat, mapOf("lastMessageTime" to FieldValue.serverTimestamp(),
                    "lastMessageType" to message.type, "lastSenderId" to me,
                    "unread.$other" to FieldValue.increment(1)))
                true
            }.await()
            if (created) NotifyWorker.queue(applicationContext, message, other)
            store.confirm(message.id, fields["mediaUrl"] as? String ?: "")
            if (message.url.startsWith("/")) java.io.File(message.url).delete()
            Result.success()
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED && runAttemptCount >= 2) {
                store.save(message.copy(status = "failed"))
                Result.failure()
            } else Result.retry()
        } catch (_: java.io.IOException) {
            if (runAttemptCount < 5) return Result.retry()
            store.save(message.copy(status = "failed"))
            Result.failure()
        }
        catch (_: java.security.GeneralSecurityException) {
            store.save(message.copy(status = "failed"))
            Result.failure()
        }
    }
}
