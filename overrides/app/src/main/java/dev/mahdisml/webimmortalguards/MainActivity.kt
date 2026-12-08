package dev.mahdisml.webimmortalguards

import android.net.TrafficStats
import android.os.Process
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.platform.LocalContext
import dev.mahdisml.webimmortalguards.core.AppCore
import dev.mahdisml.webimmortalguards.net.VpnController
import dev.mahdisml.webimmortalguards.ui.MainViewModel
import dev.mahdisml.webimmortalguards.ui.theme.WebImmortalGuardsTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.net.InetSocketAddress
import java.net.Socket

private val Ink = Color(0xFF211A16)
private val Background = Color(0xFF12100F)
private val Panel = Color(0xFF211D1A)
private val PanelLight = Color(0xFF2A241F)
private val Orange = Color(0xFFF28C28)
private val Cream = Color(0xFFFFF3E6)
private val Muted = Color(0xFFB7A99D)
private val Green = Color(0xFF9BCB9A)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val mainViewModel: MainViewModel = viewModel()
            val context = LocalContext.current
            LaunchedEffect(Unit) { mainViewModel.checkPageState(context) }
            WebImmortalGuardsTheme {
                Surface(Modifier.fillMaxSize(), color = Background) {
                    when (mainViewModel.pageState) {
                        0 -> Greeting()
                        1 -> Home()
                        2 -> Settings()
                        else -> LoadingScreen()
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadingScreen() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("Alaki", color = Orange, fontSize = 24.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun Greeting() {
    val context = LocalContext.current
    val vm: MainViewModel = viewModel()
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.Start
    ) {
        ImageMark(Modifier.size(92.dp))
        Spacer(Modifier.height(26.dp))
        Text("MEET ALAKI", color = Orange, fontSize = 12.sp, letterSpacing = 2.2.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Text("A little cat.\nA calmer connection.", color = Cream, fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        Text(
            "Choose which apps use Alaki, keep your connection settings close, and get back to what matters.",
            color = Muted, fontSize = 15.sp, lineHeight = 23.sp
        )
        Spacer(Modifier.height(34.dp))
        Button(
            onClick = { vm.greetingsDone(context) },
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = Ink)
        ) { Text("Get started", fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(18.dp))
        Text("Alaki is a DNS-over-HTTPS proxy helper, not a full privacy VPN.", color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun ImageMark(modifier: Modifier = Modifier) {
    androidx.compose.foundation.Image(
        painter = painterResource(R.drawable.alaki_cat),
        contentDescription = "Alaki orange cat",
        modifier = modifier.clip(RoundedCornerShape(26.dp))
    )
}

@Composable
fun Home() {
    val context = LocalContext.current
    val vm: MainViewModel = viewModel()
    var ping by remember { mutableStateOf("--") }
    var pingStatus by remember { mutableStateOf("Not tested yet") }
    var pingRunning by remember { mutableStateOf(false) }
    var rx by remember { mutableStateOf(TrafficStats.getUidRxBytes(Process.myUid()).coerceAtLeast(0L)) }
    var tx by remember { mutableStateOf(TrafficStats.getUidTxBytes(Process.myUid()).coerceAtLeast(0L)) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { vm.checkVpnState(context) }
    AppCore.OnLifecycleEvent { _, event ->
        if (event == Lifecycle.Event.ON_RESUME) vm.checkVpnState(context)
    }
    LaunchedEffect(Unit) {
        while (true) {
            rx = TrafficStats.getUidRxBytes(Process.myUid()).coerceAtLeast(0L)
            tx = TrafficStats.getUidTxBytes(Process.myUid()).coerceAtLeast(0L)
            delay(5000)
        }
    }

    fun testPing() {
        if (pingRunning) return
        scope.launch {
            pingRunning = true
            ping = "—"
            pingStatus = "Testing resolver..."
            val result = withContext(Dispatchers.IO) {
                try {
                    val resolverIp = when (AppSettings.dns(context)) {
                        "cloudflare" -> "1.1.1.1"
                        "quad9" -> "9.9.9.9"
                        else -> "172.67.162.27"
                    }
                    val started = android.os.SystemClock.elapsedRealtime()
                    Socket().use { it.connect(InetSocketAddress(resolverIp, 443), 3500) }
                    "${android.os.SystemClock.elapsedRealtime() - started} ms"
                } catch (_: Exception) { "Unavailable" }
            }
            ping = result
            pingStatus = if (result == "Unavailable") "Resolver could not be reached" else "Fresh TCP latency result"
            pingRunning = false
        }
    }

    fun toggleConnection() {
        vm.setVpnState(context)
        scope.launch {
            repeat(10) {
                delay(500)
                vm.checkVpnState(context)
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 24.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ImageMark(Modifier.size(48.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Alaki", color = Cream, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text("YOUR LITTLE CONNECTION COMPANION", color = Muted, fontSize = 9.sp, letterSpacing = 1.1.sp)
                }
                IconButtonSurface("⚙") { vm.pageState = 2 }
            }
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = Panel)
            ) {
                Column(Modifier.fillMaxWidth().padding(22.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(if (vm.vpnState) Green else Muted))
                        Spacer(Modifier.width(8.dp))
                        Text(if (vm.vpnState) "PROXY ACTIVE" else "READY WHEN YOU ARE", color = if (vm.vpnState) Green else Muted, fontSize = 11.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        Text("1.5.0", color = Muted, fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(20.dp))
                    Text(if (vm.vpnState) "You're all set." else "Stay in control.", color = Cream, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (vm.vpnState) "Alaki proxy is running. Apps that respect Android proxy settings can use it."
                        else "Turn Alaki on when you want your selected apps to use the proxy.",
                        color = Muted, fontSize = 14.sp, lineHeight = 20.sp
                    )
                    Spacer(Modifier.height(24.dp))
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier.size(204.dp)
                                .clip(CircleShape)
                                .clickable { toggleConnection() },
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(Modifier.fillMaxSize()) {
                                val center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
                                drawCircle(
                                    color = if (vm.vpnState) Orange.copy(alpha = 0.13f) else Muted.copy(alpha = 0.07f),
                                    radius = size.minDimension * 0.49f
                                )
                                drawCircle(
                                    color = if (vm.vpnState) Orange.copy(alpha = 0.52f) else Muted.copy(alpha = 0.22f),
                                    radius = size.minDimension * 0.46f,
                                    style = Stroke(width = 1.5.dp.toPx())
                                )
                                drawCircle(
                                    color = if (vm.vpnState) Orange else PanelLight,
                                    radius = size.minDimension * 0.385f
                                )
                                val iconColor = if (vm.vpnState) Ink else Cream
                                val stroke = 5.dp.toPx()
                                val iconRadius = size.minDimension * 0.19f
                                drawArc(
                                    color = iconColor,
                                    startAngle = 45f,
                                    sweepAngle = 270f,
                                    useCenter = false,
                                    topLeft = androidx.compose.ui.geometry.Offset(center.x - iconRadius, center.y - iconRadius),
                                    size = androidx.compose.ui.geometry.Size(iconRadius * 2f, iconRadius * 2f),
                                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                                )
                                drawLine(
                                    color = iconColor,
                                    start = androidx.compose.ui.geometry.Offset(center.x, center.y - iconRadius * 1.28f),
                                    end = androidx.compose.ui.geometry.Offset(center.x, center.y + iconRadius * 0.12f),
                                    strokeWidth = stroke,
                                    cap = StrokeCap.Round
                                )
                            }
                            Text(
                                if (vm.vpnState) "CONNECTED" else "CONNECT",
                                color = if (vm.vpnState) Ink else Cream,
                                fontSize = 10.sp,
                                letterSpacing = 1.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (vm.vpnState) "Tap to pause Alaki" else "Tap to start your connection",
                        color = Muted, fontSize = 12.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center
                    )
                }
            }
        }
        item {
            Card(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = PanelLight)
            ) {
                Column(Modifier.fillMaxWidth().padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("PING TEST", color = Orange, fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold)
                            Text(pingStatus, color = Muted, fontSize = 11.sp)
                        }
                        Text(ping, color = Cream, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = { testPing() },
                        enabled = !pingRunning,
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = Ink, disabledContainerColor = Panel, disabledContentColor = Muted)
                    ) {
                        if (pingRunning) {
                            CircularProgressIndicator(Modifier.size(17.dp), color = Ink, strokeWidth = 2.dp)
                            Spacer(Modifier.width(9.dp))
                            Text("Testing...")
                        } else {
                            Text(if (ping == "--") "Test ping" else "Test again", fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Measures a fresh TCP connection to your selected DNS resolver, not ICMP ping.", color = Muted, fontSize = 10.sp, lineHeight = 14.sp)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricCard("UID RX", formatBytes(rx), Modifier.weight(1f))
                MetricCard("UID TX", formatBytes(tx), Modifier.weight(1f))
            }
        }
        item {
            Card(Modifier.fillMaxWidth().clickable { vm.pageState = 2 }, shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = PanelLight)) {
                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("🐈", fontSize = 24.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("App routing", color = Cream, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(if (AppSettings.mode(context) == AppSettings.MODE_ONLY) "Only selected apps are configured to use Alaki" else "All apps except selected ones are configured to use Alaki", color = Muted, fontSize = 12.sp)
                    }
                    Text("›", color = Orange, fontSize = 28.sp)
                }
            }
        }
        item {
            Text("A small note", color = Orange, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text("UID RX/TX are cumulative Android app counters, not session totals or exact tunneled traffic.", color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
        }
    }
}

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 10.dp)) {
            Text(label, color = Muted, fontSize = 9.sp, letterSpacing = 0.8.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(7.dp))
            Text(value, color = Cream, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
private fun IconButtonSurface(symbol: String, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(PanelLight).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(symbol, color = Orange, fontSize = 20.sp)
    }
}

@Composable
fun Settings() {
    val context = LocalContext.current
    val vm: MainViewModel = viewModel()
    BackHandler { vm.pageState = 1 }
    var mode by remember { mutableStateOf(AppSettings.mode(context)) }
    var selected by remember { mutableStateOf(AppSettings.selected(context)) }
    var reconnect by remember { mutableStateOf(AppSettings.autoReconnect(context)) }
    var dns by remember { mutableStateOf(AppSettings.dns(context)) }
    val apps = remember { InstalledApps.load(context) }

    fun saveSelection(next: Set<String>) {
        selected = next
        AppSettings.setSelected(context, next)
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButtonSurface("‹") { vm.pageState = 1 }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("Settings", color = Cream, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text("Make Alaki work your way", color = Muted, fontSize = 12.sp)
                }
            }
        }
        item {
            SectionTitle("SPLIT TUNNELING", "Choose which apps are routed through Alaki.")
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModeRow("Only selected apps", "For example, YouTube only", mode == AppSettings.MODE_ONLY) {
                        mode = AppSettings.MODE_ONLY
                        AppSettings.setMode(context, mode)
                    }
                    Divider(color = PanelLight)
                    ModeRow("All except selected", "Keep local apps outside Alaki", mode == AppSettings.MODE_EXCEPT) {
                        mode = AppSettings.MODE_EXCEPT
                        AppSettings.setMode(context, mode)
                    }
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = {
                            mode = AppSettings.MODE_ONLY
                            AppSettings.setMode(context, mode)
                            saveSelection(setOf("com.google.android.youtube"))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Orange)
                    ) { Text("Set YouTube Only") }
                }
            }
        }
        item {
            SectionTitle("YOUR APPS", "${selected.size} selected · ${apps.size} apps found · changes apply after reconnecting")
        }
        items(apps, key = { it.packageName }) { app ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel).clickable {
                    saveSelection(if (selected.contains(app.packageName)) selected - app.packageName else selected + app.packageName)
                }.padding(horizontal = 15.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(app.label, color = Cream, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(app.packageName, color = Muted, fontSize = 10.sp, maxLines = 1)
                }
                Checkbox(
                    checked = selected.contains(app.packageName),
                    onCheckedChange = { checked ->
                        saveSelection(if (checked) selected + app.packageName else selected - app.packageName)
                    },
                    colors = CheckboxDefaults.colors(checkedColor = Orange, uncheckedColor = Muted, checkmarkColor = Ink)
                )
            }
        }
        item {
            SectionTitle("CONNECTION", "Small tools for a steadier connection.")
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Auto reconnect", color = Cream, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text("Restart the local proxy if it stops", color = Muted, fontSize = 11.sp)
                        }
                        Switch(checked = reconnect, onCheckedChange = {
                            reconnect = it
                            AppSettings.setAutoReconnect(context, it)
                        }, colors = SwitchDefaults.colors(checkedThumbColor = Ink, checkedTrackColor = Orange))
                    }
                    Divider(Modifier.padding(vertical = 12.dp), color = PanelLight)
                    Text("DNS over HTTPS provider", color = Cream, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    listOf("auto" to "RethinkDNS · Auto fallback", "cloudflare" to "Cloudflare · Auto fallback", "quad9" to "Quad9 · Auto fallback").forEach { (key, label) ->
                        ModeRow(label, when (key) { "cloudflare" -> "Cloudflare primary · RethinkDNS + Quad9 fallback"; "quad9" -> "Quad9 primary · RethinkDNS + Cloudflare fallback"; else -> "RethinkDNS primary · Cloudflare + Quad9 fallback" }, dns == key) {
                            dns = key
                            AppSettings.setDns(context, key)
                            if (vm.vpnState) VpnController(context).restartProxy()
                        }
                    }
                    Text("DNS changes restart the local proxy automatically when Alaki is connected.", color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
                }
            }
        }
        item {
            SectionTitle("QUICK SETTINGS", "Add Alaki to your Android quick settings panel.")
            Text("Swipe down twice, tap the pencil / edit button, then drag the Alaki tile into your active tiles.", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
        }
        item {
            Text("Alaki 1.4.0  ·  DNS-over-HTTPS proxy helper, not a full VPN.", color = Muted, fontSize = 10.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp))
        }
    }
}

@Composable
private fun SectionTitle(title: String, subtitle: String) {
    Column(Modifier.padding(top = 8.dp, bottom = 2.dp)) {
        Text(title, color = Orange, fontSize = 11.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun ModeRow(title: String, subtitle: String, checked: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Cream, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Muted, fontSize = 11.sp)
        }
        RadioButton(selected = checked, onClick = onClick, colors = RadioButtonDefaults.colors(selectedColor = Orange, unselectedColor = Muted))
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "${bytes} B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format("%.1f MB", mb)
    return String.format("%.1f GB", mb / 1024.0)
}
