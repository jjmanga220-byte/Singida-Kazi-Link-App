package com.kazilink.singida

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity
data class UserEntity(@PrimaryKey val uid: String, val name: String, val email: String,
    val publicKey: String, val online: Boolean, val lastSeen: Long,
    @ColumnInfo(defaultValue = "''") val accountType: String = "")

@Entity
data class ChatEntity(@PrimaryKey val id: String, val peer: String,
    val time: Long, val unread: Long, val typing: Boolean, val type: String)

@Entity(indices = [Index("chat")])
data class MessageEntity(@PrimaryKey val id: String, val chat: String, val sender: String,
    val body: String, val time: Long, val status: String, val edited: Boolean = false,
    val deleted: Boolean = false, val type: String = "text", val url: String = "",
    val duration: Long = 0)

data class ChatPreview(@Embedded val chat: ChatEntity, val preview: String, val latest: Long)

@Dao
interface Store {
    @Query("""
        SELECT c.*, COALESCE(m.time, c.time) AS latest,
            CASE WHEN m.deleted THEN 'message deleted'
                 WHEN m.type = 'image' THEN 'Photo'
                 WHEN m.type = 'voice' THEN 'Voice message'
                 ELSE COALESCE(m.body, '') END AS preview
        FROM ChatEntity c LEFT JOIN MessageEntity m ON m.id = (
            SELECT id FROM MessageEntity WHERE chat = c.id ORDER BY time DESC, id DESC LIMIT 1
        )
        ORDER BY latest DESC, c.id
    """)
    fun previews(): Flow<List<ChatPreview>>

    @Query("UPDATE MessageEntity SET status='sent', url=:url WHERE id=:id AND status='queued'")
    suspend fun confirm(id: String, url: String)
    @Upsert suspend fun save(message: MessageEntity)
    @Query("SELECT * FROM MessageEntity WHERE chat=:chat AND (:query='' OR (deleted=0 AND instr(lower(body),lower(:query))>0)) ORDER BY time DESC, id DESC")
    fun messages(chat: String, query: String = ""): Flow<List<MessageEntity>>
    @Query("SELECT * FROM MessageEntity WHERE id=:id")
    suspend fun message(id: String): MessageEntity?
    @Query("SELECT * FROM UserEntity WHERE uid=:id")
    suspend fun user(id: String): UserEntity?
    @Query("SELECT * FROM MessageEntity WHERE status='queued'")
    suspend fun queued(): List<MessageEntity>

    @Upsert suspend fun save(user: UserEntity)
    @Upsert suspend fun save(chat: ChatEntity)
    @Query("SELECT * FROM UserEntity ORDER BY name COLLATE NOCASE")
    fun users(): Flow<List<UserEntity>>
    @Query("SELECT * FROM ChatEntity ORDER BY time DESC")
    fun chats(): Flow<List<ChatEntity>>
}

@Database(entities = [UserEntity::class, ChatEntity::class, MessageEntity::class], version = 2, exportSchema = false)
abstract class Local : RoomDatabase() {
    abstract fun store(): Store
    companion object {
        private val instances = mutableMapOf<String, Local>()
        @Synchronized fun open(context: Context, uid: String) = instances.getOrPut(uid) {
            Room.databaseBuilder(context.applicationContext, Local::class.java, "history-$uid")
                .addMigrations(androidx.room.migration.Migration(1, 2) { db ->
                    db.execSQL("ALTER TABLE UserEntity ADD COLUMN accountType TEXT NOT NULL DEFAULT ''")
                }).build()
        }.store()
    }
}
