package com.hermitech.nomados

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Ink = Color(0xFF0A1020)
private val Panel = Color(0xFF151F33)
private val Accent = Color(0xFF6CB6FF)
private val Muted = Color(0xFF9EACC2)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { NomadTheme { NomadDashboard() } }
    }
}

@Composable
private fun NomadTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            background = Ink,
            surface = Panel,
            onBackground = Color.White,
            onSurface = Color.White
        ),
        content = content
    )
}

@Composable
private fun NomadDashboard() {
    val destinations = listOf(
        Destination("Kutaisi", "Georgia", "Primary low-cost base"),
        Destination("Tbilisi", "Georgia", "Services and urban hub"),
        Destination("Zhengzhou", "China", "Required China destination"),
        Destination("Kunming", "China", "Southwest China option"),
        Destination("Hue", "Vietnam", "Lower-cost extended stay"),
        Destination("Da Nang", "Vietnam", "Coastal city base"),
        Destination("Fukuoka", "Japan", "Primary Japan city option"),
        Destination("Kumamoto", "Japan", "Regional alternative")
    )
    Scaffold(
        containerColor = Ink,
        bottomBar = {
            NavigationBar(containerColor = Panel) {
                NavigationBarItem(true, {}, icon = { Icon(Icons.Default.Dashboard, null) }, label = { Text("Command") })
                NavigationBarItem(false, {}, icon = { Icon(Icons.Default.AccountBalanceWallet, null) }, label = { Text("Finance") })
                NavigationBarItem(false, {}, icon = { Icon(Icons.Default.Public, null) }, label = { Text("Places") })
                NavigationBarItem(false, {}, icon = { Icon(Icons.Default.Security, null) }, label = { Text("Security") })
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().background(Ink).padding(padding),
            contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text("NOMAD OS", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                Text("Command center", fontSize = 29.sp, fontWeight = FontWeight.Bold)
                Text("International lifestyle operations", color = Muted)
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard("Available capital", "$10,000", Modifier.weight(1f))
                    MetricCard("Monthly income", "$900", Modifier.weight(1f))
                }
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("PROTECTED RESERVE", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                        Text("$5,000", fontSize = 30.sp, fontWeight = FontWeight.Bold)
                        LinearProgressIndicator(progress = { 0.5f }, modifier = Modifier.fillMaxWidth(), color = Accent)
                        Text("50% of starting capital protected. Reserve is not treated as spendable travel money.", color = Muted, fontSize = 12.sp)
                    }
                }
            }
            item {
                Text("Operating priorities", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                PriorityRow("1", "Preserve emergency reserve", "Never allocate protected funds to routine travel.")
                PriorityRow("2", "Increase recurring income", "Next milestones: $1,200 → $1,800 → $2,500/month.")
                PriorityRow("3", "Verify immigration before booking", "Visa, stay limits, and work permission require authoritative sources.")
            }
            item { Text("Approved destination network", fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
            items(destinations) { destination ->
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(destination.city, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                            Text(destination.country, color = Accent, fontSize = 12.sp)
                            Text(destination.note, color = Muted, fontSize = 12.sp)
                        }
                        Icon(Icons.Default.ChevronRight, null, tint = Muted)
                    }
                }
            }
            item {
                Text("System integrity", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                Text("Planning baseline loaded • Offline shell • Live immigration and pricing feeds not yet connected", color = Muted, fontSize = 12.sp)
            }
        }
    }
}

private data class Destination(val city: String, val country: String, val note: String)

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(label, color = Muted, fontSize = 11.sp)
            Text(value, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun PriorityRow(number: String, title: String, detail: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Surface(color = Color(0xFF203958), shape = RoundedCornerShape(8.dp)) {
            Text(number, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), color = Accent, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(detail, color = Muted, fontSize = 12.sp)
        }
    }
}
