package com.gtf.nexora.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gtf.nexora.data.Conversation
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationListScreen(
    conversations: List<Conversation>,
    onConversationClick: (String) -> Unit,
    onNewChat: () -> Unit,
    onRefresh: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("NEXORA") },
                actions = {
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Default.Search, contentDescription = "بروزرسانی")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onNewChat) {
                Icon(Icons.Default.Add, contentDescription = "گفتگوی جدید")
            }
        }
    ) { padding ->
        if (conversations.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "هنوز گفتگویی وجود ندارد.\nیک گفتگوی جدید شروع کنید.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                items(conversations, key = { it.id }) { convo ->
                    ConversationItem(convo = convo, onClick = { onConversationClick(convo.id) })
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun ConversationItem(convo: Conversation, onClick: () -> Unit) {
    val timeText = if (convo.lastTimestamp > 0) {
        SimpleDateFormat("HH:mm", Locale("fa")).format(Date(convo.lastTimestamp))
    } else ""

    ListItem(
        headlineContent = { Text(convo.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                text = convo.lastMessage.ifBlank { "بدون پیام" },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingContent = { Text(timeText, style = MaterialTheme.typography.labelSmall) },
        modifier = Modifier.clickable(onClick = onClick)
    )
}
