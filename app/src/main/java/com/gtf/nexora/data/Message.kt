package com.gtf.nexora.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "messages")
data class Message(
    @PrimaryKey val id: String,          // Gmail message id or local uuid
    val conversationId: String,          // usually the other party's email
    val fromAddress: String,
    val toAddress: String,
    val body: String,                    // decrypted or plain text for display
    val rawBody: String? = null,         // original encrypted body if any
    val isEncrypted: Boolean = false,
    val isOutgoing: Boolean = false,
    val timestamp: Long = System.currentTimeMillis(),
    val status: String = "sent"          // sent, failed, received
)
