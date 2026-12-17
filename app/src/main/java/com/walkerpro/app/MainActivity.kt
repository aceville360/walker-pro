package com.walkerpro.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.PermissionController
import com.walkerpro.app.data.Auth
import com.walkerpro.app.data.InstallationId
import com.walkerpro.app.data.Points
import com.walkerpro.app.data.goal
import com.walkerpro.app.data.km
import com.walkerpro.app.data.SyncRepository
import com.walkerpro.app.data.SyncResult
import com.walkerpro.app.data.Walker
import com.walkerpro.app.work.SyncWorker
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Black = Color(0xFF0B0B0B)
private val Yellow = Color(0xFFFCDC04)
private val Red = Color(0xFFD90000)
private val Paper = Color(0xFFF6F7F8)
private val Ink = Color(0xFF11181A)
private val Muted = Color(0xFF5B6B6E)
private val Goal = 5000L
private val MilesPerStep = 0.000473

enum class Range(val label: String, val caption: String) {
    TODAY("Today", "steps today"),
    YESTERDAY("Yesterday", "steps yesterday"),
    WEEK("Week", "steps this week"),
    MONTH("Month", "steps this month")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Auth.init(this)
        Walker.init(this)
        setContent { MaterialTheme(colorScheme = lightColorScheme(primary = Red)) { WalkerApp() } }
    }
}

@Composable
fun WalkerApp() {
    val context = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    val haptics = LocalHapticFeedback.current
    var signedInAs by remember { mutableStateOf(Auth.userId) }
    var overlay by remember { mutableIntStateOf(0) }

    val googleClient = remember {
        val opts = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).requestEmail()
        if (BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()) opts.requestIdToken(BuildConfig.GOOGLE_WEB_CLIENT_ID)
        GoogleSignIn.getClient(context, opts.build())
    }
    val googleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        try {
            val acct = GoogleSignIn.getSignedInAccountFromIntent(res.data).result
            acct?.idToken?.let { Auth.signIn(acct.id ?: "", it); signedInAs = acct.id }
        } catch (_: Throwable) { }
    }

    LaunchedEffect(Unit) { SyncWorker.schedule(context) }

    // Back: close overlay -> return to Home tab -> then default exit.
    BackHandler(enabled = overlay != 0 || tab != 0) {
        if (overlay != 0) overlay = 0 else tab = 0
    }

    Scaffold(
        containerColor = Black,
        bottomBar = {
            NavigationBar(containerColor = Black, tonalElevation = 0.dp) {
                val items = listOf(
                    Triple("Home", Icons.Filled.Home, 0),
                    Triple("Stats", Icons.Filled.List, 1),
                    Triple("Chats", Icons.Filled.Email, 2),
                    Triple("Alerts", Icons.Filled.Notifications, 3),
                    Triple("Settings", Icons.Filled.Settings, 4)
                )
                items.forEach { (label, icon, index) ->
                    NavigationBarItem(
                        selected = tab == index,
                        onClick = {
                            if (tab != index) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            tab = index
                        },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label, fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Black,
                            selectedTextColor = Yellow,
                            indicatorColor = Yellow,
                            unselectedIconColor = Color(0xFFB9B9B9),
                            unselectedTextColor = Color(0xFFB9B9B9)
                        )
                    )
                }
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().background(Paper)) {
            BrandBar(
                signedInAs = signedInAs,
                onSignIn = {
                    if (BuildConfig.GOOGLE_WEB_CLIENT_ID.isBlank())
                        android.widget.Toast.makeText(context, "Set GOOGLE_WEB_CLIENT_ID", android.widget.Toast.LENGTH_LONG).show()
                    else googleLauncher.launch(googleClient.signInIntent)
                }
            )
            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    val forward = targetState > initialState
                    (slideInHorizontally { if (forward) it / 4 else -it / 4 } + fadeIn()) togetherWith
                        (slideOutHorizontally { if (forward) -it / 4 else it / 4 } + fadeOut())
                },
                label = "tab",
                modifier = Modifier.fillMaxSize()
            ) {
                when {
                    overlay == 1 -> FriendsScreen(onBack = { overlay = 0 })
                    overlay == 2 -> SubscriptionScreen(onBack = { overlay = 0 })
                    tab == 0 -> TodayTab(
                        onGroups = { context.startActivity(Intent(context, GroupsActivity::class.java)) },
                        onWallet = { context.startActivity(Intent(context, WalletActivity::class.java)) },
                        onFriends = { overlay = 1 }
                    )
                    tab == 1 -> StatsScreen()
                    tab == 2 -> ChatsScreen()
                    tab == 3 -> AlertsScreen()
                    else -> SettingsScreen(
                        onGroups = { context.startActivity(Intent(context, GroupsActivity::class.java)) },
                        onWallet = { context.startActivity(Intent(context, WalletActivity::class.java)) },
                        onFriends = { overlay = 1 },
                        onSubscription = { overlay = 2 },
                        onSignOut = { Auth.signOut(); Walker.token = null; signedInAs = null; tab = 0 }
                    )
                }
            }
        }
    }
}

@Composable
private fun BrandBar(signedInAs: String?, onSignIn: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Black).statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Walker pro", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        Text(
            if (signedInAs != null) "● signed in" else "Sign in",
            color = Yellow, fontSize = 12.sp,
            modifier = Modifier.clickable { onSignIn() }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TodayTab(onGroups: () -> Unit, onWallet: () -> Unit, onFriends: () -> Unit) {
    val context = LocalContext.current
    val goal = context.goal
    val scope = rememberCoroutineScope()
    val client = remember { HealthConnectManager.client(context) }
    val available = remember { HealthConnectManager.isAvailable(context) }
    val repo = remember { SyncRepository(context) }
    val km = context.km

    var granted by remember { mutableStateOf(false) }
    var range by remember { mutableStateOf(Range.TODAY) }
    var steps by remember { mutableStateOf<Long?>(null) }
    var loading by remember { mutableStateOf(false) }
    var syncResult by remember { mutableStateOf<SyncResult?>(null) }
    var syncing by remember { mutableStateOf(false) }
    var lastSync by remember { mutableStateOf(repo.lastSyncAt()) }

    val permissionLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { granted = it.containsAll(HealthConnectManager.permissions) }

    suspend fun load() {
        if (!granted) { steps = null; return }
        loading = true
        try {
            val (s, e) = when (range) {
                Range.TODAY -> HealthConnectManager.dayWindow(0)
                Range.YESTERDAY -> HealthConnectManager.dayWindow(1)
                Range.WEEK -> HealthConnectManager.lastDaysWindow(7)
                Range.MONTH -> HealthConnectManager.monthWindow()
            }
            steps = HealthConnectManager.stepsBetween(client, s, e)
        } catch (_: Throwable) { steps = null } finally { loading = false }
    }

    LaunchedEffect(available) {
        if (!available) return@LaunchedEffect
        val status = try { client.permissionController.getGrantedPermissions() } catch (_: Throwable) { emptySet() }
        granted = status.containsAll(HealthConnectManager.permissions)
        if (!granted) permissionLauncher.launch(HealthConnectManager.requested)
    }
    LaunchedEffect(granted, range) { load() }

    PullToRefreshBox(
        isRefreshing = loading,
        onRefresh = { scope.launch { load() } },
        modifier = Modifier.fillMaxSize()
    ) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        QuickLinks(onGroups, onWallet, onFriends)
        RangeTabs(range) { range = it }
        val offline = syncResult?.error?.let {
            it.contains("Unable to resolve", true) || it.contains("Failed to connect", true) ||
                it.contains("timeout", true) || it.contains("EPERM", true)
        } ?: false
        if (offline) {
            Text(
                "Offline — showing last synced steps",
                Modifier.fillMaxWidth().background(Color(0xFFFFE0E0)).padding(8.dp),
                color = Red, fontSize = 11.sp, textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(18.dp))

        if (!available) {
            InfoCard("Health Connect not available", "Install or enable Health Connect, then reopen Walker pro.")
        } else if (!granted) {
            ActionCard("Read your steps", "Walker pro reads steps from Health Connect. Nothing leaves the device.") {
                permissionLauncher.launch(HealthConnectManager.requested)
            }
        } else {
            StepRing(range.caption, steps ?: 0L, loading, goal) { scope.launch { load() } }
            Spacer(Modifier.height(10.dp))
            Text(
                if (km) String.format("%.2f km", (steps ?: 0L) * 0.000762)
                else String.format("%.2f mi", (steps ?: 0L) * MilesPerStep),
                Modifier.fillMaxWidth(), textAlign = TextAlign.Center, color = Ink, fontSize = 17.sp
            )
            Spacer(Modifier.height(18.dp))
            GoalCard(steps ?: 0L, goal)
            Spacer(Modifier.height(14.dp))
            SyncCard(
                result = syncResult, lastSync = lastSync, syncing = syncing,
                onSync = {
                    syncing = true
                    scope.launch {
                        syncResult = try { repo.sync(client, goal, background = false) }
                        catch (t: Throwable) {
                            SyncResult(BuildConfig.USE_MOCK, steps ?: 0L, null, null, null, 0, t.message)
                        }
                        val gained = Points.earn(context, syncResult?.todaySteps ?: 0L)
                        if (gained > 0) android.widget.Toast.makeText(context, "+$gained points", android.widget.Toast.LENGTH_SHORT).show()
                        lastSync = repo.lastSyncAt(); syncing = false; load()
                    }
                }
            )
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = {
                scope.launch {
                    try {
                        val now = java.time.Instant.now()
                        HealthConnectManager.seed(client, HealthConnectManager.dayWindow(0).first, now, 4000)
                    } catch (_: Throwable) { }
                    load()
                }
            }, modifier = Modifier.fillMaxWidth()) {
                Text("Seed 4,000 test steps (debug)", color = Muted, fontSize = 11.sp)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    }
}

@Composable
private fun QuickLinks(onGroups: () -> Unit, onWallet: () -> Unit, onFriends: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Friends" to onFriends, "Groups" to onGroups, "Wallet" to onWallet).forEach { (label, action) ->
            Surface(color = Color.White, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f).clickable { action() }) {
                Text(label, Modifier.padding(vertical = 10.dp), textAlign = TextAlign.Center, color = Ink, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun RangeTabs(selected: Range, onSelect: (Range) -> Unit) {
    Row(Modifier.fillMaxWidth().background(Black)) {
        Range.entries.forEach { r ->
            val active = r == selected
            Box(
                Modifier.weight(1f).clickable { onSelect(r) }.padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    r.label,
                    color = if (active) Yellow else Color(0xFFB9B9B9),
                    fontSize = 14.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}

@Composable
private fun StepRing(label: String, steps: Long, loading: Boolean, goal: Long, onRefresh: () -> Unit) {
    val progress = (steps.toFloat() / goal).coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = Muted, fontSize = 14.sp)
        Spacer(Modifier.height(10.dp))
        Box(Modifier.size(230.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 16.dp.toPx(); val inset = stroke / 2
                val arc = Size(size.width - stroke, size.height - stroke)
                drawArc(Color(0xFFE3E3E3), -90f, 360f, false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Round))
                drawArc(Yellow, -90f, 360f * progress, false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (loading && steps == 0L) "…" else "$steps", fontSize = 54.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text("of $goal", color = Muted, fontSize = 12.sp)
            }
        }
        Text("tap to refresh", color = Muted, fontSize = 11.sp, modifier = Modifier.clickable { onRefresh() })
    }
}

@Composable
private fun GoalCard(steps: Long, goal: Long) {
    val pct = ((steps.toFloat() / goal) * 100).toInt()
    Surface(color = Color(0xFFFFF6C2), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text("Daily goal", fontWeight = FontWeight.SemiBold, color = Ink, fontSize = 14.sp)
            Text("$goal steps · $pct% complete", color = Muted, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { (steps.toFloat() / goal).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(8.dp))
        }
    }
}

@Composable
private fun SyncCard(result: SyncResult?, lastSync: Long, syncing: Boolean, onSync: () -> Unit) {
    val mock = result?.mock ?: BuildConfig.USE_MOCK
    Surface(color = Color.White, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Sync", fontWeight = FontWeight.SemiBold, color = Ink, fontSize = 14.sp)
                Spacer(Modifier.width(8.dp))
                Text(if (mock) "MOCK" else "LIVE", color = if (mock) Color(0xFF6B5B00) else Red, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text(
                    if (lastSync == 0L) "never" else SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(lastSync)),
                    color = Muted, fontSize = 11.sp
                )
            }
            Spacer(Modifier.height(8.dp))
            Row {
                Stat("streak", "${result?.todayStreak ?: 0}")
                Stat("steps", "${result?.todaySteps ?: 0}")
                Stat("groups", "${result?.groupCount ?: 0}")
            }
            result?.error?.let { raw ->
                val human = when {
                    raw.contains("implausible_rate") -> "Some steps were filtered — pace looked unrealistic."
                    raw.contains("unverified_origin") -> "Steps from an unverified source counted at 50%."
                    raw.contains("duplicate") -> "Already synced."
                    else -> raw
                }
                Text(human, color = Muted, fontSize = 10.sp)
            }
            if ((result?.todayStreak ?: 0) == 0 && (result?.todaySteps ?: 0) > 0) {
                Text("Reach 5,000 steps today to start a streak", color = Muted, fontSize = 10.sp)
            }
            Spacer(Modifier.height(10.dp))
            Button(onClick = onSync, enabled = !syncing, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Red)) {
                Text(if (syncing) "Syncing…" else "Sync now")
            }
        }
    }
}

@Composable
private fun RowScope.Stat(label: String, value: String) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontWeight = FontWeight.Bold, color = Ink, fontSize = 16.sp)
        Text(label, color = Muted, fontSize = 10.sp)
    }
}

@Composable
private fun InfoCard(title: String, body: String) {
    Surface(color = Color(0xFFFFF3CD), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(18.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = Ink)
            Text(body, color = Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun ActionCard(title: String, body: String, action: () -> Unit) {
    Surface(color = Color(0xFFFFF6C2), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(18.dp)) {
        Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, fontWeight = FontWeight.SemiBold, color = Ink, fontSize = 17.sp)
            Spacer(Modifier.height(6.dp))
            Text(body, color = Muted, fontSize = 12.sp)
            Spacer(Modifier.height(12.dp))
            Button(onClick = action, colors = ButtonDefaults.buttonColors(containerColor = Red)) { Text("Allow Health Connect") }
        }
    }
}

@Composable
private fun ProfileTab(signedInAs: String?, onSignInClick: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
        Text("Profile", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
        Spacer(Modifier.height(16.dp))
        InfoCard(
            if (signedInAs != null) "Signed in" else "Not signed in",
            if (signedInAs != null) "Google account linked. Friends and groups will sync." else "Tap Sign in on the top bar to add friends."
        )
        Spacer(Modifier.height(12.dp))
        InfoCard("Installation ID", InstallationId.get(context).take(18) + "…")
        Spacer(Modifier.height(12.dp))
        InfoCard("Points", "${Points.balance(context)} Walker points · 1 per 1,000 steps")
        if (signedInAs != null) {
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = {
                    Auth.signOut()
                    Walker.token = null
                    onSignInClick()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Sign out", color = Red) }
        }
        Spacer(Modifier.height(20.dp))
        Button(onClick = onSignInClick, modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Black)) { Text("Back to Today") }
    }
}
