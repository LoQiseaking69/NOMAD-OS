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
import androidx.compose.material3.Divider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.hermitech.nomados.data.ArbitrageOpportunityEntity
import com.hermitech.nomados.data.ArbitrageStatus
import com.hermitech.nomados.ui.PanelBg

@Composable
fun ArbitrageScreen(vm: ArbitrageViewModel) {
    val connections by vm.connections.collectAsState()
    val opportunities by vm.opportunities.collectAsState()
    val audit by vm.audit.collectAsState()
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Electronics arbitrage", style = MaterialTheme.typography.headlineSmall)
            Text("Discover and score electronics-sector services. Recommendations never place orders or send messages automatically.")
        }
        item {
            Card(colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = PanelBg)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Connector health", style = MaterialTheme.typography.titleMedium)
                    connections.forEach { c ->
                        Text("${c.displayName}: ${c.status}")
                        c.lastError?.let { Text("Last error: $it", color = MaterialTheme.colorScheme.error) }
                    }
                    Button(onClick = vm::refreshHealth, enabled = connections.isNotEmpty()) { Text("Run read-only health check") }
                    Text("Fiverr discovery/vetting is available through the enabled MCP connector. Checkout, messaging, and order acceptance remain explicit user actions.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item { Text("Recommendations", style = MaterialTheme.typography.titleLarge) }
        if (opportunities.isEmpty()) item {
            Text("No sourced opportunities yet. Add a buyer requirement, then run Fiverr discovery through the connector; NOMAD-OS will keep missing facts as unknown.")
        }
        items(opportunities, key = { it.id }) { item -> OpportunityCard(item, vm) }
        item {
            Divider()
            Text("Recent audit", style = MaterialTheme.typography.titleMedium)
            audit.take(5).forEach { Text("${it.action}: ${it.decision}", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun OpportunityCard(item: ArbitrageOpportunityEntity, vm: ArbitrageViewModel) {
    Card(colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = PanelBg)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(item.serviceTitle, style = MaterialTheme.typography.titleMedium)
            Text("${item.category} • score ${item.compositeScore}/100 • risk ${item.riskScore}/100")
            Text(item.buyerRequirement)
            Text("Provider facts: ${item.providerUsername ?: "unknown"}; price ${item.priceMinor?.let { "${it / 100.0} ${item.currency}" } ?: "unknown"}; delivery ${item.deliveryDays?.let { "$it days" } ?: "unknown"}")
            Text("Status: ${item.status}", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.markForReview(item) }) { Text("Review") }
                Button(onClick = { vm.approveContact(item) }, enabled = item.status == ArbitrageStatus.NEEDS_REVIEW || item.status == ArbitrageStatus.RECOMMENDED) { Text("Approve contact") }
            }
        }
    }
}
