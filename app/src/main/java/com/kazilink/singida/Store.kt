package com.kazilink.singida

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity
data class UserEntity(@PrimaryKey val uid: String, val name: String, val email: String,
    val publicKey: String, val online: Boolean, val lastSeen: Long)

@Entity
data class ChatEntity(@PrimaryKey val id: String, val peer: String,
    val time: Long, val unread: Long, val typing: Boolean, val type: String)

@Dao
interface Store {
    @Upsert suspend fun save(user: UserEntity)
    @Upsert suspend fun save(chat: ChatEntity)
    @Query("SELECT * FROM UserEntity ORDER BY name COLLATE NOCASE")
    fun users(): Flow<List<UserEntity>>
    @Query("SELECT * FROM ChatEntity ORDER BY time DESC")
    fun chats(): Flow<List<ChatEntity>>
}

@Database(entities = [UserEntity::class, ChatEntity::class], version = 1, exportSchema = false)
abstract class Local : RoomDatabase() {
    abstract fun store(): Store
    companion object {
        private val instances = mutableMapOf<String, Local>()
        @Synchronized fun open(context: Context, uid: String) = instances.getOrPut(uid) {
            Room.databaseBuilder(context.applicationContext, Local::class.java, "inbox-$uid").build()
        }.store()
    }
}
