package com.kazilink.singida

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.size.Scale
import java.io.IOException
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

internal fun photoSize(width: Int, height: Int): Pair<Int, Int> {
    require(width > 0 && height > 0)
    val longest = maxOf(width, height).coerceAtLeast(1280)
    fun scale(value: Int) = (value * 1280L / longest).toInt().coerceAtLeast(1)
    return scale(width) to scale(height)
}

internal suspend fun preparePhoto(context: Context, uri: Uri): File {
    // Use Coil's sampled, orientation-aware decoder without caching the private source.
    val request = ImageRequest.Builder(context).data(uri)
        .size(1280, 1280).scale(Scale.FIT).allowHardware(false)
        .memoryCachePolicy(CachePolicy.DISABLED).diskCachePolicy(CachePolicy.DISABLED)
        .build()
    val result = context.imageLoader.execute(request)
    if (result is ErrorResult) throw result.throwable
    val source = requireNotNull((result.drawable as? BitmapDrawable)?.bitmap)
    val (width, height) = photoSize(source.width, source.height)
    val image = Bitmap.createScaledBitmap(source, width, height, true)
    try {
        val file = File.createTempFile("image", ".jpg", context.filesDir)
        try {
            file.outputStream().use {
                if (!image.compress(Bitmap.CompressFormat.JPEG, 80, it)) throw IOException()
            }
            return file
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    } finally {
        if (image !== source) image.recycle()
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
    var preparing by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            preparing = true
            var pending: File? = null
            try {
                withContext(Dispatchers.IO) { pending = preparePhoto(context, uri) }
                inbox.send(other, "", "image", requireNotNull(pending).absolutePath)
                pending = null
            } catch (e: CancellationException) {
                throw e
            } catch (_: SecurityException) {
                inbox.error = "Photo access expired. Select the photo again."
            } catch (_: IOException) {
                inbox.error = "Could not read or save the photo. Check free space and try a downloaded photo."
            } catch (_: Exception) {
                inbox.error = "Could not decode this photo. Try a JPEG or PNG."
            } finally {
                pending?.delete()
                preparing = false
            }
        }
    }
    Row {
        TextButton(enabled = !preparing, onClick = {
            if (BuildConfig.CLOUD_NAME.isBlank() || BuildConfig.UPLOAD_PRESET.isBlank()) {
                inbox.error = "Photo uploads are disabled. Set the Cloudinary cloud name and unsigned preset, then rebuild."
                return@TextButton
            }
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }) { Text(if (preparing) "Preparing…" else "Photo") }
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
