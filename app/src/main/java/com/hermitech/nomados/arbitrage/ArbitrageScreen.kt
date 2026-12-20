package com.hermitech.nomados.arbitrage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.hermitech.nomados.data.ArbitrageOpportunityEntity
import com.hermitech.nomados.data.ArbitrageStatus
import com.hermitech.nomados.ui.Accent
import com.hermitech.nomados.ui.Muted
import com.hermitech.nomados.ui.PanelBg

@Composable
fun ArbitrageScreen(vm: ArbitrageViewModel) {
    val connections by vm.connections.collectAsState()
    val opportunities by vm.opportunities.collectAsState()
    val audit by vm.audit.collectAsState()
    var gatewayId by remember { mutableStateOf("primary-gateway") }
    var gatewayName by remember { mutableStateOf("Finance + operations gateway") }
    var endpoint by remember { mutableStateOf("") }
    var scopes by remember { mutableStateOf("finance.read,finance.write,operations.read") }
    var error by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("REMOTE OPS", color = Accent, style = MaterialTheme.typography.labelLarge)
            Text("Gateway control", style = MaterialTheme.typography.headlineSmall)
            Text("Connect finance accounts and routine operations through your own authenticated HTTPS gateway. No provider data is fabricated when it is unavailable.", color = Muted)
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = PanelBg)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Configure API gateway", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(gatewayId, { gatewayId = it }, label = { Text("Gateway ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(gatewayName, { gatewayName = it }, label = { Text("Display name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(endpoint, { endpoint = it }, label = { Text("HTTPS endpoint") }, placeholder = { Text("https://api.example.com") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(scopes, { scopes = it }, label = { Text("Allowed scopes") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(onClick = { error = vm.saveGateway(gatewayId, gatewayName, endpoint, scopes) }) { Text("Save gateway") }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Text("Credentials are resolved by the gateway/Keystore boundary; they are never stored in ordinary app records.", color = Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = PanelBg)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Connection status", style = MaterialTheme.typography.titleMedium)
                    if (connections.isEmpty()) Text("No gateway configured yet.", color = Muted)
                    connections.forEach { c ->
                        Text("${c.displayName}  ·  ${c.status}")
                        Text(if (c.lastSuccessfulSyncMillis == null) "Never synced" else "Last successful sync: ${java.time.Instant.ofEpochMilli(c.lastSuccessfulSyncMillis)}", color = Muted, style = MaterialTheme.typography.bodySmall)
                        c.lastError?.let { Text("Last error: $it", color = MaterialTheme.colorScheme.error) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = vm::refreshHealth, enabled = connections.isNotEmpty()) { Text("Health check") }
                        Button(onClick = vm::syncRemoteEvents, enabled = connections.isNotEmpty()) { Text("Sync finance / ops") }
                    }
                    Text("Sync is read-only at the provider boundary and idempotent in the local event cache. Routine writes require a separate explicit approval path.", color = Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item { Text("Recommendations", style = MaterialTheme.typography.titleLarge) }
        if (opportunities.isEmpty()) item { Text("No sourced opportunities yet. The app keeps missing facts as unknown.", color = Muted) }
        items(opportunities, key = { it.id }) { item -> OpportunityCard(item, vm) }
        item {
            Divider()
            Text("Recent audit", style = MaterialTheme.typography.titleMedium)
            audit.take(5).forEach { Text("${it.action}: ${it.decision}", style = MaterialTheme.typography.bodySmall, color = Muted) }
        }
    }
}

@Composable
private fun OpportunityCard(item: ArbitrageOpportunityEntity, vm: ArbitrageViewModel) {
    Card(colors = CardDefaults.cardColors(containerColor = PanelBg)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(item.serviceTitle, style = MaterialTheme.typography.titleMedium)
            Text("${item.category} • score ${item.compositeScore}/100 • risk ${item.riskScore}/100")
            Text(item.buyerRequirement)
            Text("Provider facts: ${item.providerUsername ?: "unknown"}; price ${item.priceMinor?.let { "${it / 100.0} ${item.currency}" } ?: "unknown"}; delivery ${item.deliveryDays?.let { "$it days" } ?: "unknown"}", color = Muted)
            Text("Status: ${item.status}", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.markForReview(item) }) { Text("Review") }
                Button(onClick = { vm.approveContact(item) }, enabled = item.status == ArbitrageStatus.NEEDS_REVIEW || item.status == ArbitrageStatus.RECOMMENDED) { Text("Approve contact") }
            }
        }
    }
}
