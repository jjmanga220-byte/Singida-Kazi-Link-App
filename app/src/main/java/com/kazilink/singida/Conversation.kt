package com.kazilink.singida

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

fun timeLabel(ms: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ms))

@Composable
fun Conversation(inbox: Inbox, other: String) {
    val chat = chatId(inbox.me, other)
    val messages by remember(chat) { inbox.store.messages(chat) }.collectAsState(emptyList())
    var draft by remember(chat) { mutableStateOf("") }
    val list = rememberLazyListState()
    LaunchedEffect(messages.firstOrNull()?.id) {
        if (list.firstVisibleItemIndex <= 1) list.scrollToItem(0)
    }
    Column {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, reverseLayout = true) {
            items(messages, key = { it.id }) { message ->
                val mine = message.sender == inbox.me
                Box(Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
                    Surface(shape = MaterialTheme.shapes.medium,
                        color = if (mine) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant) {
                        Column(Modifier.padding(12.dp)) {
                            Text(message.body)
                            Text(timeLabel(message.time) + " " + message.status,
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(draft, { draft = it.take(2000) }, Modifier.weight(1f),
                placeholder = { Text("Message") }, maxLines = 4)
            Button(enabled = draft.isNotBlank(), onClick = {
                inbox.send(other, draft.trim())
                draft = ""
            }) { Text("Send") }
        }
    }
}
