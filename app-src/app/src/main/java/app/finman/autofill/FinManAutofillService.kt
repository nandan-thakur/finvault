package app.finman.autofill

import android.app.assist.AssistStructure
import android.content.Intent
import android.graphics.BlendMode
import android.graphics.drawable.Icon
import android.os.Build
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.InlinePresentation
import android.service.autofill.SaveCallback
import android.service.autofill.SaveInfo
import android.service.autofill.SaveRequest
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import android.widget.inline.InlinePresentationSpec
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.v1.InlineSuggestionUi
import app.finman.MainActivity
import app.finman.R
import app.finman.data.FinManDatabase
import app.finman.data.PasswordEntry
import kotlinx.coroutines.runBlocking

/**
 * Intent extras for the MainActivity hand-off.
 *
 * - [EXTRA_AUTOFILL_AUTH_REQUEST]: set on the locked-state auth intent.
 *   MainActivity should run its normal biometric unlock and then finish()
 *   immediately, so the system returns the user to the form that asked to
 *   autofill (and re-issues the fill request, which then succeeds because
 *   the unlock refreshed [AutofillSession]). Without this, tapping the
 *   dataset just opens the whole app and the user never gets back to the form.
 * - [EXTRA_AUTOFILL_SAVE]*: set on the save-confirm intent from
 *   [onSaveRequest]. MainActivity should show a "Save this login?"
 *   confirmation prefilled with the values and insert a [PasswordEntry]
 *   only on confirmation — or update the entry named by
 *   [EXTRA_AUTOFILL_SAVE_UPDATE_ID] when the username already exists for
 *   that site with a different password ("Update saved login?").
 */
const val EXTRA_AUTOFILL_AUTH_REQUEST = "app.finman.autofill.AUTH_REQUEST"
const val EXTRA_AUTOFILL_SAVE = "app.finman.autofill.SAVE"
const val EXTRA_AUTOFILL_SAVE_TITLE = "app.finman.autofill.SAVE_TITLE"
const val EXTRA_AUTOFILL_SAVE_USERNAME = "app.finman.autofill.SAVE_USERNAME"
const val EXTRA_AUTOFILL_SAVE_PASSWORD = "app.finman.autofill.SAVE_PASSWORD"
const val EXTRA_AUTOFILL_SAVE_DOMAIN = "app.finman.autofill.SAVE_DOMAIN"
/** Id of the existing entry to update, or -1 when this is a brand-new login. */
const val EXTRA_AUTOFILL_SAVE_UPDATE_ID = "app.finman.autofill.SAVE_UPDATE_ID"

/**
 * System autofill for logins and payment cards from the FinMan vault.
 *
 * Field detection: explicit autofill hints first (USERNAME/PASSWORD,
 * EMAIL_ADDRESS, CREDIT_CARD_*), falling back to inputType for password
 * fields and "field right before the password field" for usernames.
 *
 * Matching:
 * - In a browser the package is just the browser ("chrome"), so the
 *   request's web domain ([AssistStructure.ViewNode.webDomain]) is used
 *   instead and matched against each login's URL/title. When a web domain
 *   is present it is authoritative: package matching is NOT consulted.
 * - In apps, the package name is matched against login titles/URLs.
 * - There is NO fall-back-to-all-entries: an unmatched app/site gets a
 *   single clearly-labelled "No matching login" dataset (which opens the
 *   app so the login can be added), never every credential in the vault.
 * - All matches are shown (no 10-cap), logins ranked exact-domain first,
 *   and every card suggestion carries its last 4 digits so look-alike
 *   cards ("Amex Gold" vs "Amex Gold Add-on") are distinguishable.
 *
 * Inline (keyboard-strip) suggestions ARE implemented, via the
 * androidx.autofill:autofill artifact ([InlineSuggestionUi] /
 * [UiVersions]) plus the framework [InlinePresentation]. Every dataset
 * below carries BOTH presentations: the [InlinePresentation] for
 * keyboards that asked for inline suggestions (Gboard in Chrome and in
 * apps), and the existing [RemoteViews] presentation as the fallback
 * for clients without inline support. See [InlineState]: inline is
 * only attempted on API 30+, only when the request actually carries an
 * inline request, only up to its max suggestion count, and only with the
 * spec the IME supplied — any failure building one dataset's inline
 * presentation drops just that presentation, never the dataset or the
 * whole response.
 */
class FinManAutofillService : AutofillService() {

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback,
    ) {
        try {
            handleFillRequest(request, callback)
        } catch (e: Exception) {
            // Never crash the system autofill flow; just decline.
            runCatching { callback.onFailure("FinVault autofill error") }
        }
    }

    private fun handleFillRequest(request: FillRequest, callback: FillCallback) {
        val context = applicationContext
        val structure = request.fillContexts.lastOrNull()?.structure
        if (structure == null) {
            callback.onFailure("No assist structure")
            return
        }
        val fields = mutableListOf<DetectedField>()
        val webDomains = mutableSetOf<String>()
        for (i in 0 until structure.windowNodeCount) {
            collectFields(structure.getWindowNodeAt(i).rootViewNode, fields, webDomains)
        }
        val pkg = structure.activityComponent?.packageName ?: ""
        // Browsers report the site here (e.g. "facebook.com"); apps report none.
        val webDomain = webDomains.firstOrNull { it.isNotBlank() }
            ?.lowercase()?.removePrefix("www.")

        // Inline state for this one request (null on API <30, or when the
        // client didn't ask for inline suggestions): shared across every
        // dataset below so the request's max suggestion count is honoured
        // in dataset order — logins first, then cards.
        val inline = InlineState.from(request)

        if (!AutofillSession.isActive(context)) {
            callback.onSuccess(lockedResponse(context, fields, inline))
            return
        }

        val passwordField = fields.firstOrNull { it.isPassword }
        val usernameField = fields.firstOrNull { it.isUsername }
            ?: passwordField?.let { pw ->
                fields.filter { it.isText && !it.isPassword }
                    .lastOrNull { fields.indexOf(it) < fields.indexOf(pw) }
            }
        val cardNumberField = fields.firstOrNull { it.isCardNumber }
        val cardExpiryField = fields.firstOrNull { it.isCardExpiry }
        val cardCvvField = fields.firstOrNull { it.isCardCvv }
        val cardNameField = fields.firstOrNull { it.isCardName }

        if (passwordField == null && cardNumberField == null) {
            callback.onFailure("No fillable fields")
            return
        }

        val response = FillResponse.Builder()
        // SaveInfo is what makes the framework call onSaveRequest at all:
        // without it, a typed login is never offered for saving (see the
        // note on onSaveRequest). Password is the only required id so
        // password-only / two-step logins still trigger; the username is
        // optional so an empty username field can't suppress the prompt.
        // FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE matters for browsers and apps
        // that navigate away from the login screen inside the same
        // activity (Chrome after sign-in): without it the save only fires
        // when the whole activity finishes, which may never happen.
        if (passwordField != null && AutofillSession.isSavePromptEnabled(context)) {
            response.setSaveInfo(loginSaveInfo(usernameField?.id, passwordField.id))
        }
        runBlocking {
            val db = FinManDatabase.get(context)
            if (passwordField != null) {
                val entries = db.vaultDao().getAllPasswords()
                val matches = rankLogins(entries, pkg, webDomain)
                if (matches.isEmpty()) {
                    // Clearly-labelled "no match" — never the whole vault.
                    noMatchDataset(context, passwordField.id, inline)?.let(response::addDataset)
                } else {
                    for (e in matches) {
                        val title = if (e.username.isNotEmpty()) "${e.title} — ${e.username}" else e.title
                        // Inline chip: username is the title, site/label
                        // the subtitle (username-less entries fall back to
                        // the label as the title, with no subtitle).
                        val inlineTitle = e.username.ifEmpty { e.title }
                        val inlineSubtitle =
                            if (e.username.isNotEmpty()) e.title.ifEmpty { null } else null
                        dataset(
                            context, title,
                            usernameField?.id?.let { mapOf(it to AutofillValue.forText(e.username)) }.orEmpty()
                                + mapOf(passwordField.id to AutofillValue.forText(e.password)),
                            inline?.presentation(context, inlineTitle, inlineSubtitle),
                        )?.let(response::addDataset)
                    }
                }
            }
            if (cardNumberField != null) {
                // All cards, alphabetical (DAO order), each with its last 4.
                val cards = db.vaultDao().getAllCards()
                for (c in cards) {
                    val values = mutableMapOf<AutofillId, AutofillValue>()
                    values[cardNumberField.id] = AutofillValue.forText(c.number)
                    cardNameField?.let { values[it.id] = AutofillValue.forText(c.holderName) }
                    cardExpiryField?.let {
                        values[it.id] = AutofillValue.forText(expiryForAutofill(c.expiryMonth, c.expiryYear))
                    }
                    cardCvvField?.let { values[it.id] = AutofillValue.forText(c.cvv) }
                    // Inline chip: "Label ••1234" title, holder name subtitle.
                    val cardTitle = "${c.label} ••${c.number.takeLast(4)}"
                    dataset(
                        context, cardTitle, values,
                        inline?.presentation(context, cardTitle, c.holderName.ifEmpty { null }),
                    )?.let(response::addDataset)
                }
            }
        }
        callback.onSuccess(response.build())
    }

    /**
     * "Save this password?" support. The typed values are read from the
     * save request's structure; if an identical login is already stored,
     * the request just succeeds silently (no duplicate). If the username
     * already exists for the same site/app with a different password, the
     * existing entry's id is passed along so MainActivity offers an
     * UPDATE instead of inserting a second entry. Otherwise the system
     * is asked to launch MainActivity with the [EXTRA_AUTOFILL_SAVE]
     * extras so the user can confirm the save there — the service never
     * writes a credential without the user confirming it.
     *
     * Root-cause note (UX round 3): the framework only ever calls this
     * when a [FillResponse] returned for the fill session carries a
     * [SaveInfo] — and no response built here ever set one, so this whole
     * path was dead code. [handleFillRequest] and [lockedResponse] now set
     * SaveInfo on their responses (see [loginSaveInfo]).
     *
     * When the save prompt is disabled in Settings
     * ([AutofillSession.isSavePromptEnabled]) this succeeds silently with
     * no prompt, and no SaveInfo is attached in the first place.
     */
    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        try {
            if (!AutofillSession.isSavePromptEnabled(applicationContext)) {
                callback.onSuccess()
                return
            }
            val structure = request.fillContexts.lastOrNull()?.structure
                ?: return callback.onFailure("No structure to save")
            val fields = mutableListOf<DetectedField>()
            val webDomains = mutableSetOf<String>()
            for (i in 0 until structure.windowNodeCount) {
                collectFields(structure.getWindowNodeAt(i).rootViewNode, fields, webDomains)
            }
            val pkg = structure.activityComponent?.packageName ?: ""
            val webDomain = webDomains.firstOrNull { it.isNotBlank() }
                ?.lowercase()?.removePrefix("www.")

            val passwordField = fields.firstOrNull { it.isPassword }
            val password = passwordField?.value?.takeIf { it.isNotEmpty() }
                ?: return callback.onFailure("No password to save")
            val username = fields.firstOrNull { it.isUsername }?.value
                ?: passwordField.let { pw ->
                    fields.filter { it.isText && !it.isPassword }
                        .lastOrNull { fields.indexOf(it) < fields.indexOf(pw) }
                }?.value.orEmpty()
            val title = webDomain ?: pkg.substringAfterLast('.').ifEmpty { pkg }
            val domain = webDomain ?: pkg

            val entries = runBlocking {
                FinManDatabase.get(applicationContext).vaultDao().getAllPasswords()
            }
            // Same-site test, shared by both branches below: in a browser
            // the web domain is authoritative, in an app the package name.
            // (Previously the exact-match branch skipped the site test
            // entirely for apps, while MainActivity's confirm deduped on
            // username+password only — the two disagreed, so the same
            // credentials reused on a second site were silently dropped
            // after the user tapped Save.)
            val sameSite = { e: PasswordEntry ->
                if (webDomain != null) matchesDomain(e, webDomain) else matchesApp(e, pkg)
            }
            val alreadySaved = entries.any {
                it.username == username && it.password == password && sameSite(it)
            }
            if (alreadySaved) {
                callback.onSuccess()
                return
            }
            // Same username for this site/app, different password: offer an
            // update of that entry instead of a duplicate.
            val updateId = entries.firstOrNull {
                it.username == username && it.password != password && sameSite(it)
            }?.id ?: -1L
            val intent = Intent(applicationContext, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(EXTRA_AUTOFILL_SAVE, true)
                putExtra(EXTRA_AUTOFILL_SAVE_TITLE, title)
                putExtra(EXTRA_AUTOFILL_SAVE_USERNAME, username)
                putExtra(EXTRA_AUTOFILL_SAVE_PASSWORD, password)
                putExtra(EXTRA_AUTOFILL_SAVE_DOMAIN, domain)
                putExtra(EXTRA_AUTOFILL_SAVE_UPDATE_ID, updateId)
            }
            val sender = android.app.PendingIntent.getActivity(
                applicationContext, 1, intent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
            )
            callback.onSuccess(sender.intentSender)
        } catch (e: Exception) {
            runCatching { callback.onFailure("FinVault save error") }
        }
    }

    // ---- helpers ----

    /**
     * SaveInfo for a login form: the password field is the only required
     * id (it must be non-empty and changed for the framework to fire
     * onSaveRequest), the username is optional so an empty username field
     * can't suppress the prompt. FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE makes
     * the save fire as soon as the login screen goes away — browsers and
     * apps navigate to a new screen inside the same activity after
     * sign-in, so waiting for the activity to finish (the default) would
     * often mean the save never fires.
     */
    private fun loginSaveInfo(usernameId: AutofillId?, passwordId: AutofillId): SaveInfo {
        val type = if (usernameId != null) {
            SaveInfo.SAVE_DATA_TYPE_USERNAME or SaveInfo.SAVE_DATA_TYPE_PASSWORD
        } else {
            SaveInfo.SAVE_DATA_TYPE_PASSWORD
        }
        val builder = SaveInfo.Builder(type, arrayOf(passwordId))
            .setFlags(SaveInfo.FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE)
        if (usernameId != null) builder.setOptionalIds(arrayOf(usernameId))
        return builder.build()
    }

    /**
     * Plain fill dataset: [RemoteViews] presentation always, plus the
     * [InlinePresentation] when one was built for this dataset (null
     * means inline didn't apply — no inline request, max count reached,
     * or the build failed — and the dataset is RemoteViews-only).
     */
    private fun dataset(
        context: android.content.Context,
        title: String,
        values: Map<AutofillId, AutofillValue>,
        inlinePresentation: InlinePresentation? = null,
    ): Dataset? {
        if (values.isEmpty()) return null
        val presentation = RemoteViews(context.packageName, R.layout.autofill_dataset).apply {
            setTextViewText(R.id.text, title)
        }
        val builder = Dataset.Builder(presentation)
        for ((id, value) in values) builder.setValue(id, value)
        builder.withInline(inlinePresentation)
        return builder.build()
    }

    /** Labelled "no match" state: opens the app so the login can be added. */
    private fun noMatchDataset(
        context: android.content.Context,
        targetId: AutofillId,
        inline: InlineState?,
    ): Dataset? {
        val presentation = RemoteViews(context.packageName, R.layout.autofill_dataset).apply {
            setTextViewText(R.id.text, "No matching login in FinVault — tap to add one")
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val sender = android.app.PendingIntent.getActivity(
            context, 2, intent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
        )
        return Dataset.Builder(presentation)
            .setValue(targetId, AutofillValue.forText(""))
            .setAuthentication(sender.intentSender)
            .withInline(inline?.presentation(context, "No matching login", "Tap to add one"))
            .build()
    }

    /**
     * Shown when the vault is locked: tapping it runs the small biometric
     * unlock and returns straight to the form (see [EXTRA_AUTOFILL_AUTH_REQUEST]).
     * It no longer just opens the whole app and strands the user there.
     * SaveInfo is attached too when a login form was detected: a first
     * login typed while locked should still be offered for saving —
     * onSaveRequest fires on submit and MainActivity shows the prompt
     * once the user unlocks.
     */
    private fun lockedResponse(
        context: android.content.Context,
        fields: List<DetectedField>,
        inline: InlineState?,
    ): FillResponse {
        val response = FillResponse.Builder()
        val target = fields.firstOrNull { it.isPassword || it.isCardNumber } ?: return response.build()
        val passwordField = fields.firstOrNull { it.isPassword }
        val usernameField = fields.firstOrNull { it.isUsername }
            ?: passwordField?.let { pw ->
                fields.filter { it.isText && !it.isPassword }
                    .lastOrNull { fields.indexOf(it) < fields.indexOf(pw) }
            }
        if (passwordField != null && AutofillSession.isSavePromptEnabled(context)) {
            response.setSaveInfo(loginSaveInfo(usernameField?.id, passwordField.id))
        }
        val presentation = RemoteViews(context.packageName, R.layout.autofill_dataset).apply {
            setTextViewText(R.id.text, "Unlock FinVault to autofill")
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(EXTRA_AUTOFILL_AUTH_REQUEST, true)
        }
        val sender = android.app.PendingIntent.getActivity(
            context, 0, intent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
        )
        response.addDataset(
            Dataset.Builder(presentation)
                .setValue(target.id, AutofillValue.forText(""))
                .setAuthentication(sender.intentSender)
                .withInline(inline?.presentation(context, "Unlock FinVault", "Tap to autofill"))
                .build(),
        )
        return response.build()
    }
}

/**
 * Inline (keyboard-strip) presentation state for a single fill request.
 *
 * Built once per [FillRequest] in [FinManAutofillService.handleFillRequest]
 * and shared by every dataset in that response, so the request's max
 * suggestion count is honoured across logins + cards in dataset order.
 *
 * Guards, in order:
 * - API 30+ only ([Build.VERSION_CODES.R]): inline suggestions don't
 *   exist below that, and [FillRequest.inlineSuggestionsRequest] must
 *   never even be touched on API 29 (the framework method doesn't
 *   exist there). API 29 behaves exactly as before.
 * - Null inline request, empty spec list, or non-positive max count:
 *   no inline at all, RemoteViews-only, exactly as before.
 * - Per-dataset: the spec's style must claim v1 support
 *   ([UiVersions.INLINE_UI_VERSION_1]); the spec used is
 *   `specs[min(used, specs.size - 1)]`, per the framework contract
 *   that the last spec covers the remainder when the max count
 *   exceeds the spec list. The count only advances for presentations
 *   actually built — a skipped/failed dataset doesn't consume a slot.
 * - Any failure building one presentation returns null for that
 *   dataset only; the dataset keeps its RemoteViews presentation and
 *   the rest of the response is unaffected. [withInline] guards the
 *   attach itself the same way.
 *
 * Presentations are NOT pinned: a pinned dataset is not replaced by
 * the dataset an authentication intent returns, which would strand
 * the locked / no-match chips after unlock. The IME's own style from
 * the supplied spec is used as-is — no sizes are invented.
 */
private class InlineState private constructor(
    private val specs: List<InlinePresentationSpec>,
    private val maxCount: Int,
) {
    private var used = 0

    companion object {
        fun from(request: FillRequest): InlineState? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
            val inlineRequest = runCatching { request.inlineSuggestionsRequest }.getOrNull()
                ?: return null
            val specs = inlineRequest.inlinePresentationSpecs
            if (specs.isEmpty()) return null
            val max = inlineRequest.maxSuggestionCount
            if (max <= 0) return null
            return InlineState(specs, max)
        }
    }

    fun presentation(
        context: android.content.Context,
        title: String,
        subtitle: String?,
    ): InlinePresentation? {
        if (used >= maxCount) return null
        val spec = specs[minOf(used, specs.size - 1)]
        val built = runCatching {
            // Only build for a spec whose IME claims v1 UI support.
            if (!UiVersions.getVersions(spec.style).contains(UiVersions.INLINE_UI_VERSION_1)) {
                return@runCatching null
            }
            // Content follows the official v1 example: title (+ subtitle),
            // app icon as the start icon, attribution intent for long-press.
            // The builder requires a title and forbids a subtitle without
            // one, so the title is always set and the subtitle only when
            // non-empty. The slice is converted with Content.getSlice().
            val slice = InlineSuggestionUi.newContentBuilder(attributionIntent(context))
                .setTitle(title)
                .apply { if (!subtitle.isNullOrEmpty()) setSubtitle(subtitle) }
                .apply { appIcon(context)?.let { setStartIcon(it) } }
                .setContentDescription(title)
                .build()
                .slice
            InlinePresentation(slice, spec, false)
        }.getOrNull() ?: return null
        used++
        return built
    }

    /**
     * Long-press (attribution) action for an inline chip: just opens
     * FinMan. Tapping the chip itself still fills / authenticates via
     * the dataset — this intent is never the tap action. Request code 10
     * is distinct from the auth (0), save (1) and no-match (2) codes so
     * the PendingIntents can't collapse into each other.
     */
    private fun attributionIntent(context: android.content.Context): android.app.PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return android.app.PendingIntent.getActivity(
            context, 10, intent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * App icon for the chip's start icon, or null (chip renders
     * title/subtitle only) if it can't be built. DST blend mode follows
     * the official v1 example so the IME doesn't re-tint the icon.
     */
    private fun appIcon(context: android.content.Context): Icon? = runCatching {
        Icon.createWithResource(context, R.mipmap.ic_launcher)
            .setTintBlendMode(BlendMode.DST)
    }.getOrNull()
}

/**
 * Attaches an inline presentation to a dataset builder when one was
 * built; a failure here must never drop the dataset, so it is swallowed
 * and the dataset stays RemoteViews-only.
 */
private fun Dataset.Builder.withInline(presentation: InlinePresentation?): Dataset.Builder {
    if (presentation != null) runCatching { setInlinePresentation(presentation) }
    return this
}

private data class DetectedField(
    val id: AutofillId,
    val hints: List<String>,
    val inputType: Int,
    val value: String? = null,
) {
    val isPassword: Boolean
        get() = View.AUTOFILL_HINT_PASSWORD in hints ||
            (inputType and InputType.TYPE_TEXT_VARIATION_PASSWORD) == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            (inputType and InputType.TYPE_NUMBER_VARIATION_PASSWORD) == InputType.TYPE_NUMBER_VARIATION_PASSWORD
    val isUsername: Boolean
        get() = View.AUTOFILL_HINT_USERNAME in hints ||
            View.AUTOFILL_HINT_EMAIL_ADDRESS in hints
    val isText: Boolean
        get() = (inputType and InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT
    val isCardNumber: Boolean get() = View.AUTOFILL_HINT_CREDIT_CARD_NUMBER in hints
    val isCardExpiry: Boolean
        get() = View.AUTOFILL_HINT_CREDIT_CARD_EXPIRATION_DATE in hints ||
            View.AUTOFILL_HINT_CREDIT_CARD_EXPIRATION_MONTH in hints ||
            View.AUTOFILL_HINT_CREDIT_CARD_EXPIRATION_YEAR in hints
    val isCardCvv: Boolean get() = View.AUTOFILL_HINT_CREDIT_CARD_SECURITY_CODE in hints
    val isCardName: Boolean get() = View.AUTOFILL_HINT_CREDIT_CARD_EXPIRATION_DATE !in hints &&
        View.AUTOFILL_HINT_NAME in hints
}

private fun collectFields(
    node: AssistStructure.ViewNode,
    out: MutableList<DetectedField>,
    webDomains: MutableSet<String>,
) {
    node.webDomain?.let { webDomains += it }
    val id = node.autofillId
    if (id != null && node.autofillType == View.AUTOFILL_TYPE_TEXT) {
        out += DetectedField(
            id,
            node.autofillHints?.toList().orEmpty(),
            node.inputType,
            node.autofillValue?.textValue?.toString(),
        )
    }
    for (i in 0 until node.childCount) collectFields(node.getChildAt(i), out, webDomains)
}

/** Host part of a URL, e.g. "https://www.facebook.com/x" -> "facebook.com". */
private fun domainOfUrl(url: String): String {
    var host = url.trim().lowercase()
        .removePrefix("https://").removePrefix("http://")
        .substringBefore('/').substringBefore('?').substringBefore('#')
    if (host.startsWith("www.")) host = host.removePrefix("www.")
    return host
}

private val DOMAIN_STOPWORDS = setOf("www", "com", "in", "co", "app", "mail", "login", "auth")

/**
 * True when the login belongs to [domain]: its stored URL's host matches
 * the domain (or a parent of it), or its title shares a token with the
 * domain ("Facebook" matches "facebook.com").
 */
private fun matchesDomain(e: PasswordEntry, domain: String): Boolean {
    val host = domainOfUrl(e.url)
    if (host.isNotEmpty()) {
        if (host == domain || host.endsWith(".$domain") || domain.endsWith(".$host")) return true
    }
    val domainTokens = domain.split('.', '-', '_').filter { it.length >= 3 && it !in DOMAIN_STOPWORDS }
    if (domainTokens.isEmpty()) return false
    val titleTokens = e.title.lowercase().split(' ', '/', '.', '-', '_').filter { it.length >= 3 }
    return titleTokens.any { it in domainTokens } || domainTokens.any { it in e.title.lowercase() }
}

/** Domain-match quality, for ranking: exact host match first. */
private fun domainMatchScore(e: PasswordEntry, domain: String): Int {
    val host = domainOfUrl(e.url)
    return if (host.isNotEmpty() && (host == domain || host.endsWith(".$domain"))) 2 else 1
}

/**
 * Ranked login matches. With a web domain (browser) only domain matches
 * count; otherwise the package name is matched. Never returns the whole
 * vault: an empty list means "no match".
 */
private fun rankLogins(
    entries: List<PasswordEntry>,
    pkg: String,
    webDomain: String?,
): List<PasswordEntry> {
    if (webDomain != null) {
        return entries.filter { matchesDomain(it, webDomain) }
            .sortedWith(
                compareByDescending<PasswordEntry> { domainMatchScore(it, webDomain) }
                    .thenBy { it.title.lowercase() },
            )
    }
    return entries.filter { matchesApp(it, pkg) }.sortedBy { it.title.lowercase() }
}

/** "amazon" matches com.amazon.mShop...; "hdfc" matches netbanking entries labelled HDFC. */
private fun matchesApp(e: PasswordEntry, pkg: String): Boolean {
    val hay = "${e.title} ${e.url}".lowercase()
    val tokens = pkg.lowercase().split('.', '_', '-')
        .filter { it.length >= 4 }
        .filterNot { it in setOf("android", "google", "github") }
    if (tokens.any { it in hay }) return true
    val words = hay.split(' ', '/', '.', '-', '_').filter { it.length >= 4 }
    return words.any { it in pkg.lowercase() }
}

/** MM/YY for sites expecting a single expiry field. */
private fun expiryForAutofill(month: Int, year: Int): String {
    val yy = if (year > 2000) year - 2000 else year
    return "%02d/%02d".format(month, yy)
}
