package com.kazilink.singida

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class PhotoTest {
    @Test fun prepareLargePhotoAsJpeg() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val input = File.createTempFile("photo-test", ".png", context.cacheDir)
        try {
            val source = Bitmap.createBitmap(3200, 2400, Bitmap.Config.RGB_565)
            input.outputStream().use { source.compress(Bitmap.CompressFormat.PNG, 100, it) }
            source.recycle()
            val output = preparePhoto(context, Uri.fromFile(input))
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(output.path, bounds)
                assertEquals("image/jpeg", bounds.outMimeType)
                assertEquals(1280, bounds.outWidth)
                assertEquals(960, bounds.outHeight)
            } finally { output.delete() }
        } finally { input.delete() }
    }
}
