package com.hermitech.nomados.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hermitech.nomados.NomadViewModel
import com.hermitech.nomados.UiState
import com.hermitech.nomados.data.DocumentEntity
import com.hermitech.nomados.data.ReadinessItemEntity
import java.time.LocalDate

private val READINESS_KINDS = listOf("INSURANCE", "HEALTH", "CONNECTIVITY", "CONTACT")
private fun kindLabel(k: String) = when (k) {
    "INSURANCE" -> "Insurance"
    "HEALTH" -> "Health"
    "CONNECTIVITY" -> "Connectivity"
    "CONTACT" -> "Emergency contact"
    else -> k
}

@Composable
fun SafetyScreen(s: UiState, vm: NomadViewModel) {
    val context = LocalContext.current
    var addDoc by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf<DocumentEntity?>(null) }
    var editItem by remember { mutableStateOf<ReadinessItemEntity?>(null) }
    var newItem by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<Uri?>(null) }

    val exportDocLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val doc = exporting
        if (uri != null && doc != null) vm.exportDocument(doc, uri)
        exporting = null
    }
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.exportBackup(uri)
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingRestore = uri
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ScreenTitle("SAFETY", "Vault and readiness", "Encrypted documents, cover, contacts and hybrid local/API continuity.") }

        item { SectionHeader("Encrypted document vault") { AddButton("document") { addDoc = true } } }
        item { Text("Files are encrypted with a key held in this phone's secure hardware. They can't be opened on another device.", color = Muted, fontSize = 12.sp) }
        if (s.documents.isEmpty()) item { EmptyNote("No documents. Add passport scans, visas, insurance certificates and tickets.") }
        items(s.documents, key = { "doc${it.id}" }) { d ->
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(d.title, fontWeight = FontWeight.SemiBold)
                        Text("${d.kind} • ${d.sizeBytes / 1024} KB" + (d.expiresEpochDay?.let { " • expires ${LocalDate.ofEpochDay(it)}" } ?: ""), color = Muted, fontSize = 12.sp)
                    }
                    IconButton(onClick = { exporting = d; exportDocLauncher.launch(d.title) }) {
                        Icon(Icons.Default.FileDownload, contentDescription = "Save a decrypted copy of ${d.title}", tint = Muted)
                    }
                    DeleteButton(d.title) { vm.deleteDocument(d) }
                }
                CheckRow("Include in emergency packet", d.inEmergencyPacket) { vm.toggleInPacket(d) }
            }
        }

        item { SectionHeader("Insurance, health, connectivity, contacts") { AddButton("readiness item") { newItem = true } } }
        items(s.readiness, key = { "rd${it.id}" }) { r ->
            val confirmed = r.status == "CONFIRMED"
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.title, fontWeight = FontWeight.SemiBold)
                        Text(kindLabel(r.kind) + (if (r.provider.isNotBlank()) " • ${r.provider}" else "") + (if (r.phone.isNotBlank()) " • ${r.phone}" else ""), color = Muted, fontSize = 12.sp)
                        r.expiresEpochDay?.let { Text("Expires ${LocalDate.ofEpochDay(it)}", color = Muted, fontSize = 12.sp) }
                    }
                    IconButton(onClick = { editItem = r }) { Icon(Icons.Default.Edit, contentDescription = "Edit ${r.title}", tint = Muted) }
                    DeleteButton(r.title) { vm.deleteReadiness(r) }
                }
                if (r.kind != "CONTACT") Pill(if (confirmed) "CONFIRMED • REF ${r.confirmationRef}" else "NOT CONFIRMED", if (confirmed) Good else Warn)
            }
        }

        item { SectionHeader("Emergency packet") }
        item {
            Panel {
                Text("A plain-text summary of contacts, cover, where you are and which documents you hold. Share it with someone you trust.", color = Muted, fontSize = 12.sp)
                Button(onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, "NOMAD OS emergency packet")
                        .putExtra(Intent.EXTRA_TEXT, vm.emergencyPacketText())
                    context.startActivity(Intent.createChooser(send, "Share emergency packet"))
                }) { Text("Share emergency packet") }
            }
        }

        item { SectionHeader("Backup and restore") }
        item {
            Panel {
                Text("Saves every record to a JSON file you choose, such as a cloud folder or USB drive. Vault files stay on this phone: a backup lists them but can't decrypt them elsewhere.", color = Muted, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { backupLauncher.launch("nomad-os-backup-${s.today}.json") }) { Text("Back up") }
                    OutlinedButton(onClick = { restoreLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text("Restore") }
                }
            }
        }
        item {
            Text("Hybrid mode: local records remain available during outages; configured APIs and MCP connectors sync finance and operations when connected. Connection state and stale data are shown explicitly.", color = Muted, fontSize = 11.sp)
        }
    }

    if (addDoc) AddDocumentDialog(vm) { addDoc = false }
    if (newItem) ReadinessDialog(null, vm) { newItem = false }
    editItem?.let { r -> ReadinessDialog(r, vm) { editItem = null } }
    pendingRestore?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Replace all data?") },
            text = { Text("Restoring replaces every record on this phone with the backup's contents.") },
            confirmButton = { TextButton(onClick = { vm.importBackup(uri); pendingRestore = null }) { Text("Restore") } },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun AddDocumentDialog(vm: NomadViewModel, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("") }
    var expires by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            vm.importDocument(uri, title.trim(), kind.trim(), parseDate(expires))
            onDismiss()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a document") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("Title (optional)", title, { title = it }, hint = "Passport")
                Field("Type", kind, { kind = it }, hint = "Passport, visa, insurance")
                Field("Expires (YYYY-MM-DD, optional)", expires, { expires = it })
                error?.let { Text(it, color = Bad, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val bad = expires.isNotBlank() && parseDate(expires) == null
                error = if (bad) "Expiry must look like 2030-05-01" else null
                if (!bad) picker.launch(arrayOf("*/*"))
            }) { Text("Choose file") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ReadinessDialog(existing: ReadinessItemEntity?, vm: NomadViewModel, onDismiss: () -> Unit) {
    var kind by remember { mutableStateOf(existing?.kind ?: "INSURANCE") }
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var provider by remember { mutableStateOf(existing?.provider ?: "") }
    var reference by remember { mutableStateOf(existing?.reference ?: "") }
    var phone by remember { mutableStateOf(existing?.phone ?: "") }
    var confirmed by remember { mutableStateOf(existing?.status == "CONFIRMED") }
    var ref by remember { mutableStateOf(existing?.confirmationRef ?: "") }
    var expires by remember { mutableStateOf(existing?.expiresEpochDay?.let { LocalDate.ofEpochDay(it).toString() } ?: "") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    FormDialog(if (existing == null) "Add item" else "Edit ${existing.title}", onDismiss, onSave@{
        val exp = if (expires.isBlank()) null else parseDate(expires) ?: return@onSave "Expiry must look like 2027-06-30"
        vm.saveReadiness(
            (existing ?: ReadinessItemEntity(kind = kind, title = "")).copy(
                kind = kind, title = title.trim(), provider = provider.trim(), reference = reference.trim(),
                phone = phone.trim(), confirmationRef = ref, expiresEpochDay = exp?.toEpochDay(), notes = notes.trim()
            ),
            requestConfirmed = confirmed && kind != "CONTACT"
        )
    }) {
        RadioGroup(READINESS_KINDS, kind, ::kindLabel) { kind = it }
        Field(if (kind == "CONTACT") "Name" else "Title", title, { title = it })
        Field(if (kind == "CONTACT") "Relationship" else "Provider", provider, { provider = it })
        if (kind != "CONTACT") Field("Policy or plan number", reference, { reference = it })
        Field("Phone", phone, { phone = it })
        if (kind != "CONTACT") {
            Field("Expires (YYYY-MM-DD, optional)", expires, { expires = it })
            CheckRow("Confirmed (purchased or active)", confirmed) { confirmed = it }
            if (confirmed) Field("Confirmation reference (required)", ref, { ref = it })
        }
        Field("Notes", notes, { notes = it })
    }
}
