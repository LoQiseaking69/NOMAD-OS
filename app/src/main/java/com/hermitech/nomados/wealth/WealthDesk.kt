package com.hermitech.nomados.wealth

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * The wealth desk: Hermes agents that run Ant's personal wealth strategy, managed from NOMAD OS and
 * kept apart from HermiTech's C-suite and CortexBoard. Each agent works from its soul.md, posts
 * what it's doing as notes, and asks for anything that moves money or changes a live system as a
 * proposal that only Ant decides, here in the app.
 */
@Entity(tableName = "wealth_agents")
data class WealthAgentEntity(
    @PrimaryKey val id: String,
    val title: String,
    val focus: String,
    val soul: String,
    val soulVersion: Int = 1,
    val enabled: Boolean = true,
    val lastSeenMillis: Long? = null,
)

@Entity(tableName = "wealth_notes")
data class WealthNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val agentId: String,
    val state: String, // STARTED, PROGRESS, DONE, BLOCKED
    val text: String,
    val ref: String? = null,
    val atMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "wealth_proposals")
data class WealthProposalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val agentId: String,
    val kind: String,
    val title: String,
    val detail: String,
    val amountMinor: Long? = null,
    val currency: String? = null,
    /** How to reverse it, or "irreversible". */
    val undo: String,
    val status: String = ProposalStatus.PENDING,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val decidedAtMillis: Long? = null,
    val decisionNote: String? = null,
)

object ProposalStatus {
    const val PENDING = "PENDING"
    const val APPROVED = "APPROVED"
    const val REJECTED = "REJECTED"
    const val WITHDRAWN = "WITHDRAWN"
    const val DONE = "DONE"
}

/** What a proposal asks for. Every kind is decided by Ant; the kind says what's at stake. */
val PROPOSAL_KINDS = listOf("ALLOCATION", "TRANSFER", "TRADE_PLAN", "BOT_PARAMETERS", "TAX_STEP", "PROTECTION", "INCOME", "RESEARCH", "OTHER")

val NOTE_STATES = listOf("STARTED", "PROGRESS", "DONE", "BLOCKED")

@Dao
interface WealthDao {
    @Query("SELECT * FROM wealth_agents ORDER BY id") fun observeAgents(): Flow<List<WealthAgentEntity>>
    @Query("SELECT * FROM wealth_agents ORDER BY id") suspend fun agents(): List<WealthAgentEntity>
    @Query("SELECT * FROM wealth_agents WHERE id = :id") suspend fun agent(id: String): WealthAgentEntity?
    @Upsert suspend fun saveAgent(agent: WealthAgentEntity)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertAgentsIfMissing(agents: List<WealthAgentEntity>)
    @Query("UPDATE wealth_agents SET lastSeenMillis = :at WHERE id = :id") suspend fun touch(id: String, at: Long)

    @Insert suspend fun addNote(note: WealthNoteEntity): Long
    @Query("SELECT * FROM wealth_notes ORDER BY atMillis DESC LIMIT :limit") fun observeNotes(limit: Int = 200): Flow<List<WealthNoteEntity>>
    @Query("SELECT * FROM wealth_notes WHERE (:agentId IS NULL OR agentId = :agentId) ORDER BY atMillis DESC LIMIT :limit") suspend fun notes(agentId: String?, limit: Int): List<WealthNoteEntity>
    @Query("DELETE FROM wealth_notes WHERE id NOT IN (SELECT id FROM wealth_notes ORDER BY atMillis DESC LIMIT 2000)") suspend fun trimNotes()

    @Insert suspend fun addProposal(p: WealthProposalEntity): Long
    @Upsert suspend fun saveProposal(p: WealthProposalEntity)
    @Query("SELECT * FROM wealth_proposals WHERE id = :id") suspend fun proposal(id: Long): WealthProposalEntity?
    @Query("SELECT * FROM wealth_proposals ORDER BY CASE status WHEN 'PENDING' THEN 0 ELSE 1 END, createdAtMillis DESC") fun observeProposals(): Flow<List<WealthProposalEntity>>
    @Query("SELECT * FROM wealth_proposals WHERE (:status IS NULL OR status = :status) ORDER BY createdAtMillis DESC LIMIT :limit") suspend fun proposals(status: String?, limit: Int): List<WealthProposalEntity>
}
