package app.finman.export

import app.finman.data.VaultDao

/** Called inside the same Room write transaction that inserts owners and documents. */
internal fun resolveCommittedOwner(
    target: ImportOwnerTarget,
    plan: ImportPlan,
    dao: VaultDao,
    cards: List<Long>,
    passwords: List<Long>,
    ids: List<Long>,
): Pair<String, Long> {
    val index = target.plannedIndex ?: -1
    val id = target.existingId ?: when (target.type) {
        "CARD" -> cards.getOrNull(index)
        "PASSWORD" -> passwords.getOrNull(index)
        "ID" -> ids.getOrNull(index)
        else -> null
    }
    val identity = if (target.existingId != null) when (target.type) {
        "CARD" -> dao.getCardBlocking(target.existingId)?.let(::ownerIdentity)
        "PASSWORD" -> dao.getPasswordBlocking(target.existingId)?.let(::ownerIdentity)
        "ID" -> dao.getIdBlocking(target.existingId)?.let(::ownerIdentity)
        else -> null
    } else when (target.type) {
        "CARD" -> plan.cards.getOrNull(index)?.let(::ownerIdentity)
        "PASSWORD" -> plan.logins.getOrNull(index)?.let(::ownerIdentity)
        "ID" -> plan.ids.getOrNull(index)?.let(::ownerIdentity)
        else -> null
    }
    check(id != null && id > 0 && identity == target.identity) {
        "A document's linked item changed or was removed. Choose the export again to review its links."
    }
    return target.type to id
}
