package com.kazilink.singida

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class StoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun localHistory() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, Local::class.java).build()
        try {
            val store = db.store()
            val first = MessageEntity("one", "a_b", "a", "Job 100%", 1, "queued")
            store.save(first)
            store.save(first.copy(id = "two", time = 2, deleted = true))
            store.save(first.copy(id = "three", chat = "a_c"))
            assertEquals(listOf("two", "one"), store.messages("a_b").first().map { it.id })
            assertEquals(listOf(first), store.messages("a_b", "JOB 100%").first())
            store.save(first.copy(body = "Changed"))
            assertTrue(store.messages("a_b", "job").first().isEmpty())
            store.save(ChatEntity("a_b", "b", 1, 0, false, "text"))
            store.save(ChatEntity("a_c", "c", 2, 1, false, "voice"))
            assertEquals("c", store.chats().first().first().peer)
            assertEquals("message deleted", store.previews().first().first().preview)
            store.save(first.copy(time = 3, body = "Updated"))
            assertEquals("Updated", store.previews().first().first().preview)
            store.save(first.copy(time = 4, type = "voice"))
            assertEquals("Voice message", store.previews().first().first().preview)
        } finally { db.close() }
    }

    @Test fun deviceKeyAgreement() {
        val a = Identity.get(context, "test-a")
        val b = Identity.get(context, "test-b")
        assertArrayEquals(Crypto.derive(a, Crypto.encode(b.public.encoded), "test").encoded,
            Crypto.derive(b, Crypto.encode(a.public.encoded), "test").encoded)
    }
}
