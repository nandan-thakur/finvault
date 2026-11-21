package app.finman.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** A credit/debit card stored in the vault. Numbers are stored in full; the UI masks them. */
@Entity(tableName = "cards")
data class CardEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,          // e.g. "HDFC Regalia"
    val holderName: String,
    val number: String,         // full PAN, digits only
    val expiryMonth: Int,       // 1..12
    val expiryYear: Int,        // e.g. 2029
    val cvv: String,
    val pin: String = "",
    val notes: String = "",
    /** Who the card belongs to ("Me", "Family member", or a free-text name). Empty = unknown. */
    val owner: String = "",
    /** Issuing bank as entered by the user. Empty = unknown. */
    val bank: String = "",
    /** "Credit" or "Debit". Empty = unknown. */
    val cardType: String = "",
    /** Network override ("Visa", "Mastercard", ...). Empty = auto-detect from the number. */
    val network: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

/** A login credential stored in the vault. */
@Entity(tableName = "passwords")
data class PasswordEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,          // e.g. "Gmail"
    val username: String,
    val password: String,
    val url: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

/** A government/official ID stored in the vault. */
@Entity(tableName = "ids")
data class IdEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val idType: String,         // Aadhaar, PAN, Driving Licence, Passport, Voter ID, Other
    val label: String,          // e.g. "Nandan — Aadhaar"
    val idNumber: String,
    val nameOnId: String = "",
    val validTill: String = "",
    val address: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

/** A plain-text secure note stored in the vault. Not a credential: the body is user-authored text. */
@Entity(tableName = "notes")
data class SecureNoteEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,          // e.g. "Insurance renewal checklist"
    val body: String = "",      // plain text, multiline
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

/**
 * A bank account plus its internet-banking credential, stored in the vault.
 * Distinct from the legacy `bank_passwords` helper (that table held per-card
 * statement PDF passwords and was dropped in MIGRATION_10_11); this is a full
 * account item.
 *
 * [passwordUpdatedAt] records when the internet-banking password was last
 * changed. It defaults to the item's creation time, is user-editable in the
 * form, and is bumped to "now" only when the password itself is edited in
 * the form. Merely viewing the item never touches it.
 */
@Entity(tableName = "bank_accounts")
data class BankAccountEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,          // e.g. "HDFC Savings"
    val bankName: String,
    val accountNumber: String,  // stored in full; the UI masks it
    val ifsc: String = "",
    val branch: String = "",
    /** "Savings", "Current", or free text. Empty = unknown. */
    val accountType: String = "",
    val holderName: String = "",
    /** Internet-banking user id / customer id. Empty when not stored. */
    val ibUserId: String = "",
    /** Internet-banking password. Empty when not stored. */
    val ibPassword: String = "",
    /** Epoch ms when ibPassword was last changed; see class doc. */
    val passwordUpdatedAt: Long = System.currentTimeMillis(),
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)
