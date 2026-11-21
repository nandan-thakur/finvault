package app.finman.ui.fresh

import android.content.Context

/**
 * Vault UI state (favourites, recent searches, dismissed nudges). Moved
 * verbatim out of the old ui/home/VaultTab.kt during the fresh-UI rebuild;
 * the SharedPreferences file name is unchanged so existing state carries.
 */
object VaultUiPrefs {
    private const val PREFS = "finman_vault_ui"
    private const val KEY_FAVOURITES = "favourites"
    private const val KEY_RECENT_SEARCHES = "recent_searches"
    private const val KEY_SECURITY_BANNER_DISMISSED = "security_banner_dismissed"
    private const val KEY_DOC_VIEW = "doc_view"
    private const val MAX_RECENT_SEARCHES = 8
    private const val SEARCH_SEPARATOR = "\u001f"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun favouriteKey(kind: String, id: Long) = "$kind:$id"

    fun favouriteIds(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_FAVOURITES, emptySet())?.toSet() ?: emptySet()

    /** Toggles the favourite and returns the new state. */
    fun toggleFavourite(context: Context, kind: String, id: Long): Boolean {
        val key = favouriteKey(kind, id)
        val next = favouriteIds(context).toMutableSet()
        val nowFav = if (key in next) {
            next.remove(key); false
        } else {
            next.add(key); true
        }
        prefs(context).edit().putStringSet(KEY_FAVOURITES, next).apply()
        return nowFav
    }

    fun recentSearches(context: Context): List<String> =
        prefs(context).getString(KEY_RECENT_SEARCHES, "")
            ?.split(SEARCH_SEPARATOR)?.filter { it.isNotEmpty() } ?: emptyList()

    fun addRecentSearch(context: Context, query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        val next = (listOf(q) + recentSearches(context).filter { !it.equals(q, ignoreCase = true) })
            .take(MAX_RECENT_SEARCHES)
        prefs(context).edit().putString(KEY_RECENT_SEARCHES, next.joinToString(SEARCH_SEPARATOR))
            .apply()
    }

    /** Documents home grouping: app.finman.data.DocumentView name; default BY_CATEGORY. */
    fun docView(context: Context): String =
        prefs(context).getString(KEY_DOC_VIEW, null) ?: "BY_CATEGORY"

    fun setDocView(context: Context, view: String) {
        prefs(context).edit().putString(KEY_DOC_VIEW, view).apply()
    }

    fun isSecurityBannerDismissed(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SECURITY_BANNER_DISMISSED, false)

    fun dismissSecurityBanner(context: Context) {
        prefs(context).edit().putBoolean(KEY_SECURITY_BANNER_DISMISSED, true).apply()
    }
}

/**
 * Home layout customisation: which sections show, in which order. The
 * greeting + search header is always on and always first, so it is not
 * stored. Default order: security nudge, quick add, pinned, vault health.
 */
object HomePrefs {
    private const val PREFS = "finman_home"
    private const val KEY_ORDER = "section_order"
    private const val KEY_HIDDEN = "section_hidden"

    const val SECTION_NUDGE = "nudge"
    const val SECTION_QUICK_ADD = "quickadd"
    const val SECTION_PINNED = "pinned"
    const val SECTION_HEALTH = "health"

    val DEFAULT_ORDER = listOf(SECTION_NUDGE, SECTION_QUICK_ADD, SECTION_PINNED, SECTION_HEALTH)

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun sectionOrder(context: Context): List<String> {
        val stored = prefs(context).getString(KEY_ORDER, null)
            ?.split(",")?.filter { it in DEFAULT_ORDER } ?: return DEFAULT_ORDER
        // Append any section missing from the stored order (future sections).
        return stored + DEFAULT_ORDER.filter { it !in stored }
    }

    fun hiddenSections(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_HIDDEN, emptySet())?.toSet() ?: emptySet()

    fun setSectionVisible(context: Context, section: String, visible: Boolean) {
        val next = hiddenSections(context).toMutableSet()
        if (visible) next.remove(section) else next.add(section)
        prefs(context).edit().putStringSet(KEY_HIDDEN, next).apply()
    }

    fun setOrder(context: Context, order: List<String>) {
        val clean = order.filter { it in DEFAULT_ORDER }
        prefs(context).edit().putString(KEY_ORDER, clean.joinToString(",")).apply()
    }

    fun moveSection(context: Context, section: String, up: Boolean) {
        val order = sectionOrder(context).toMutableList()
        val idx = order.indexOf(section)
        if (idx < 0) return
        val swapWith = if (up) idx - 1 else idx + 1
        if (swapWith !in order.indices) return
        val tmp = order[swapWith]
        order[swapWith] = order[idx]
        order[idx] = tmp
        prefs(context).edit().putString(KEY_ORDER, order.joinToString(",")).apply()
    }

    fun reset(context: Context) {
        prefs(context).edit().remove(KEY_ORDER).remove(KEY_HIDDEN).apply()
    }
}

/**
 * Local profile: just a display name for the greeting and avatar. Stored
 * in plain SharedPreferences on this phone only; nothing leaves the device.
 */
object ProfilePrefs {
    private const val PREFS = "finman_profile"
    private const val KEY_NAME = "display_name"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun name(context: Context): String =
        prefs(context).getString(KEY_NAME, "") ?: ""

    fun setName(context: Context, name: String) {
        prefs(context).edit().putString(KEY_NAME, name.trim()).apply()
    }

    fun firstName(context: Context): String =
        name(context).split(" ").firstOrNull { it.isNotBlank() } ?: ""

    fun initial(context: Context): String =
        firstName(context).take(1).uppercase()
}

/**
 * First-run checklist state: whether the password-manager import was done,
 * and whether the user dismissed the checklist. Moved from the old
 * ui/home/HomeTab.kt; the prefs file name is unchanged.
 */
object FirstRunPrefs {
    private const val PREFS = "finman_first_run"
    private const val KEY_PM_IMPORT_DONE = "pm_import_done"
    private const val KEY_CHECKLIST_DISMISSED = "checklist_dismissed"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isPmImportDone(context: Context): Boolean =
        prefs(context).getBoolean(KEY_PM_IMPORT_DONE, false)

    fun markPmImportDone(context: Context) {
        prefs(context).edit().putBoolean(KEY_PM_IMPORT_DONE, true).apply()
    }

    fun isChecklistDismissed(context: Context): Boolean =
        prefs(context).getBoolean(KEY_CHECKLIST_DISMISSED, false)

    fun dismissChecklist(context: Context) {
        prefs(context).edit().putBoolean(KEY_CHECKLIST_DISMISSED, true).apply()
    }
}
