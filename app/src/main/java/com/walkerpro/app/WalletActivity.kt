package com.walkerpro.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.walkerpro.app.data.Points
import com.walkerpro.app.data.InstallationId
import com.walkerpro.app.data.Item
import com.walkerpro.app.data.LedgerEntry
import com.walkerpro.app.data.RedeemBody
import com.walkerpro.app.data.Walker
import kotlinx.coroutines.launch
import java.util.UUID
import com.walkerpro.app.data.Rewards

/** Wallet: earn rate, balance, history, and the rewards store. */
class WalletActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Walker.init(this)
        setContent { MaterialTheme { if (BuildConfig.USE_MOCK) WalletScreen(onBack = { finish() }) else ServerWalletScreen(onBack = { finish() }) } }
    }
}

private val Black = Color(0xFF0B0B0B)
private val Yellow = Color(0xFFFCDC04)
private val Red = Color(0xFFD90000)

@Composable
fun WalletScreen(embedded: Boolean = false, onBack: () -> Unit = {}) {
    val ctx = LocalContext.current
    var balance by remember { mutableStateOf(Points.balance(ctx)) }
    var history by remember { mutableStateOf(Points.history(ctx)) }
    var message by remember { mutableStateOf<String?>(null) }
    BackHandler(enabled = !embedded) { onBack() }

    Column(Modifier.fillMaxSize().background(Color(0xFFF7F7F7))) {
        Column(
            Modifier.fillMaxWidth()
                .background(if (embedded) Color(0xFF111111) else Black)
                .then(if (embedded) Modifier else Modifier.statusBarsPadding())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!embedded) {
                Row(Modifier.fillMaxWidth()) {
                    Text("‹ Back", color = Yellow, fontSize = 14.sp,
                        modifier = Modifier.clickable { onBack() })
                }
                Text("Wallet", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            Text("$balance", color = Yellow, fontSize = if (embedded) 34.sp else 44.sp, fontWeight = FontWeight.Bold)
            Text("Walker points", color = Yellow.copy(alpha = 0.75f), fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Text(
                "1 point per 1,000 steps · max ${Points.DAILY_CAP}/day",
                color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp
            )
        }

        message?.let {
            Text(it, Modifier.fillMaxWidth().padding(12.dp), color = Red, fontSize = 13.sp)
        }

        LazyColumn(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text("Redeem", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Black)
            }
            items(Rewards.catalog) { r ->
                Surface(color = Color.White, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Black)
                            Text(r.tag, color = Color(0xFF6B6B6B), fontSize = 11.sp)
                        }
                        Text("${r.cost} pts", color = Red, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Spacer(Modifier.width(10.dp))
                        Button(
                            onClick = {
                                message = if (Points.redeem(ctx, r.cost)) {
                                    balance = Points.balance(ctx); history = Points.history(ctx)
                                    "Redeemed: ${r.name}"
                                } else "Not enough points for ${r.name}"
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Red)
                        ) { Text("Redeem") }
                    }
                }
            }
            item { Text("Activity", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Black) }
            items(history) { h ->
                Text(h, color = Color(0xFF444444), fontSize = 12.sp)
            }
        }
    }
}


@Composable
fun ServerWalletScreen(embedded: Boolean = false, onBack: () -> Unit = {}) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var balance by remember { mutableStateOf(0) }
    var ledger by remember { mutableStateOf<List<LedgerEntry>>(emptyList()) }
    var streak by remember { mutableStateOf(0) }
    var items by remember { mutableStateOf<List<Item>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    BackHandler(enabled = !embedded) { onBack() }

    suspend fun refresh() {
        try {
            val w = Walker.withAuth(ctx, InstallationId.get(ctx)) { Walker.api.wallet("Bearer $it") }
            balance = w.balance; ledger = w.ledger
            items = Walker.api.catalog().items
        } catch (t: Throwable) { message = "Backend unreachable: ${t.message}" } finally { loading = false }
    }
    LaunchedEffect(Unit) { refresh() }

    Column(Modifier.fillMaxSize().background(Color(0xFFF7F7F7)).verticalScroll(rememberScrollState())) {
        Column(
            Modifier.fillMaxWidth()
                .background(if (embedded) Color(0xFF111111) else Black)
                .then(if (embedded) Modifier else Modifier.statusBarsPadding())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!embedded) {
                Row(Modifier.fillMaxWidth()) {
                    Text("‹ Back", color = Yellow, fontSize = 14.sp,
                        modifier = Modifier.clickable { onBack() })
                }
                Text("Wallet", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            Text("$balance", color = Yellow, fontSize = if (embedded) 34.sp else 44.sp, fontWeight = FontWeight.Bold)
            Text("Walker points · server ledger", color = Yellow.copy(alpha = 0.75f), fontSize = 12.sp)
            Text("streak $streak · 1 pt / 1,000 steps", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
        }
        if (loading && items.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Red) }
        }
        message?.let { Text(it, Modifier.fillMaxWidth().padding(12.dp), color = Red, fontSize = 13.sp) }
        items.forEach { r ->
            Surface(color = Color.White, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Black)
                        Text(r.tag, color = Color(0xFF6B6B6B), fontSize = 11.sp)
                    }
                    Text("${r.cost} pts", color = Red, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Spacer(Modifier.width(10.dp))
                    Button(
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = Red),
                        onClick = {
                            busy = true
                            scope.launch {
                                try {
                                    val res = Walker.withAuth(ctx, InstallationId.get(ctx)) {
                                        Walker.api.redeem("Bearer $it", RedeemBody(r.id, UUID.randomUUID().toString()))
                                    }
                                    message = res.redemption?.let { "Voucher ${it.voucher} · ${it.status}" }
                                        ?: run {
                                            val short = r.cost - balance
                                            if (short > 0) "Need $short more points for ${r.name}" else (res.error ?: "failed")
                                        }
                                    balance = res.balance
                                } catch (t: Throwable) { message = t.message } finally { busy = false }
                            }
                        }
                    ) { Text("Redeem") }
                }
            }
        }
        if (ledger.isNotEmpty()) {
            Text("Activity", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Black)
            ledger.take(12).forEach { e ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Text(
                        (if (e.delta > 0) "+" else "") + "${e.delta}",
                        color = if (e.delta > 0) Color(0xFF1B7F3B) else Red,
                        fontWeight = FontWeight.SemiBold, fontSize = 13.sp
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(e.note ?: e.kind, color = Color(0xFF6B6B6B), fontSize = 12.sp, modifier = Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}
