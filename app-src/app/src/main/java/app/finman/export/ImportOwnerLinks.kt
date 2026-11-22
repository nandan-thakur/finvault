package app.finman.export

import app.finman.data.CardEntry
import app.finman.data.IdEntry
import app.finman.data.PasswordEntry
import java.util.Locale

private val OWNER_TYPES = setOf("CARD", "PASSWORD", "ID")

data class ImportOwnerRef(val type: String, val sourceId: Long) {
    init { require(type in OWNER_TYPES && sourceId > 0) }
}

data class ImportOwnerTarget(
    val type: String,
    val identity: List<String>,
    val existingId: Long? = null,
    val plannedIndex: Int? = null,
) {
    init {
        require(type in OWNER_TYPES)
        require((existingId != null && existingId > 0 && plannedIndex == null) ||
            (existingId == null && plannedIndex != null && plannedIndex >= 0))
    }
}

internal fun importOwnerRef(type: String, id: String): ImportOwnerRef? {
    val normalized = type.trim().uppercase(Locale.ROOT)
    val positive = id.toLongOrNull()?.takeIf { it > 0 } ?: return null
    return normalized.takeIf { it in OWNER_TYPES }?.let { ImportOwnerRef(it, positive) }
}

internal fun ownerIdentity(card: CardEntry) = listOf(card.label, card.holderName, card.number, card.owner)
internal fun ownerIdentity(login: PasswordEntry) = listOf(login.title, login.username, login.url)
internal fun ownerIdentity(id: IdEntry) = listOf(id.label, id.idType, id.idNumber, id.nameOnId)

/** Source IDs are scoped hints, never local row IDs. Only one exact candidate may win. */
internal fun resolveImportOwners(rows: List<GenericRow>, existing: GenericExportData, plan: ImportPlan): ImportPlan {
    data class Key(val type: String, val fields: List<String>)
    val candidates = mutableMapOf<Key, MutableList<ImportOwnerTarget>>()
    fun candidate(target: ImportOwnerTarget) {
        candidates.getOrPut(Key(target.type, target.identity)) { mutableListOf() } += target
    }
    existing.cards.filter { it.id > 0 }.forEach { candidate(ImportOwnerTarget("CARD", ownerIdentity(it), existingId = it.id)) }
    existing.logins.filter { it.id > 0 }.forEach { candidate(ImportOwnerTarget("PASSWORD", ownerIdentity(it), existingId = it.id)) }
    existing.ids.filter { it.id > 0 }.forEach { candidate(ImportOwnerTarget("ID", ownerIdentity(it), existingId = it.id)) }
    plan.cards.forEachIndexed { index, item -> candidate(ImportOwnerTarget("CARD", ownerIdentity(item), plannedIndex = index)) }
    plan.logins.forEachIndexed { index, item -> candidate(ImportOwnerTarget("PASSWORD", ownerIdentity(item), plannedIndex = index)) }
    plan.ids.forEachIndexed { index, item -> candidate(ImportOwnerTarget("ID", ownerIdentity(item), plannedIndex = index)) }

    val targets = mutableMapOf<ImportOwnerRef, ImportOwnerTarget>()
    val ambiguous = mutableSetOf<ImportOwnerRef>()
    rows.forEach { row ->
        val type = when (row.col("type")) { "card" -> "CARD"; "login" -> "PASSWORD"; "id" -> "ID"; else -> return@forEach }
        val ref = importOwnerRef(type, row.col("source_id")) ?: return@forEach
        val identity = when (type) {
            "CARD" -> listOf(row.col("name").ifBlank { "Imported card" }, row.col("holder"), row.col("number"), row.col("owner"))
            "PASSWORD" -> listOf(row.col("name").ifBlank { "Imported login" }, row.col("username"), row.col("url"))
            else -> listOf(row.col("name").ifBlank { "Imported ID" }, row.col("id_type"), row.col("id_number"), row.col("name_on_id"))
        }
        val unique = candidates[Key(type, identity)]?.singleOrNull()
        val previous = targets[ref]
        if (unique == null || (previous != null && previous != unique)) {
            targets.remove(ref)
            ambiguous += ref
        } else if (ref !in ambiguous) targets[ref] = unique
    }
    return plan.copy(documents = plan.documents.map { doc -> doc.copy(ownerTarget = doc.ownerRef?.let(targets::get)) })
}
