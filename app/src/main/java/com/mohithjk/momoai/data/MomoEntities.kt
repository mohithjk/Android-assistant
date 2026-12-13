package com.mohithjk.momoai.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "kv_store")
data class KvEntryEntity(
    @PrimaryKey val key: String,
    val value: String,
    val updatedAt: Long,
)

@Entity(tableName = "jarvis_messages")
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val role: String,
    val content: String,
    val source: String,
    val toolCallJson: String? = null,
    val createdAt: Long,
)

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey val id: String,
    val title: String,
    val content: String,
    val pinned: Boolean = false,
    val updatedAt: Long,
)

@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey val id: String,
    val text: String,
    val dueAtMillis: Long,
    val dueLabel: String,
    val done: Boolean = false,
    val createdAt: Long,
)

@Entity(tableName = "routines")
data class RoutineEntity(
    @PrimaryKey val id: String,
    val name: String,
    val triggerDetail: String,
    val stepsJson: String,
    val enabled: Boolean = true,
    val lastRunAt: Long? = null,
)
