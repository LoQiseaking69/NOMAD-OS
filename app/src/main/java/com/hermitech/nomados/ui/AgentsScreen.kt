package com.hermitech.nomados.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hermitech.nomados.api.ApiArea
import com.hermitech.nomados.api.ApiConfig
import com.hermitech.nomados.domain.Money
import com.hermitech.nomados.wealth.ProposalStatus
import com.hermitech.nomados.wealth.WealthAgentEntity
import com.hermitech.nomados.wealth.WealthProposalEntity
import com.hermitech.nomados.wealth.WealthViewModel
import java.text.DateFormat
import java.util.Date

/** Agents: the wealth desk (agents, live notes, proposals for Ant) and the local API's switches. */
@Composable
fun AgentsScreen(vm: WealthViewModel) {
    var section by rememberSaveable { mutableIntStateOf(0) }
    val proposals by vm.proposals.collectAsState()
    val pending = proposals.count { it.status == ProposalStatus.PENDING }
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = section, containerColor = PanelBg, contentColor = Accent) {
            Tab(section == 0, { section = 0 }, text = { Text(if (pending > 0) "Wealth desk · $pending" else "Wealth desk") })
            Tab(section == 1, { section = 1 }, text = { Text("API") })
        }
        if (section == 0) WealthDesk(vm) else ApiPanel(vm)
    }
}

private fun copy(context: Context, label: String, text: String) {
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
}

private fun whenText(millis: Long?) = millis?.let { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it)) } ?: "never"

@Composable
private fun WealthDesk(vm: WealthViewModel) {
    val agents by vm.agents.collectAsState()
    val notes by vm.notes.collectAsState()
    val proposals by vm.proposals.collectAsState()
    var soulOf by remember { mutableStateOf<WealthAgentEntity?>(null) }
    var deciding by remember { mutableStateOf<Pair<WealthProposalEntity, Boolean>?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ScreenTitle("AGENTS", "Wealth desk", "Your personal wealth-strategy agents. Separate from HermiTech and CortexBoard. They watch, analyse and propose; you decide anything that moves money or changes a live system.") }

        val open = proposals.filter { it.status == ProposalStatus.PENDING }
        item { SectionHeader("Waiting for you · ${open.size}") }
        if (open.isEmpty()) item { EmptyNote("No proposals waiting.") }
        items(open, key = { "p${it.id}" }) { p -> ProposalCard(p, agents.firstOrNull { it.id == p.agentId }?.title, onApprove = { deciding = p to true }, onReject = { deciding = p to false }) }

        item { SectionHeader("Desk agents") }
        items(agents, key = { "a${it.id}" }) { a ->
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(a.title, fontWeight = FontWeight.SemiBold)
                        Text("${a.id} · ${a.focus}", color = Muted, fontSize = 12.sp)
                        Text("soul.md v${a.soulVersion} · last active ${whenText(a.lastSeenMillis)}", color = if (a.lastSeenMillis != null && System.currentTimeMillis() - a.lastSeenMillis < 600_000) Good else Muted, fontSize = 12.sp)
                    }
                    Switch(checked = a.enabled, onCheckedChange = { vm.setAgentEnabled(a, it) })
                }
                notes.firstOrNull { it.agentId == a.id && it.state != "DONE" }?.let { n ->
                    Text("${if (n.state == "BLOCKED") "Blocked: " else ""}${n.text}", color = if (n.state == "BLOCKED") Bad else Good, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                }
                TextButton(onClick = { soulOf = a }) { Text("soul.md") }
            }
        }

        item { SectionHeader("Live notes") }
        if (notes.isEmpty()) item { EmptyNote("Nothing yet. Each agent's work shows here as it happens.") }
        items(notes.take(60), key = { "n${it.id}" }) { n ->
            Row {
                Pill(n.state, when (n.state) { "BLOCKED" -> Bad; "DONE" -> Good; else -> Accent })
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(n.text, fontSize = 13.sp)
                    Text("${n.agentId}${n.ref?.let { " · $it" } ?: ""} · ${whenText(n.atMillis)}", color = Muted, fontSize = 11.sp)
                }
            }
        }

        val decided = proposals.filter { it.status != ProposalStatus.PENDING }.take(30)
        if (decided.isNotEmpty()) {
            item { SectionHeader("Decided") }
            items(decided, key = { "d${it.id}" }) { p -> ProposalCard(p, agents.firstOrNull { it.id == p.agentId }?.title, null, null) }
        }
    }
    soulOf?.let { a ->
        var text by remember(a.id, a.soulVersion) { mutableStateOf(a.soul) }
        FormDialog("${a.title} · soul.md v${a.soulVersion}", onDismiss = { soulOf = null }, onSave = { vm.saveSoul(a, text) }) {
            OutlinedTextField(text, { text = it }, modifier = Modifier.fillMaxWidth().height(420.dp), textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp))
            Text("Saving makes a new version. The agent reads it with get_wealth_soul.", color = Muted, fontSize = 12.sp)
        }
    }
    deciding?.let { (p, approve) ->
        var note by remember(p.id) { mutableStateOf("") }
        FormDialog(if (approve) "Approve proposal ${p.id}?" else "Reject proposal ${p.id}?", onDismiss = { deciding = null }, saveLabel = if (approve) "Approve" else "Reject", onSave = { vm.decide(p, approve, note); null }) {
            Text(p.title, fontWeight = FontWeight.SemiBold)
            p.amountMinor?.let { Text("Amount: ${Money.format(it, p.currency ?: "USD")}") }
            Text("To undo: ${p.undo}", color = Muted, fontSize = 13.sp)
            if (approve) Text("Approving records your decision. NOMAD OS doesn't move money or trade; the agent or you carry it out and mark it done.", color = Warn, fontSize = 12.sp)
            Field("Your words (optional)", note, { note = it })
        }
    }
}

@Composable
private fun ProposalCard(p: WealthProposalEntity, agent: String?, onApprove: (() -> Unit)?, onReject: (() -> Unit)?) {
    var open by remember(p.id) { mutableStateOf(false) }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill(p.kind.replace('_', ' '), NeonPink)
            Spacer(Modifier.width(8.dp))
            Text("#${p.id} · ${agent ?: p.agentId}", color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
            if (p.status != ProposalStatus.PENDING) Pill(p.status, when (p.status) { ProposalStatus.APPROVED, ProposalStatus.DONE -> Good; ProposalStatus.REJECTED -> Bad; else -> Muted })
        }
        Text(p.title, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
        p.amountMinor?.let { Text(Money.format(it, p.currency ?: "USD"), color = Warn) }
        Text(p.detail, color = Muted, fontSize = 13.sp, maxLines = if (open) 80 else 4)
        Text("Undo: ${p.undo}", color = Muted, fontSize = 12.sp)
        p.decisionNote?.let { Text(it, color = Accent, fontSize = 12.sp) }
        Row {
            TextButton(onClick = { open = !open }) { Text(if (open) "Less" else "Full case") }
            Spacer(Modifier.weight(1f))
            if (onReject != null) TextButton(onClick = onReject) { Text("Reject", color = Bad) }
            if (onApprove != null) OutlinedButton(onClick = onApprove) { Text("Approve") }
        }
    }
}

@Composable
private fun ApiPanel(vm: WealthViewModel) {
    val c by vm.config.collectAsState()
    val status by vm.status.collectAsState()
    val agents by vm.agents.collectAsState()
    val calls by vm.apiCalls.collectAsState()
    val context = LocalContext.current
    var portText by remember(c.port) { mutableStateOf(c.port.toString()) }
    var portError by remember { mutableStateOf<String?>(null) }
    var shown by remember { mutableStateOf<Pair<String, String>?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ScreenTitle("AGENTS", "Local API", "Lets CortexBoard and your wealth desk agents use NOMAD OS. It listens on this phone only (127.0.0.1), never on Wi-Fi.") }
        item {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("API", fontWeight = FontWeight.SemiBold)
                        Text(status.detail, color = if (status.running) Good else Muted, fontSize = 12.sp)
                    }
                    Switch(checked = c.enabled, onCheckedChange = vm::setEnabled)
                }
                CheckRow("Keep running in the background (shows a notification)", c.background, vm::setBackground)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(portText, { portText = it; portError = null }, label = { Text("Port") }, singleLine = true, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { portError = vm.setPort(portText) }) { Text("Set") }
                }
                portError?.let { Text(it, color = Bad, fontSize = 12.sp) }
                Text("Address: ${c.mcpUrl()}", fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                TextButton(onClick = { copy(context, "Address", c.mcpUrl()) }) { Text("Copy address") }
                Text("From a computer: adb forward tcp:${c.port} tcp:${c.port}", color = Muted, fontSize = 12.sp)
            }
        }

        item { SectionHeader("Clients") }
        item { Text("Each client gets its own token, so every call is logged under its name. Issuing a new token stops the old one at once.", color = Muted, fontSize = 12.sp) }
        val clients = listOf(ApiConfig.CORTEXBOARD to "CortexBoard (sees everything below except the wealth desk)") + agents.filter { it.enabled }.map { it.id to "${it.title} (wealth desk agent)" }
        items(clients, key = { "c${it.first}" }) { (id, label) ->
            Panel {
                Text(label, fontWeight = FontWeight.SemiBold)
                Text(if (c.tokens.containsKey(id)) "Token issued" else "No token", color = if (c.tokens.containsKey(id)) Good else Muted, fontSize = 12.sp)
                Row {
                    TextButton(onClick = { shown = id to vm.issueToken(id) }) { Text(if (c.tokens.containsKey(id)) "New token" else "Issue token") }
                    if (c.tokens.containsKey(id)) TextButton(onClick = { vm.revoke(id) }) { Text("Revoke", color = Bad) }
                }
            }
        }

        item { SectionHeader("What clients may do") }
        item { Text("Reads show data; writes change it and always keep NOMAD OS's rules (no Thailand, Zhengzhou stays, reserve lock, confirmation references, sourced rules). Writes are logged below.", color = Muted, fontSize = 12.sp) }
        items(ApiArea.entries, key = { "s${it.name}" }) { area ->
            Panel {
                Text(area.label, fontWeight = FontWeight.SemiBold)
                Text(area.blurb, color = Muted, fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CheckRowInline("Read", area in c.read) { vm.setRead(area, it) }
                    Spacer(Modifier.width(16.dp))
                    CheckRowInline("Write", area in c.write) { vm.setWrite(area, it) }
                }
                if (area == ApiArea.SAFETY) CheckRow("Share the emergency packet text", c.emergencyPacket, vm::setPacket)
            }
        }
        item { Text("Never available through the API: document contents, backups and restores, gateway credentials, and approvals that pay or message someone.", color = Muted, fontSize = 12.sp) }

        item { SectionHeader("Recent API activity") }
        if (calls.isEmpty()) item { EmptyNote("No API changes yet.") }
        items(calls, key = { "l${it.id}" }) { e ->
            Column {
                Text("${e.action.removePrefix("API_").lowercase()} · ${e.decision}", fontSize = 13.sp, color = if (e.decision == "REFUSED") Bad else Accent)
                Text("${e.actor.removePrefix("API:")} · ${whenText(e.createdAtMillis)}", color = Muted, fontSize = 11.sp)
            }
        }
    }
    shown?.let { (id, token) ->
        FormDialog("Token for $id", onDismiss = { shown = null }, saveLabel = "Done", onSave = { null }) {
            Text("Copy it now; it isn't shown again. In CortexBoard: SYS → MCP UPLINKS → add NOMAD OS, then paste it.", fontSize = 13.sp)
            Text(token, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            OutlinedButton(onClick = { copy(context, "Token", token) }) { Text("Copy token") }
        }
    }
}

@Composable
private fun CheckRowInline(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label)
    }
}
