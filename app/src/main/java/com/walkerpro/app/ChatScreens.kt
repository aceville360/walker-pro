@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.walkerpro.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.walkerpro.app.data.*
import kotlinx.coroutines.launch
import org.json.JSONObject
import retrofit2.HttpException

private val CBg = Color(0xFFF6F7F8)
private val CInk = Color(0xFF11181A)
private val CMuted = Color(0xFF5B6B6E)
private val CRed = Color(0xFFD90000)
private val CYellow = Color(0xFFFCDC04)
private val CBlack = Color(0xFF0B0B0B)

private const val GIF_1 = "https://static.klipy.com/ii/preview/happy-dance.gif"
private const val GIF_2 = "https://static.klipy.com/ii/preview/thumbs-up.gif"
private const val GIF_3 = "https://static.klipy.com/ii/preview/fire.gif"

private fun reactionsOf(json: String?): Map<String, Int> {
    if (json.isNullOrBlank()) return emptyMap()
    return runCatching {
        val o = JSONObject(json)
        o.keys().asSequence().associateWith { k -> o.optJSONArray(k)?.length() ?: 0 }
    }.getOrDefault(emptyMap())
}

private suspend fun joinIfNeeded(ctx: android.content.Context, groupId: String) {
    runCatching { api(ctx) { Walker.api.joinGroup("Bearer $it", mapOf("groupId" to groupId)) } }
}

private suspend fun <T> withGroupAccess(ctx: android.content.Context, groupId: String, block: suspend () -> T): T =
    try { block() } catch (e: HttpException) {
        if (e.code() == 403) { joinIfNeeded(ctx, groupId); block() } else throw e
    }

@Composable
fun ChatsScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val me = InstallationId.get(ctx)
    var mode by remember { mutableIntStateOf(0) }
    var groups by remember { mutableStateOf<List<GroupS>>(emptyList()) }
    var openGroup by remember { mutableStateOf<GroupS?>(null) }
    var dmPeer by remember { mutableStateOf<String?>(null) }
    var messages by remember { mutableStateOf<List<Message>>(emptyList()) }
    var dms by remember { mutableStateOf<List<DmMessage>>(emptyList()) }
    var requests by remember { mutableStateOf<DmRequestsResponse?>(null) }
    var draft by remember { mutableStateOf("") }
    var replyTo by remember { mutableStateOf<Message?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }

    suspend fun loadGroups() { runCatching { groups = api(ctx) { Walker.api.groups("Bearer $it").items } }.onFailure { error = it.message } }
    suspend fun loadRequests() { runCatching { requests = api(ctx) { Walker.api.dmRequests("Bearer $it") } }.onFailure { error = it.message } }
    LaunchedEffect(Unit) { loadGroups(); loadRequests() }
    LaunchedEffect(openGroup, tick) {
        openGroup?.let { g ->
            runCatching {
                messages = withGroupAccess(ctx, g.id) { api(ctx) { Walker.api.messages("Bearer $it", g.id).items } }
            }.onFailure { error = if (it is HttpException && it.code() == 403) "Join this group to chat" else it.message }
        }
    }
    LaunchedEffect(dmPeer, tick) {
        dmPeer?.let { p -> runCatching { dms = api(ctx) { Walker.api.dmThread("Bearer $it", p).items } }.onFailure { error = it.message } }
    }

    BackHandler(enabled = openGroup != null || dmPeer != null) {
        openGroup = null; dmPeer = null
    }

    Column(Modifier.fillMaxSize().background(CBg)) {
        if (openGroup == null && dmPeer == null) {
            Text("Chats", Modifier.padding(16.dp), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = CInk)
            Row(Modifier.padding(horizontal = 16.dp)) {
                listOf("Groups", "Direct").forEachIndexed { i, label ->
                    val active = mode == i
                    Text(label, Modifier.padding(end = 18.dp).combinedClickable(onClick = { mode = i }),
                        color = if (active) CRed else CMuted,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal, fontSize = 15.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
            if (mode == 0) {
                LazyColumn(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(groups) { g ->
                        Surface(color = Color.White, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().combinedClickable(onClick = { openGroup = g })) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(34.dp).background(CYellow, RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
                                    Text(g.name.take(1), fontWeight = FontWeight.Bold, color = CBlack)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(g.name, fontWeight = FontWeight.SemiBold, color = CInk)
                                    Text("${g.members} members", color = CMuted, fontSize = 11.sp)
                                }
                                Text("›", color = CMuted, fontSize = 20.sp)
                            }
                        }
                    }
                }
            } else {
                DirectList(ctx, me, requests, onOpen = { dmPeer = it },
                    onAccept = { req, accept -> scope.launch {
                        runCatching { api(ctx) { Walker.api.respondRequest("Bearer $it", mapOf("id" to req.id, "accept" to accept.toString())) }; loadRequests() }
                            .onFailure { error = it.message } } },
                    onNewRequest = { id -> scope.launch {
                        runCatching { api(ctx) { Walker.api.dmRequest("Bearer $it", mapOf("to" to id)) }; loadRequests() }
                            .onFailure { error = it.message } } })
            }
        } else if (openGroup != null) {
            ChatHeader(openGroup!!.name) { openGroup = null }
            LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(messages) { m ->
                    GroupBubble(m, me, onReact = { emoji -> scope.launch {
                        runCatching { api(ctx) { Walker.api.react("Bearer $it", mapOf("messageId" to m.id, "emoji" to emoji)) }; tick++ }
                            .onFailure { error = it.message } } }, onReply = { replyTo = m })
                }
            }
            Composer(draft, { draft = it }, replyTo?.body, onCancelReply = { replyTo = null }) { text, gif ->
                val g = openGroup ?: return@Composer
                scope.launch {
                    runCatching {
                        val body = buildMap { put("groupId", g.id); put("body", text); replyTo?.let { put("replyTo", it.id) }; gif?.let { put("gif", it) } }
                        withGroupAccess(ctx, g.id) { api(ctx) { Walker.api.sendMessage("Bearer $it", body) } }
                        draft = ""; replyTo = null; error = null; tick++
                    }.onFailure { error = if (it is HttpException && it.code() == 403) "Join this group to chat" else it.message }
                }
            }
        } else {
            ChatHeader("Direct · ${dmPeer!!.take(8)}") { dmPeer = null }
            LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(dms) { m ->
                    val mine = m.from_id == me
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                        Surface(color = if (mine) CYellow else Color.White, shape = RoundedCornerShape(12.dp)) {
                            Text(m.body, Modifier.padding(10.dp), color = CBlack, fontSize = 13.sp)
                        }
                    }
                }
            }
            Composer(draft, { draft = it }, null, onCancelReply = {}) { text, _ ->
                val peer = dmPeer ?: return@Composer
                scope.launch {
                    runCatching { api(ctx) { Walker.api.sendDm("Bearer $it", mapOf("to" to peer, "body" to text)) }; draft = ""; tick++ }
                        .onFailure { error = it.message }
                }
            }
        }
        error?.let { Text(it, color = CRed, fontSize = 11.sp, modifier = Modifier.padding(10.dp)) }
    }
}

@Composable
private fun ChatHeader(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("‹ Back", color = CRed, modifier = Modifier.combinedClickable(onClick = onBack))
        Spacer(Modifier.width(12.dp))
        Text(title, fontWeight = FontWeight.SemiBold, color = CInk)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupBubble(m: Message, me: String, onReact: (String) -> Unit, onReply: () -> Unit) {
    val mine = m.installation_id == me
    var menu by remember { mutableStateOf(false) }
    val reactions = reactionsOf(m.reactions)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
        Box {
            Surface(color = if (mine) CYellow else Color.White, shape = RoundedCornerShape(12.dp),
                modifier = Modifier.combinedClickable(onClick = {}, onLongClick = { menu = true })) {
                Column(Modifier.padding(10.dp)) {
                    if (!mine) Text(m.installation_id.take(8), color = CMuted, fontSize = 9.sp)
                    if (m.reply_to != null) Text("↪ reply", color = CMuted, fontSize = 9.sp)
                    Text(if (m.gif != null) "🎞 GIF" else m.body, color = CBlack, fontSize = 13.sp)
                }
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                listOf("👍", "🔥", "😂", "❤️").forEach { e ->
                    DropdownMenuItem(text = { Text(e) }, onClick = { menu = false; onReact(e) })
                }
                DropdownMenuItem(text = { Text("Reply") }, onClick = { menu = false; onReply() })
            }
        }
        if (reactions.isNotEmpty()) Text(reactions.entries.joinToString(" ") { "${it.key}${it.value}" }, color = CMuted, fontSize = 10.sp)
    }
}

@Composable
private fun Composer(value: String, onChange: (String) -> Unit, replyPreview: String?, onCancelReply: () -> Unit, onSend: (String, String?) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(10.dp)) {
        replyPreview?.let {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Replying: ${it.take(30)}", color = CMuted, fontSize = 10.sp, modifier = Modifier.weight(1f))
                Text("✕", color = CRed, modifier = Modifier.combinedClickable(onClick = onCancelReply))
            }
        }
        var gifMenu by remember { mutableStateOf(false) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value, onChange, Modifier.weight(1f), placeholder = { Text("Message", fontSize = 12.sp) }, singleLine = true)
            Box {
                TextButton(onClick = { gifMenu = true }) { Text("GIF", color = CRed, fontSize = 12.sp) }
                DropdownMenu(expanded = gifMenu, onDismissRequest = { gifMenu = false }) {
                    listOf("Dance" to GIF_1, "Nice" to GIF_2, "Fire" to GIF_3).forEach { (label, url) ->
                        DropdownMenuItem(text = { Text(label) }, onClick = { gifMenu = false; onSend("", url) })
                    }
                }
            }
            Button(onClick = { if (value.isNotBlank()) onSend(value.trim(), null) }, colors = ButtonDefaults.buttonColors(containerColor = CRed)) { Text("Send") }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DirectList(
    ctx: android.content.Context, me: String, requests: DmRequestsResponse?,
    onOpen: (String) -> Unit, onAccept: (DmRequest, Boolean) -> Unit, onNewRequest: (String) -> Unit
) {
    var newId by remember { mutableStateOf("") }
    Column(Modifier.padding(horizontal = 12.dp).verticalScroll(rememberScrollState())) {
        OutlinedTextField(newId, { newId = it }, Modifier.fillMaxWidth(), label = { Text("Start DM · friend ID") }, singleLine = true)
        Button(onClick = { if (newId.isNotBlank()) onNewRequest(newId.trim()) }, Modifier.fillMaxWidth().padding(vertical = 6.dp),
            colors = ButtonDefaults.buttonColors(containerColor = CBlack)) { Text("Send request") }
        val incoming = requests?.incoming.orEmpty()
        if (incoming.isNotEmpty()) {
            Text("Requests", color = CMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            incoming.forEach { r ->
                Surface(color = Color.White, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(r.from_id.take(10), Modifier.weight(1f), color = CInk)
                        TextButton(onClick = { onAccept(r, true) }) { Text("Accept", color = CRed, fontSize = 12.sp) }
                        TextButton(onClick = { onAccept(r, false) }) { Text("Decline", color = CMuted, fontSize = 12.sp) }
                    }
                }
            }
        }
        val accepted = requests?.outgoing.orEmpty().filter { it.status == "accepted" } + requests?.incoming.orEmpty().filter { it.status == "accepted" }
        if (accepted.isNotEmpty()) {
            Text("Conversations", color = CMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            accepted.forEach { r ->
                val peer = if (r.from_id == me) r.to_id else r.from_id
                Surface(color = Color.White, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).combinedClickable(onClick = { onOpen(peer) })) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(peer.take(10), Modifier.weight(1f), color = CInk)
                        Text("›", color = CMuted)
                    }
                }
            }
        }
        if (incoming.isEmpty() && accepted.isEmpty()) Text("No direct messages yet.", color = CMuted, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
        Spacer(Modifier.height(20.dp))
    }
}
