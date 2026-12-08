package dev.mahdisml.webimmortalguards

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.platform.LocalContext
import dev.mahdisml.webimmortalguards.core.AppCore
import dev.mahdisml.webimmortalguards.ui.MainViewModel
import dev.mahdisml.webimmortalguards.ui.theme.WebImmortalGuardsTheme

private val Background = Color(0xFF101114)
private val Panel = Color(0xFF1B1D21)
private val PrimaryText = Color(0xFFF4F4F5)
private val SecondaryText = Color(0xFF9A9DA5)
private val Accent = Color(0xFFD5D7DC)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val mainViewModel: MainViewModel = viewModel()
            val context = LocalContext.current

            LaunchedEffect(Unit) {
                mainViewModel.checkPageState(context)
            }

            WebImmortalGuardsTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Background
                ) {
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
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Text("Web Immortal Guards", color = SecondaryText, fontSize = 14.sp)
    }
}

@Composable
fun Greeting() {
    val context = LocalContext.current
    val mainViewModel: MainViewModel = viewModel()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp, vertical = 36.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.Start
    ) {
        Text(
            text = "WEB IMMORTAL GUARDS",
            color = SecondaryText,
            fontSize = 12.sp,
            letterSpacing = 1.8.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(Modifier.height(20.dp))
        Text(
            text = "A quieter, safer connection.",
            color = PrimaryText,
            fontSize = 29.sp,
            lineHeight = 36.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = "This experimental tool helps protect against DNS manipulation. It is not a VPN and does not hide your IP address. Use it only when you need it.",
            color = SecondaryText,
            fontSize = 15.sp,
            lineHeight = 23.sp
        )
        Spacer(Modifier.height(34.dp))
        Button(
            onClick = { mainViewModel.greetingsDone(context) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Accent,
                contentColor = Background
            )
        ) {
            Text("Continue", modifier = Modifier.padding(vertical = 5.dp))
        }
    }
}

@Composable
fun Home() {
    val context = LocalContext.current
    val mainViewModel: MainViewModel = viewModel()

    LaunchedEffect(Unit) {
        mainViewModel.checkVpnState(context)
    }

    var firstResume by remember { mutableStateOf(true) }
    AppCore.OnLifecycleEvent { _, event ->
        if (event == Lifecycle.Event.ON_RESUME) {
            if (firstResume) {
                firstResume = false
            } else {
                mainViewModel.checkVpnState(context)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "WEB IMMORTAL GUARDS",
                color = SecondaryText,
                fontSize = 11.sp,
                letterSpacing = 1.5.sp,
                fontWeight = FontWeight.Medium
            )
            Button(
                onClick = { mainViewModel.pageState = 2 },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Panel,
                    contentColor = PrimaryText
                )
            ) {
                Text("Settings")
            }
        }

        Spacer(Modifier.height(34.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Panel)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 30.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (mainViewModel.vpnState) "Protection is on" else "Protection is off",
                    color = PrimaryText,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = if (mainViewModel.vpnState)
                        "DNS protection is currently active."
                    else
                        "Turn on the service when you need DNS protection.",
                    color = SecondaryText,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(30.dp))
                Switch(
                    checked = mainViewModel.vpnState,
                    onCheckedChange = { mainViewModel.setVpnState(context) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Background,
                        checkedTrackColor = Accent,
                        uncheckedThumbColor = SecondaryText,
                        uncheckedTrackColor = Background,
                        uncheckedBorderColor = SecondaryText
                    )
                )
                Spacer(Modifier.height(18.dp))
                Text(
                    text = if (mainViewModel.vpnState) "ON" else "OFF",
                    color = if (mainViewModel.vpnState) Accent else SecondaryText,
                    fontSize = 12.sp,
                    letterSpacing = 2.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        Spacer(Modifier.height(22.dp))
        Text(
            text = "DNS over HTTPS · Automatic server",
            color = SecondaryText,
            fontSize = 12.sp,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun Settings() {
    val mainViewModel: MainViewModel = viewModel()

    BackHandler {
        mainViewModel.pageState = 1
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 28.dp)
    ) {
        Button(
            onClick = { mainViewModel.pageState = 1 },
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Panel,
                contentColor = PrimaryText
            )
        ) {
            Text("Back")
        }
        Spacer(Modifier.height(30.dp))
        Text(
            text = "Settings",
            color = PrimaryText,
            fontSize = 28.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(22.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = Panel)
        ) {
            Column(Modifier.padding(20.dp)) {
                Text("DNS server", color = PrimaryText, fontSize = 15.sp)
                Spacer(Modifier.height(6.dp))
                Text("Automatic · DNS over HTTPS", color = SecondaryText, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = Panel)
        ) {
            Column(Modifier.padding(20.dp)) {
                Text("About", color = PrimaryText, fontSize = 15.sp)
                Spacer(Modifier.height(6.dp))
                Text("Web Immortal Guards", color = SecondaryText, fontSize = 13.sp)
                Spacer(Modifier.height(4.dp))
                Text("Version 1.2.0", color = SecondaryText, fontSize = 13.sp)
            }
        }
    }
}
