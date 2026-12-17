package com.walkerpro.app

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.HealthConnectClient
import com.walkerpro.app.data.*
import com.walkerpro.app.data.Billing
import kotlinx.coroutines.launch
import java.time.LocalDate

private val Bg = Color(0xFFF6F7F8)
private val Ink2 = Color(0xFF11181A)
private val Muted2 = Color(0xFF5B6B6E)
private val Red2 = Color(0xFFD90000)
private val Yellow2 = Color(0xFFFCDC04)
private val Black2 = Color(0xFF0B0B0B)

internal fun auth(ctx: android.content.Context) = InstallationId.get(ctx)

internal suspend fun <T> api(ctx: android.content.Context, block: suspend (String) -> T): T =
    Walker.withAuth(ctx, auth(ctx)) { block(it) }

/* ------------------------------- STATS ------------------------------- */
@Composable
fun StatsScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { SyncRepository(ctx) }
    var days by remember { mutableStateOf<List<DailySteps>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        try {
            val c = HealthConnectClient.getOrCreate(ctx)
            days = repo.readDailyTotals(c, 30)
        } catch (t: Throwable) { error = "Grant Health Connect to see stats" }
    }
    val week = days.takeLast(7)
    val total = week.sumOf { it.steps }
    val avg = if (week.isEmpty()) 0 else total / week.size
    val best = week.maxByOrNull { it.steps }
    val goal = ctx.goal

    Column(Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Stats", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink2)
        Spacer(Modifier.height(14.dp))
        Surface(color = Color.White, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Last 7 days", fontWeight = FontWeight.SemiBold, color = Ink2)
                Spacer(Modifier.height(12.dp))
                BarChart(week, goal)
                Spacer(Modifier.height(12.dp))
                Row {
                    Metric("Total", "$total"); Metric("Average", "$avg"); Metric("Best", "${best?.steps ?: 0}")
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Achievements(week, goal)
        Spacer(Modifier.height(12.dp))
        Surface(color = Color(0xFFFFF6C2), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Week recap", fontWeight = FontWeight.SemiBold, color = Ink2)
                Text(
                    "You walked $total steps in 7 days — that's ${total / 1000} Walker points' worth.",
                    color = Muted2, fontSize = 12.sp
                )
                Text("Days on goal: ${week.count { it.steps >= goal }} of ${week.size}", color = Muted2, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("History", fontWeight = FontWeight.SemiBold, color = Ink2)
        days.takeLast(14).reversed().forEach { d ->
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(d.localDate, Modifier.weight(1f), color = Muted2, fontSize = 12.sp)
                Text("${d.steps}", fontWeight = FontWeight.SemiBold, color = Ink2, fontSize = 13.sp)
            }
        }
        error?.let { Text(it, color = Red2, fontSize = 12.sp) }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun RowScope.Metric(label: String, value: String) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontWeight = FontWeight.Bold, color = Ink2, fontSize = 16.sp)
        Text(label, color = Muted2, fontSize = 10.sp)
    }
}

@Composable
private fun BarChart(days: List<DailySteps>, goal: Long) {
    val max = (days.maxOfOrNull { it.steps } ?: 1L).coerceAtLeast(goal).toFloat()
    Row(Modifier.fillMaxWidth().height(120.dp), verticalAlignment = Alignment.Bottom) {
        days.forEach { d ->
            val f = (d.steps / max).coerceIn(0.02f, 1f)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.width(18.dp).height((100 * f).dp)
                        .background(if (d.steps >= goal) Yellow2 else Color(0xFFE0E0E0), RoundedCornerShape(4.dp))
                )
                Text(d.localDate.takeLast(2), fontSize = 9.sp, color = Muted2)
            }
        }
    }
}

@Composable
private fun Achievements(week: List<DailySteps>, goal: Long) {
    val total = week.sumOf { it.steps }
    val badges = buildList {
        if (week.any { it.steps >= 10000 }) add("10k day")
        if (week.any { it.steps >= goal }) add("Goal hit")
        if (week.count { it.steps >= goal } >= 3) add("3-day streak")
        if (total >= 50000) add("50k club")
        if (total >= 100000) add("100k club")
    }
    if (badges.isEmpty()) return
    Text("Achievements", fontWeight = FontWeight.SemiBold, color = Ink2, fontSize = 14.sp)
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        badges.take(4).forEach { b ->
            Surface(color = Color(0xFFFFF6C2), shape = RoundedCornerShape(20.dp)) {
                Text(b, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), color = Ink2, fontSize = 11.sp)
            }
        }
    }
    Spacer(Modifier.height(4.dp))
}

/* ------------------------------- ALERTS ------------------------------- */
@Composable
fun AlertsScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<Alert>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try {
            items = api(ctx) { Walker.api.alerts("Bearer $it").items }
            api(ctx) { Walker.api.alertsSeen("Bearer $it") }
        } catch (t: Throwable) { error = t.message }
    }
    Column(Modifier.fillMaxSize().background(Bg)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Notifications", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink2, modifier = Modifier.weight(1f))
            TextButton(onClick = { scope.launch { runCatching { items = api(ctx) { Walker.api.alerts("Bearer $it").items } } } }) {
                Text("Refresh", color = Red2, fontSize = 12.sp)
            }
        }
        LazyColumn(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(items) { a ->
                Surface(color = if (a.seen == 1) Color.White else Color(0xFFFFF6C2), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (a.kind == "points") "★" else "•", color = Red2, fontSize = 16.sp)
                        Spacer(Modifier.width(10.dp))
                        Text(a.text, color = Ink2, fontSize = 13.sp)
                    }
                }
            }
            if (items.isEmpty()) item { Text("No notifications yet — earn points or join a group.", color = Muted2, fontSize = 12.sp, modifier = Modifier.padding(16.dp)) }
        }
        error?.let { Text(it, color = Red2, fontSize = 11.sp, modifier = Modifier.padding(10.dp)) }
    }
}

/* ------------------------------- FRIENDS ------------------------------- */
@Composable
fun FriendsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var friends by remember { mutableStateOf<List<Friend>>(emptyList()) }
    var addId by remember { mutableStateOf("") }
    var compare by remember { mutableStateOf<CompareResponse?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }

    suspend fun load() {
        runCatching { friends = api(ctx) { Walker.api.friends("Bearer $it").items } }.onFailure { msg = it.message }
    }
    LaunchedEffect(Unit) { load() }

    Column(Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState()).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("‹ Back", color = Red2, modifier = Modifier.clickable { onBack() })
            Spacer(Modifier.width(12.dp)); Text("Friends", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink2)
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(addId, { addId = it }, Modifier.fillMaxWidth(), label = { Text("Friend installation ID") }, singleLine = true)
        Button(
            onClick = {
                val id = addId.trim(); if (id.isEmpty()) return@Button
                scope.launch {
                    runCatching {
                        api(ctx) { Walker.api.follow("Bearer $it", mapOf("installationId" to id)) }
                        addId = ""; load()
                    }.onFailure { msg = it.message }
                }
            },
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Red2)
        ) { Text("Follow") }
        msg?.let { Text(it, color = Red2, fontSize = 11.sp) }
        friends.forEach { f ->
            Surface(color = Color.White, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(f.installation_id.take(10), fontWeight = FontWeight.SemiBold, color = Ink2)
                        Text("today ${f.today} · yesterday ${f.yesterday}", color = Muted2, fontSize = 11.sp)
                    }
                    TextButton(onClick = {
                        scope.launch { runCatching { compare = api(ctx) { Walker.api.compare("Bearer $it", f.installation_id) } } }
                    }) { Text("Compare", color = Red2, fontSize = 12.sp) }
                }
            }
        }
        compare?.let { c ->
            Surface(color = Color(0xFFFFF6C2), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Text("You vs ${c.other.id?.take(8)}", fontWeight = FontWeight.SemiBold, color = Ink2)
                    Text("Today: ${c.me.today} vs ${c.other.today}", color = Muted2, fontSize = 12.sp)
                    Text("Yesterday: ${c.me.yesterday} vs ${c.other.yesterday}", color = Muted2, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

/* ------------------------------- SUBSCRIPTION ------------------------------- */
@Composable
fun SubscriptionScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var sub by remember { mutableStateOf<SubscriptionResponse?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { runCatching { sub = api(ctx) { Walker.api.subscription("Bearer $it") } } }
    Column(Modifier.fillMaxSize().background(Bg).padding(16.dp)) {
        Text("‹ Back", color = Red2, modifier = Modifier.clickable { onBack() })
        Spacer(Modifier.height(10.dp))
        Text("Walker pro Plus", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink2)
        Text("Double your daily points cap and support the app.", color = Muted2, fontSize = 12.sp)
        Spacer(Modifier.height(16.dp))
        Surface(color = Color.White, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp)) {
                Text("Current plan: ${sub?.plan ?: "free"}", fontWeight = FontWeight.SemiBold, color = Ink2)
                Text("Daily cap: ${sub?.dailyCap ?: 10} points", color = Muted2, fontSize = 12.sp)
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        val act = ctx as? android.app.Activity
                        if (act == null) { msg = "Open from the app to purchase" } else {
                            Billing.purchase(act) { err ->
                                if (err != null) { msg = err } else {
                                    msg = "Purchase started — verifying…"
                                    scope.launch {
                                        runCatching {
                                            sub = api(ctx) { Walker.api.subscription("Bearer $it") }
                                            msg = "Plan: ${sub?.plan}"
                                        }.onFailure { msg = it.message }
                                    }
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Red2)
                ) { Text("Upgrade — ${sub?.price ?: "UGX 4,000 / month"}") }
                msg?.let { Text(it, color = Muted2, fontSize = 11.sp) }
            }
        }
    }
}

/* ------------------------------- SETTINGS ------------------------------- */
@Composable
fun SettingsScreen(
    onGroups: () -> Unit, onWallet: () -> Unit, onFriends: () -> Unit,
    onSubscription: () -> Unit, onSignOut: () -> Unit
) {
    val ctx = LocalContext.current
    var goal by remember { mutableStateOf(ctx.goal) }
    var km by remember { mutableStateOf(ctx.km) }
    var dark by remember { mutableStateOf(ctx.dark) }
    var cal by remember { mutableStateOf(ctx.calories) }
    var rest by remember { mutableStateOf(ctx.restDays) }
    var master by remember { mutableStateOf(ctx.notifMaster) }
    var name by remember { mutableStateOf(ctx.displayName ?: "") }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState())) {
        Text("Settings", Modifier.padding(16.dp), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink2)
        Section("Tracking") {
            Stepper("Daily step goal", "$goal", onMinus = { goal = (goal - 500).coerceAtLeast(1000); ctx.goal = goal },
                onPlus = { goal = (goal + 500).coerceAtMost(30000); ctx.goal = goal })
            SwitchRow("Distance in km", km) { km = it; ctx.km = it }
            SwitchRow("Calorie tracking", cal) { cal = it; ctx.calories = it }
            SwitchRow("Streak rest days", rest) { rest = it; ctx.restDays = it }
            LinkRow("Sync wearables") {
                runCatching {
                    ctx.startActivity(Intent("androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE"))
                }
            }
        }
        Section("Notifications") {
            SwitchRow("All notifications", master) { master = it; ctx.notifMaster = it }
            listOf("achievements" to "Achievements", "daily_goal" to "Daily goal", "chat" to "Chat messages",
                "dm" to "Direct messages", "group" to "Group messages", "passing" to "Passing a friend").forEach { (k, label) ->
                var on by remember { mutableStateOf(Prefs.channel(ctx, k)) }
                SwitchRow(label, on && master) { on = it; Prefs.setChannel(ctx, k, it) }
            }
        }
        Section("Community") {
            LinkRow("Friends & comparison") { onFriends() }
            LinkRow("Groups") { onGroups() }
            LinkRow("Wallet & rewards") { onWallet() }
            LinkRow("Invite friends") {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "Walk with me on Walker pro — earn points for every 1,000 steps. Use my code ${auth(ctx).take(8)}")
                }
                ctx.startActivity(Intent.createChooser(send, "Invite"))
            }
            LinkRow("Hidden friends / bots") { }
        }
        Section("Profile") {
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth().padding(horizontal = 14.dp), label = { Text("Display name") }, singleLine = true)
            Row(Modifier.padding(14.dp)) {
                Button(onClick = {
                    ctx.displayName = name
                    scope.launch { runCatching { api(ctx) { Walker.api.profile("Bearer $it", mapOf("name" to name)) } } }
                }, colors = ButtonDefaults.buttonColors(containerColor = Black2)) { Text("Save name") }
            }
            Text("ID ${auth(ctx).take(12)}…", color = Muted2, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 14.dp))
        }
        Section("Appearance & plan") {
            SwitchRow("Dark theme", dark) { dark = it; ctx.dark = it }
            LinkRow("Walker pro Plus") { onSubscription() }
            LinkRow("Sign out") { onSignOut() }
            LinkRow("About") { }
        }
        Text("Version ${BuildConfig.VERSION_NAME}", color = Muted2, fontSize = 10.sp, modifier = Modifier.padding(16.dp))
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp), color = Muted2, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    Surface(color = Color.White, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Column(Modifier.padding(vertical = 4.dp), content = content)
    }
}

@Composable
private fun SwitchRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Ink2, fontSize = 14.sp)
        Switch(checked = value, onCheckedChange = onChange)
    }
}

@Composable
private fun LinkRow(label: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onClick() }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Ink2, fontSize = 14.sp)
        Text("›", color = Muted2, fontSize = 18.sp)
    }
}

@Composable
private fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Ink2, fontSize = 14.sp)
        TextButton(onClick = onMinus) { Text("−", color = Red2, fontSize = 18.sp) }
        Text(value, color = Ink2, fontWeight = FontWeight.SemiBold)
        TextButton(onClick = onPlus) { Text("+", color = Red2, fontSize = 18.sp) }
    }
}
