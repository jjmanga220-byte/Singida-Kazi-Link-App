package com.kazilink.singida

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import java.net.URL
import javax.net.ssl.HttpsURLConnection

private fun compress(context: Context, uri: Uri): File {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    fun decode() = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, options)
    }
    decode()
    options.inJustDecodeBounds = false
    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 2560)
        options.inSampleSize *= 2
    val original = requireNotNull(decode())
    val ratio = minOf(1f, 1280f / maxOf(original.width, original.height))
    val resized = Bitmap.createScaledBitmap(original, (original.width * ratio).toInt().coerceAtLeast(1),
        (original.height * ratio).toInt().coerceAtLeast(1), true)
    return File.createTempFile("image", ".jpg", context.filesDir).also { file ->
        file.outputStream().use { check(resized.compress(Bitmap.CompressFormat.JPEG, 80, it)) }
        resized.recycle()
        if (original !== resized) original.recycle()
    }
}

fun upload(file: File, voice: Boolean): String {
    val resource = if (voice) "video" else "image"
    val mime = if (voice) "audio/mp4" else "image/jpeg"
    val connection = URL("https://api.cloudinary.com/v1_1/${BuildConfig.CLOUD_NAME}/$resource/upload")
        .openConnection() as HttpsURLConnection
    val boundary = java.util.UUID.randomUUID().toString()
    try {
        connection.connectTimeout = 15000
        connection.readTimeout = 60000
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        connection.outputStream.use { output ->
            fun line(value: String) = output.write((value + "\r\n").toByteArray())
            line("--$boundary")
            line("Content-Disposition: form-data; name=\"upload_preset\"")
            line("")
            line(BuildConfig.UPLOAD_PRESET)
            line("--$boundary")
            line("Content-Disposition: form-data; name=\"file\"; filename=\"${file.name}\"")
            line("Content-Type: $mime")
            line("")
            file.inputStream().use { it.copyTo(output) }
            line("")
            line("--$boundary--")
        }
        val response = connection.inputStream.bufferedReader().use { it.readText() }
        return JSONObject(response).getString("secure_url").also {
            require(it.startsWith("https://res.cloudinary.com/"))
        }
    } finally { connection.disconnect() }
}

@Composable
fun Attachments(inbox: Inbox, other: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            try {
                val file = withContext(Dispatchers.IO) { compress(context, uri) }
                inbox.send(other, "", "image", file.absolutePath)
            } catch (_: Exception) { inbox.error = "Cannot prepare photo." }
        }
    }
    Row {
        TextButton(onClick = {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }) { Text("Photo") }
        Record(inbox, other)
    }
}

@Composable
fun Content(message: MessageEntity) {
    when (message.type) {
        "voice" -> Voice(message)
        "image" -> AsyncImage(if (message.url.startsWith("/")) File(message.url) else message.url,
            "Shared image", Modifier.size(200.dp))
        else -> Text(message.body)
    }
}
