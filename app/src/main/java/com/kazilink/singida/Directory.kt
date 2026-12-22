package com.kazilink.singida

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.*
import java.time.format.DateTimeFormatter

private val pine = Color(0xFF006E46)
private val mint = Color(0xFFDAF5E8)
private val ink = Color(0xFF12382C)
private val muted = Color(0xFF577068)

internal fun stamp(ms: Long): String {
    if (ms <= 0) return ""
    val date = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    return when (date) {
        today -> timeLabel(ms)
        today.minusDays(1) -> "Yesterday"
        else -> date.format(DateTimeFormatter.ofPattern("dd MMM", java.util.Locale.ENGLISH))
    }
}

@Composable
private fun Avatar(user: UserEntity?) {
    val initials = user?.name.orEmpty().split(" ").filter { it.isNotEmpty() }
        .take(2).joinToString("") { it.take(1) }.uppercase()
    Box(Modifier.size(50.dp).background(mint, CircleShape), contentAlignment = Alignment.Center) {
        Text(initials, color = pine, fontWeight = FontWeight.Bold)
        if (user?.online == true) Box(Modifier.align(Alignment.BottomEnd).size(14.dp)
            .background(Color.White, CircleShape).padding(2.dp).background(Color(0xFF11985D), CircleShape))
    }
}

@Composable
private fun Search(value: String, hint: String, update: (String) -> Unit) {
    val fill = Color(0xFFF0F5F2)
    TextField(value, update, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(18.dp),
        placeholder = { Text(hint, color = muted) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), null, tint = muted) },
        colors = TextFieldDefaults.colors(focusedContainerColor = fill, unfocusedContainerColor = fill,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
}

@Composable
private fun Chats(inbox: Inbox, people: List<UserEntity>) {
    val rows by inbox.previews.collectAsState(emptyList())
    val users = remember(people) { people.associateBy { it.uid } }
    var query by rememberSaveable { mutableStateOf("") }
    var unreadOnly by rememberSaveable { mutableStateOf(false) }
    val count = rows.sumOf { it.chat.unread }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Kazi Link", fontWeight = FontWeight.Bold, fontSize = 30.sp)
            Text("Singida", color = pine, fontWeight = FontWeight.SemiBold)
        }
        IconToggleButton(unreadOnly, { unreadOnly = it }, Modifier.background(if (unreadOnly) mint else Color.Transparent, CircleShape)) {
            BadgedBox(badge = { if (count > 0) Badge(containerColor = pine, contentColor = Color.White) { Text("$count") } }) {
                Icon(painterResource(R.drawable.ic_bell), "Show unread conversations")
            }
        }
    }
    Spacer(Modifier.height(20.dp))
    Search(query, "Search conversations") { query = it }
    Text(if (unreadOnly) "UNREAD MESSAGES" else "MESSAGES", Modifier.padding(top = 24.dp, bottom = 10.dp),
        color = muted, letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    val matches = rows.filter {
        (!unreadOnly || it.chat.unread > 0) && (users[it.chat.peer]?.name.orEmpty().contains(query.trim(), true)
            || it.preview.contains(query.trim(), true))
    }
    if (matches.isEmpty()) Text(when {
        query.isNotBlank() -> "No matching conversations."
        unreadOnly -> "No unread messages."
        else -> "Choose someone in People to start a chat."
    }, color = muted)
    LazyColumn {
        items(matches, key = { it.chat.id }) { row ->
            val chat = row.chat
            val user = users[chat.peer]
            Row(Modifier.fillMaxWidth().clickable { inbox.open(chat.peer) }.padding(vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Avatar(user)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(user?.name ?: "Chat", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (chat.typing) "Typing…" else row.preview, color = if (chat.typing) pine else muted,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(stamp(row.latest), color = if (chat.unread > 0) pine else muted, fontSize = 12.sp)
                    if (chat.unread > 0) Badge(containerColor = pine, contentColor = Color.White) { Text(chat.unread.toString()) }
                }
            }
            HorizontalDivider(color = Color(0xFFEDF1EF))
        }
    }
}

@Composable
private fun People(inbox: Inbox, people: List<UserEntity>) {
    var filter by rememberSaveable { mutableStateOf("All") }
    var query by rememberSaveable { mutableStateOf("") }
    Text("Find People", fontWeight = FontWeight.Bold, fontSize = 28.sp)
    Spacer(Modifier.height(18.dp))
    Search(query, "Search by name") { query = it }
    Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("All", "Workers", "Employers").forEach { label ->
            FilterChip(filter == label, { filter = label }, { Text(label) }, shape = CircleShape)
        }
    }
    val matches = people.filter { it.uid != inbox.me && it.name.contains(query.trim(), true) &&
        (filter == "All" || it.accountType == filter.removeSuffix("s")) }
    if (matches.isEmpty()) Text("No people found.", color = muted)
    LazyColumn {
        items(matches, key = { it.uid }) { person ->
            Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Avatar(person)
                Column(Modifier.weight(1f)) {
                    Text(person.name, fontWeight = FontWeight.Bold)
                    Text(if (person.accountType.isBlank()) "Singida" else "${person.accountType} · Singida",
                        fontSize = 14.sp, color = muted)
                    Text(when {
                        person.online -> "Online"
                        person.lastSeen > 0 -> "Last seen " + stamp(person.lastSeen)
                        else -> "Offline"
                    }, color = if (person.online) pine else muted, fontSize = 12.sp)
                }
                FilledTonalButton(onClick = { inbox.open(person.uid) }, contentPadding = PaddingValues(horizontal = 16.dp)) {
                    Text("Chat")
                }
            }
            HorizontalDivider(color = Color(0xFFEDF1EF))
        }
    }
}

@Composable
fun Directory(inbox: Inbox, people: List<UserEntity>, logout: () -> Unit) {
    var page by rememberSaveable { mutableStateOf("Chats") }
    val tabs = listOf("Chats" to R.drawable.ic_chat, "People" to R.drawable.ic_group, "Profile" to R.drawable.ic_person)
    val scheme = lightColorScheme(primary = pine, secondaryContainer = mint, onSecondaryContainer = pine,
        surface = Color.White, onSurface = ink, onSurfaceVariant = muted)
    MaterialTheme(colorScheme = scheme) {
        Surface(Modifier.fillMaxSize()) {
            Column {
                Column(Modifier.weight(1f).padding(horizontal = 20.dp).padding(top = 22.dp)) {
                    when (page) {
                        "Chats" -> Chats(inbox, people)
                        "People" -> People(inbox, people)
                        else -> Column(Modifier.verticalScroll(rememberScrollState())) {
                            val account: AccountModel = androidx.lifecycle.viewmodel.compose.viewModel()
                            Text("Profile", fontWeight = FontWeight.Bold, fontSize = 28.sp)
                            Spacer(Modifier.height(22.dp))
                            people.find { it.uid == inbox.me }?.let { user ->
                                Avatar(user)
                                Text(user.name, fontWeight = FontWeight.Bold)
                                Text(user.email, color = muted)
                                Spacer(Modifier.height(18.dp))
                                Text("Account type")
                                Roles(user.accountType, inbox::updateRole)
                            }
                            Text(if (account.verified) "Email verified" else "Email not verified",
                                color = if (account.verified) pine else muted)
                            if (!account.verified) {
                                TextButton(enabled = !account.checking, onClick = { account.verifyEmail(true) }) {
                                    Text("Send verification email")
                                }
                                OutlinedButton(enabled = !account.checking, onClick = { account.verifyEmail(false) }) {
                                    Text("Check status")
                                }
                            }
                            TextButton(onClick = logout) { Text("Log out") }
                        }
                    }
                }
                NavigationBar(containerColor = Color.White, windowInsets = WindowInsets(0)) {
                    tabs.forEach { (name, icon) ->
                        NavigationBarItem(page == name, { page = name },
                            icon = { Icon(painterResource(icon), null) }, label = { Text(name) })
                    }
                }
            }
        }
    }
}
