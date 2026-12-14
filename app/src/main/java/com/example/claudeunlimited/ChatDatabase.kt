package com.example.claudeunlimited

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class ChatDatabase(context: Context) :
    SQLiteOpenHelper(context, "claude_unlimited.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE conversations (
            id TEXT PRIMARY KEY,
            title TEXT NOT NULL,
            system_prompt TEXT NOT NULL,
            updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE messages (
            id TEXT PRIMARY KEY,
            conversation_id TEXT NOT NULL,
            role TEXT NOT NULL,
            content TEXT NOT NULL,
             attachment_name TEXT,
             image_base64 TEXT,
             timestamp INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_msg_conv ON messages(conversation_id, timestamp)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS messages")
        db.execSQL("DROP TABLE IF EXISTS conversations")
        onCreate(db)
    }

    fun getAllConversations(): List<Conversation> {
        val list = mutableListOf<Conversation>()
        readableDatabase.rawQuery(
            "SELECT id, title, system_prompt, updated_at FROM conversations ORDER BY updated_at DESC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    Conversation(
                        id = cursor.getString(0),
                        title = cursor.getString(1),
                        systemPrompt = cursor.getString(2),
                        updatedAt = cursor.getLong(3)
                    )
                )
            }
        }
        return list
    }
    fun upsertConversation(conv: Conversation) {
        val values = ContentValues().apply {
            put("id", conv.id)
            put("title", conv.title)
            put("system_prompt", conv.systemPrompt)
            put("updated_at", conv.updatedAt)
        }
        writableDatabase.insertWithOnConflict(
            "conversations",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun deleteConversation(conversationId: String) {
        writableDatabase.delete("messages", "conversation_id = ?", arrayOf(conversationId))
        writableDatabase.delete("conversations", "id = ?", arrayOf(conversationId))
    }

    fun getMessages(conversationId: String): List<ChatMessage> {
        val list = mutableListOf<ChatMessage>()
        readableDatabase.rawQuery(
            """
            SELECT id, conversation_id, role, content, attachment_name, image_base64, timestamp
            FROM messages
            WHERE conversation_id = ?
            ORDER BY timestamp ASC
            """.trimIndent(),
            arrayOf(conversationId)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    ChatMessage(
                        id = cursor.getString(0),
                        conversationId = cursor.getString(1),
                        role = cursor.getString(2),
                        content = cursor.getString(3),
                        attachmentName = cursor.getString(4),
                        imageBase64 = cursor.getString(5),
                        timestamp = cursor.getLong(6)
                    )
                )
            }
        }
        return list
    }
    fun insertMessage(msg: ChatMessage) {
        val values = ContentValues().apply {
            put("id", msg.id)
            put("conversation_id", msg.conversationId)
            put("role", msg.role)
            put("content", msg.content)
            put("attachment_name", msg.attachmentName)
            put("image_base4", msg.imageBase64)
            put("timestamp", msg.timestamp)
        }
        writableDatabase.insertWithOnConflict(
            "messages",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }
    fun updateMessageContent(messageId: String, content: String) {
        val values = ContentValues().apply {
            put("content", content)
        }
        writableDatabase.update("messages", values, "id = ?", arrayOf(messageId))
    }
}












