package com.walkerpro.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.walkerpro.app.data.BoardRow
import com.walkerpro.app.data.GroupRow
import com.walkerpro.app.data.GroupsRepository
import com.walkerpro.app.data.FeedItem
import com.walkerpro.app.data.GroupS
import com.walkerpro.app.data.InstallationId
import com.walkerpro.app.data.Walker
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch

/** M4: groups list + paged leaderboard (blockSize / see-more paging). */
class GroupsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { if (BuildConfig.USE_MOCK) GroupsScreen(onBack = { finish() }) else ServerGroupsScreen(onBack = { finish() }) } }
    }
}

private val Teal = Color(0xFF111111)
private val Yellow = Color(0xFFFCDC04)
private val Red = Color(0xFFD90000)

@Composable
fun GroupsScreen(onBack: () -> Unit = {}) {
    var group by remember { mutableStateOf<GroupRow?>(null) }
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<BoardRow>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    val pageSize = 10

    fun load(reset: Boolean) {
        val g = group ?: return
        if (loading || (done && !reset)) return
        loading = true
        scope.launch {
            val next = if (reset) 0 else rows.size
            val page = GroupsRepository.leaderboard(g.id, next, pageSize)
            rows = if (reset) page else rows + page
            done = page.size < pageSize
            loading = false
        }
    }

    LaunchedEffect(group) { if (group != null) { rows = emptyList(); done = false; load(true) } }
    BackHandler { if (group != null) group = null else onBack() }

    Column(Modifier.fillMaxSize().background(Color(0xFFF6F7F8))) {
        Row(Modifier.fillMaxWidth().background(Teal).statusBarsPadding().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("‹ Back", color = Yellow, fontSize = 15.sp,
                modifier = Modifier.clickable { if (group != null) group = null else onBack() })
            Spacer(Modifier.width(14.dp))
            Text(
                group?.name ?: "Groups",
                color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
        }

        if (group == null) {
            LazyColumn(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(GroupsRepository.groups) { g ->
                    Surface(color = Color(0xFFFFF6C2), shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().clickable { group = g }) {
                        Column(Modifier.padding(16.dp)) {
                            Text(g.name, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Color(0xFF11181A))
                            Text("${g.members} members · goal ${g.goal}", color = Color(0xFF5B6B6E), fontSize = 12.sp)
                        }
                    }
                }
            }
        } else {
            LazyColumn(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(rows) { r ->
                    Surface(color = if (r.isMe) Color(0xFFFFF3B0) else Color.White,
                        shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${r.rank}", Modifier.width(34.dp), fontWeight = FontWeight.Bold, color = Red)
                            Text(r.name, Modifier.weight(1f), fontSize = 14.sp)
                            Text("${r.steps}", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        }
                    }
                }
                item {
                    Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                        if (done) Text("End of board", color = Color(0xFF5B6B6E), fontSize = 12.sp)
                        else Button(onClick = { load(false) }, enabled = !loading) {
                            Text(if (loading) "Loading…" else "See more")
                        }
                    }
                }
            }
        }
    }
}


/** Server-backed groups: every member's steps come from the backend, so they are
 *  visible even when that member has never opened the app. */
@Composable
fun ServerGroupsScreen(embedded: Boolean = false, onBack: () -> Unit = {}) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var groups by remember { mutableStateOf<List<GroupS>>(emptyList()) }
    var open by remember { mutableStateOf<GroupS?>(null) }
    var feed by remember { mutableStateOf<List<FeedItem>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var me by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var invite by remember { mutableStateOf("") }
    var joinMsg by remember { mutableStateOf<String?>(null) }

    suspend fun auth(): String {
        me = InstallationId.get(ctx)
        return "Bearer " + Walker.ensureToken(ctx, me)
    }
    suspend fun refresh() {
        loading = true
        try {
            groups = Walker.withAuth(ctx, InstallationId.get(ctx)) { Walker.api.groups("Bearer $it").items }
        } catch (t: Throwable) { error = t.message } finally { loading = false }
    }
    LaunchedEffect(Unit) { refresh() }
    BackHandler(enabled = !embedded) { if (open != null) open = null else onBack() }
    BackHandler(enabled = embedded && open != null) { open = null }
    LaunchedEffect(open) {
        open?.let { g ->
            try {
                feed = Walker.withAuth(ctx, InstallationId.get(ctx)) { Walker.api.feed("Bearer $it", g.id).items }
            } catch (t: Throwable) { error = t.message }
        }
    }

    Column(Modifier.fillMaxSize().background(Color(0xFFF6F7F8))) {
        if (!embedded) {
            Row(
                Modifier.fillMaxWidth().background(Teal).statusBarsPadding().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("‹ Back", color = Yellow, fontSize = 15.sp,
                    modifier = Modifier.clickable { if (open != null) open = null else onBack() })
                Spacer(Modifier.width(14.dp))
                Text(open?.name ?: "Groups", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            }
        } else if (open != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("‹ Back", color = Red, fontSize = 14.sp, modifier = Modifier.clickable { open = null })
                Spacer(Modifier.width(10.dp))
                Text(open!!.name, fontWeight = FontWeight.SemiBold, color = Color(0xFF11181A), fontSize = 15.sp)
            }
        }
        error?.let { Text(it, Modifier.padding(12.dp), color = Red, fontSize = 12.sp) }

        if (loading && groups.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Red) }
        } else if (open == null) {
            Column(Modifier.padding(12.dp).verticalScroll(rememberScrollState())) {
                if (groups.isEmpty()) {
                    Button(
                        onClick = { scope.launch { try {
                            Walker.api.createGroup("Bearer " + Walker.ensureToken(ctx, InstallationId.get(ctx)),
                                mapOf("name" to "Kampala Walkers", "goal" to "6000")); refresh()
                        } catch (t: Throwable) { error = t.message } } },
                        colors = ButtonDefaults.buttonColors(containerColor = Red)
                    ) { Text("Create my first group") }
                }
                OutlinedTextField(
                    value = invite,
                    onValueChange = { invite = it },
                    label = { Text("Paste invite code", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                )
                Button(
                    onClick = {
                        val code = invite.trim()
                        if (code.isEmpty()) { joinMsg = "Enter a group code" } else {
                            scope.launch {
                                try {
                                    Walker.withAuth(ctx, InstallationId.get(ctx)) {
                                        Walker.api.joinGroup("Bearer $it", mapOf("groupId" to code))
                                    }
                                    joinMsg = "Joined $code"; invite = ""; refresh()
                                } catch (t: Throwable) { joinMsg = "Could not join: ${t.message}" }
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0B0B0B)),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                ) { Text("Join group") }
                joinMsg?.let { Text(it, color = Red, fontSize = 11.sp, modifier = Modifier.padding(bottom = 6.dp)) }
                groups.forEach { g ->
                    Surface(color = Color(0xFFFFF6C2), shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { open = g }) {
                        Column(Modifier.padding(16.dp)) {
                            Text(g.name, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Color(0xFF0B0B0B))
                            Text("${g.members} members · goal ${g.goal}", color = Color(0xFF5B6B6E), fontSize = 12.sp)
                        }
                    }
                }
            }
        } else {
            Column(Modifier.padding(12.dp).verticalScroll(rememberScrollState())) {
                feed.forEachIndexed { i, f ->
                    Surface(color = if (f.installation_id == me) Color(0xFFFFF3B0) else Color.White,
                        shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}", Modifier.width(30.dp), fontWeight = FontWeight.Bold, color = Red)
                            Box(
                                Modifier.size(30.dp).background(Color(0xFFFCDC04), RoundedCornerShape(50)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    (if (f.installation_id == me) "YO" else f.installation_id.take(2)).uppercase(),
                                    fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0B0B0B)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                if (f.installation_id == me) "You" else f.installation_id.take(8),
                                Modifier.weight(1f), fontSize = 14.sp
                            )
                            val delta = f.steps - f.prevSteps
                            if (f.prevSteps > 0) Text(
                                if (delta >= 0) "▲ $delta" else "▼ ${-delta}",
                                color = if (delta >= 0) Color(0xFF1B7F3B) else Red,
                                fontSize = 10.sp, modifier = Modifier.padding(end = 8.dp)
                            )
                            Text("${f.steps}", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
