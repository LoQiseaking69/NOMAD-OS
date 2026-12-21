package com.hermitech.nomados

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hermitech.nomados.data.BackupCodec
import com.hermitech.nomados.data.BudgetEntity
import com.hermitech.nomados.data.DestinationEntity
import com.hermitech.nomados.data.DocumentEntity
import com.hermitech.nomados.data.EmergencyPacket
import com.hermitech.nomados.data.FxRateEntity
import com.hermitech.nomados.data.toFxTable
import com.hermitech.nomados.data.ItineraryLegEntity
import com.hermitech.nomados.data.NomadDatabase
import com.hermitech.nomados.data.NomadRepository
import com.hermitech.nomados.data.PlanningProfileEntity
import com.hermitech.nomados.data.ReadinessItemEntity
import com.hermitech.nomados.data.RecurringIncomeEntity
import com.hermitech.nomados.data.ReminderEntity
import com.hermitech.nomados.data.ReminderPlanner
import com.hermitech.nomados.data.BackupValidator
import com.hermitech.nomados.data.Seed
import com.hermitech.nomados.data.SourcedFactEntity
import com.hermitech.nomados.data.TransactionEntity
import com.hermitech.nomados.data.cost
import com.hermitech.nomados.data.milestones
import com.hermitech.nomados.data.toEpochMillis
import com.hermitech.nomados.data.toLedger
import com.hermitech.nomados.data.toStay
import com.hermitech.nomados.data.toStayRule
import com.hermitech.nomados.domain.BookingStatus
import com.hermitech.nomados.domain.BudgetStatus
import com.hermitech.nomados.domain.ComplianceEngine
import com.hermitech.nomados.domain.Direction
import com.hermitech.nomados.domain.FinanceEngine
import com.hermitech.nomados.domain.FinanceSnapshot
import com.hermitech.nomados.domain.Fx
import com.hermitech.nomados.domain.FxTable
import com.hermitech.nomados.domain.MonthFlow
import com.hermitech.nomados.domain.ItineraryIssue
import com.hermitech.nomados.domain.MilestoneProgress
import com.hermitech.nomados.domain.Money
import com.hermitech.nomados.domain.Reminder
import com.hermitech.nomados.domain.ReminderEngine
import com.hermitech.nomados.domain.ReserveCheck
import com.hermitech.nomados.domain.Stay
import com.hermitech.nomados.domain.StayAssessment
import com.hermitech.nomados.domain.TravelEngine
import com.hermitech.nomados.reminders.ReminderScheduler
import com.hermitech.nomados.security.DocumentVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

class NomadViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = NomadRepository(NomadDatabase.get(app))
    private val dao = repo.dao
    private val vault = DocumentVault(app)

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    fun clearMessage() { _message.value = null }
    private fun say(text: String) { _message.value = text }
    private val commands = NomadCommands(dao)

    /** Shows a rejected command's reason inline, or runs the write in the background and shows any warning. */
    private fun apply(plan: Plan): String? = when (plan) {
        is Plan.Rejected -> plan.reason
        is Plan.Accepted -> { viewModelScope.launch { plan.run(); plan.note?.let(::say) }; null }
    }

    private val first = combine(
        dao.observeProfile(), dao.observeTransactions(), dao.observeRecurring(), dao.observeBudgets(), dao.observeDestinations()
    ) { p, t, r, b, d -> listOf(p, t, r, b, d) }
    private val second = combine(
        dao.observeLegs(), dao.observeFacts(), dao.observeDocuments(), dao.observeReadiness(), dao.observeReminders()
    ) { l, f, doc, rd, rm -> listOf(l, f, doc, rd, rm) }

    @Suppress("UNCHECKED_CAST")
    val state: StateFlow<UiState> = combine(first, second, dao.observeFxRates()) { a, b, fx ->
        Db(
            a[0] as PlanningProfileEntity?, a[1] as List<TransactionEntity>, a[2] as List<RecurringIncomeEntity>,
            a[3] as List<BudgetEntity>, a[4] as List<DestinationEntity>, b[0] as List<ItineraryLegEntity>,
            b[1] as List<SourcedFactEntity>, b[2] as List<DocumentEntity>, b[3] as List<ReadinessItemEntity>,
            b[4] as List<ReminderEntity>, fx
        )
    }.map { deriveState(it) }.stateIn(viewModelScope, SharingStarted.Eagerly, UiState())

    init {
        viewModelScope.launch { repo.seedIfEmpty() }
        viewModelScope.launch {
            // Wait for the database's first emission: planning from the empty initial state would
            // forget which reminders were already delivered and post them again.
            state.filter { it.loaded }.map { it.upcoming }.distinctUntilChanged().collect { reminders ->
                runCatching { ReminderScheduler.scheduleAll(getApplication<Application>(), reminders) }
            }
        }
    }

    // ---- Ledger ---------------------------------------------------------------

    /** Returns null on success or an error to show inline. */
    fun addTransaction(
        amountText: String, direction: Direction, category: String, date: LocalDate, note: String, reserveOverride: Boolean,
        currencyText: String = ""
    ): String? = apply(commands.addTransaction(state.value, amountText, direction, category, date, note, reserveOverride, currencyText))

    // ---- Exchange rates ---------------------------------------------------------

    /** Records how many base-currency units one unit of [currencyText] is worth on [asOf]. */
    fun saveFxRate(currencyText: String, rateText: String, asOf: LocalDate, source: String): String? =
        apply(commands.saveFxRate(state.value, currencyText, rateText, asOf, source))

    fun deleteFxRate(r: FxRateEntity) = viewModelScope.launch { dao.deleteFxRate(r) }

    fun deleteTransaction(t: TransactionEntity) = viewModelScope.launch { dao.deleteTransaction(t) }

    /** Records each active recurring income not yet recorded this month as an actual transaction. */
    fun recordRecurringIncome() { apply(commands.recordRecurringIncome(state.value)) }

    fun saveRecurring(id: Long, label: String, amountText: String, active: Boolean): String? =
        apply(commands.saveRecurring(state.value, id, label, amountText, active))

    fun deleteRecurring(r: RecurringIncomeEntity) = viewModelScope.launch { dao.deleteRecurring(r) }

    fun saveBudget(category: String, amountText: String): String? = apply(commands.saveBudget(category, amountText))

    fun deleteBudget(b: BudgetEntity) = viewModelScope.launch { dao.deleteBudget(b) }

    fun saveProfile(startText: String, reserveText: String, locked: Boolean, milestonesText: String): String? =
        apply(commands.saveProfile(state.value, startText, reserveText, locked, milestonesText))

    // ---- Destinations and itinerary -------------------------------------------

    fun saveDestination(d: DestinationEntity): String? = apply(commands.saveDestination(d))

    fun deleteDestination(d: DestinationEntity): String? = apply(commands.deleteDestination(state.value, d.id))

    fun saveLeg(
        id: Long, destinationId: Long, arrive: LocalDate, depart: LocalDate, mode: String,
        requested: BookingStatus, confirmationRef: String, note: String
    ): String? = apply(commands.saveLeg(state.value, id, destinationId, arrive, depart, mode, requested, confirmationRef, note))

    fun deleteLeg(l: ItineraryLegEntity) = viewModelScope.launch { dao.deleteLeg(l) }

    // ---- Sourced facts ----------------------------------------------------------

    fun saveFact(f: SourcedFactEntity): String? = apply(commands.saveFact(f))

    fun deleteFact(f: SourcedFactEntity) = viewModelScope.launch { dao.deleteFact(f) }

    // ---- Readiness and reminders -------------------------------------------------

    fun saveReadiness(item: ReadinessItemEntity, requestConfirmed: Boolean): String? = apply(commands.saveReadiness(item, requestConfirmed))

    fun deleteReadiness(item: ReadinessItemEntity) = viewModelScope.launch { dao.deleteReadiness(item) }

    fun addReminder(title: String, due: LocalDate): String? = apply(commands.addReminder(title, due))

    fun completeReminder(r: ReminderEntity) = viewModelScope.launch { dao.saveReminder(r.copy(done = true)) }
    fun deleteReminder(r: ReminderEntity) = viewModelScope.launch { dao.deleteReminder(r) }

    // ---- Vault ---------------------------------------------------------------------

    fun importDocument(uri: Uri, title: String, kind: String, expires: LocalDate?) = viewModelScope.launch {
        try {
            val imported = withContext(Dispatchers.IO) { vault.import(uri) }
            dao.saveDocument(
                DocumentEntity(
                    title = title.ifBlank { imported.displayName }, kind = kind.ifBlank { "Document" },
                    storedFileName = imported.storedFileName, mimeType = imported.mimeType, sizeBytes = imported.sizeBytes,
                    addedAtMillis = System.currentTimeMillis(), expiresEpochDay = expires?.toEpochDay()
                )
            )
            say("Encrypted and saved ${title.ifBlank { imported.displayName }}")
        } catch (e: Exception) {
            say("Could not add the document: ${e.message}")
        }
    }

    fun exportDocument(doc: DocumentEntity, target: Uri) = viewModelScope.launch {
        try {
            withContext(Dispatchers.IO) { vault.exportTo(doc.storedFileName, target) }
            say("Saved a decrypted copy of ${doc.title}")
        } catch (e: Exception) {
            say("Could not export: ${e.message}")
        }
    }

    fun toggleInPacket(doc: DocumentEntity) = viewModelScope.launch { dao.saveDocument(doc.copy(inEmergencyPacket = !doc.inEmergencyPacket)) }

    fun deleteDocument(doc: DocumentEntity) = viewModelScope.launch {
        withContext(Dispatchers.IO) { vault.delete(doc.storedFileName) }
        dao.deleteDocument(doc)
    }

    fun emergencyPacketText(): String {
        val s = state.value
        val finance = s.finance ?: return ""
        return EmergencyPacket.build(
            s.today, finance, s.profile.baseCurrency, s.readiness, s.documents, s.legs.map { it.leg },
            s.destinations.associateBy { it.id }
        )
    }

    // ---- Backup and restore --------------------------------------------------------

    fun exportBackup(target: Uri) = viewModelScope.launch {
        try {
            val json = BackupCodec.encode(repo.snapshot(), System.currentTimeMillis())
            withContext(Dispatchers.IO) {
                getApplication<Application>().contentResolver.openOutputStream(target, "wt")?.use { it.write(json.toByteArray()) }
                    ?: error("Could not open the file")
            }
            say("Backup saved")
        } catch (e: Exception) {
            say("Backup failed: ${e.message}")
        }
    }

    fun importBackup(source: Uri) = viewModelScope.launch {
        try {
            val text = withContext(Dispatchers.IO) {
                getApplication<Application>().contentResolver.openInputStream(source)?.use { input ->
                    BackupCodec.readLimited(input, MAX_BACKUP_BYTES).decodeToString()
                } ?: error("Could not open the file")
            }
            val decoded = try {
                BackupCodec.decode(text)
            } catch (e: IllegalArgumentException) {
                throw e
            } catch (e: Exception) {
                throw IllegalArgumentException("the file is damaged or not a NOMAD OS backup")
            }
            val check = BackupValidator.check(decoded)
            if (!check.ok) {
                say("Restore stopped, nothing was changed: " + check.problems.take(3).joinToString("; ") +
                    if (check.problems.size > 3) " (and ${check.problems.size - 3} more)" else "")
                return@launch
            }
            repo.restore(check.data)
            val missing = check.data.documents.count { !vault.exists(it.storedFileName) }
            val notes = buildList {
                addAll(check.fixes)
                if (missing > 0) add("$missing vault file(s) are not on this device")
            }
            say(if (notes.isEmpty()) "Backup restored" else "Backup restored. " + notes.joinToString(". ") + ".")
        } catch (e: Exception) {
            say("Restore failed: ${e.message}")
        }
    }

    private companion object {
        const val MAX_BACKUP_BYTES = 20 * 1024 * 1024
    }
}
