package com.kazilink.singida

import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.work.*
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

class PushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        FirebaseAuth.getInstance().uid?.let { saveToken(it, token) }
    }
}

private fun saveToken(id: String, token: String) {
    FirebaseFirestore.getInstance().collection("users").document(id).update("fcmToken", token)
}

@Composable
fun Notifications(inbox: Inbox, chats: List<ChatEntity>) {
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(inbox.me) {
        if (Build.VERSION.SDK_INT >= 33) request.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
            if (FirebaseAuth.getInstance().uid == inbox.me) saveToken(inbox.me, token)
        }
    }
    val activity = androidx.activity.compose.LocalActivity.current as? MainActivity
    val target = activity?.target
    LaunchedEffect(target, chats) {
        if (target != null && target.second == inbox.me) {
            chats.find { it.id == target.first }?.let {
                activity?.target = null
                inbox.open(it.peer)
            }
        }
    }
}

class NotifyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    companion object {
        fun queue(context: Context, message: MessageEntity, receiver: String) {
            if (!BuildConfig.NOTIFY_URL.startsWith("https://")) return
            val work = OneTimeWorkRequestBuilder<NotifyWorker>()
                .setInputData(workDataOf("chat" to message.chat, "from" to message.sender, "to" to receiver))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("push-" + message.id, ExistingWorkPolicy.KEEP, work)
        }
    }

    override suspend fun doWork(): Result {
        val user = FirebaseAuth.getInstance().currentUser ?: return Result.failure()
        if (user.uid != inputData.getString("from") || runAttemptCount >= 4) return Result.failure()
        return try {
            val token = user.getIdToken(false).await().token ?: return Result.retry()
            val conn = URL(BuildConfig.NOTIFY_URL).openConnection() as HttpsURLConnection
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 10000
                conn.readTimeout = 20000
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.setRequestProperty("Authorization", "Bearer $token")
                conn.setRequestProperty("Content-Type", "application/json")
                val body = JSONObject().put("chatId", inputData.getString("chat"))
                    .put("receiverId", inputData.getString("to"))
                conn.outputStream.use { it.write(body.toString().toByteArray()) }
                when (conn.responseCode) {
                    in 200..299 -> Result.success()
                    in 500..599 -> Result.retry()
                    else -> Result.failure()
                }
            } finally { conn.disconnect() }
        } catch (_: Exception) { Result.retry() }
    }
}
