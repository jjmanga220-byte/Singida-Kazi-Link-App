package com.kazilink.singida

import android.content.Context
import androidx.work.*
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.*
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await

class Repository(private val store: Store, private val me: String,
    private val scope: CoroutineScope, private val error: (String) -> Unit) {
    fun watch(chat: DocumentReference, other: String) =
        chat.collection("messages").addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, failure ->
            if (failure != null) error("Unable to sync messages.")
            scope.launch {
                snapshot?.getDocumentChanges(MetadataChanges.INCLUDE)?.forEach { change ->
                    val doc = change.document
                    if (doc.metadata.hasPendingWrites()) return@forEach
                    val sender = doc.getString("senderId") ?: return@forEach
                    val status = doc.getString("status") ?: return@forEach
                    if (sender != me && status == "sent") doc.reference.update("status", "delivered")
                    val body = doc.getString("text").orEmpty()
                    store.save(MessageEntity(doc.id, chat.id, sender, body,
                        doc.getTimestamp("createdAt")?.toDate()?.time ?: 0, status,
                        doc.getTimestamp("editedAt") != null, doc.getBoolean("deleted") == true,
                        doc.getString("type") ?: "text", doc.getString("mediaUrl").orEmpty(),
                        doc.getLong("durationMs") ?: 0))
                }
            }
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
        val other = message.chat.removePrefix(me + "_").removeSuffix("_" + me)
        val db = FirebaseFirestore.getInstance()
        val chat = db.collection("chats").document(message.chat)
        val ref = chat.collection("messages").document(message.id)
        return try {
            val fields = mutableMapOf<String, Any>("senderId" to me, "type" to message.type,
                "createdAt" to FieldValue.serverTimestamp(), "status" to "sent", "deleted" to false)
            fields["text"] = message.body
            db.runTransaction { tx ->
                if (!tx.get(ref).exists()) {
                    tx.set(ref, fields)
                    tx.update(chat, mapOf("lastMessageTime" to FieldValue.serverTimestamp(),
                        "lastMessageType" to message.type, "lastSenderId" to me,
                        "unread.$other" to FieldValue.increment(1)))
                }
                true
            }.await()
            Result.success()
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED && runAttemptCount >= 2) {
                store.save(message.copy(status = "failed"))
                Result.failure()
            } else Result.retry()
        } catch (_: java.io.IOException) { Result.retry() }
    }
}
