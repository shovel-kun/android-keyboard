package org.futo.inputmethod.latin.uix.actions.clipboard

import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.serialization.Serializable
import org.futo.inputmethod.latin.uix.SettingsKey

// Zero shows the entire history. While the setting is loading, expose nothing.
internal val ClipboardFreshSince = SettingsKey(longPreferencesKey("clipboard_fresh_since"), 0L)

internal fun canShowPrimaryClip(freshSince: Long?, copiedAt: Long): Boolean =
    freshSince != null && (freshSince == 0L || copiedAt > freshSince)

// Entries deduplicate by text or file. A second copy can be removed from the fresh
// view without deleting the original clip, its pin or its archive.
@Serializable
data class ClipboardSessionCopy(
    val since: Long,
    val previousPin: Boolean? = null,
    val pinned: Boolean = false
)

internal fun ClipboardEntry?.copiedInSession(since: Long): ClipboardSessionCopy? {
    if(since == 0L) return null
    return this?.sessionCopy?.takeIf { it.since == since }
        ?: ClipboardSessionCopy(since, previousPin = this?.pinned)
}

internal fun ClipboardEntry.sessionAt(since: Long?): ClipboardSessionCopy? =
    sessionCopy?.takeIf { it.since == since && since != 0L }

internal fun visibleClipboardEntries(entries: List<ClipboardEntry>, freshSince: Long?): List<ClipboardEntry> =
    when(freshSince) {
        null -> emptyList()
        0L -> entries
        else -> entries.mapNotNull { entry ->
            val session = entry.sessionAt(freshSince) ?: return@mapNotNull null
            if(session.previousPin == true) entry.copy(pinned = session.pinned) else entry
        }
    }

internal fun ClipboardEntry.withSessionPin(since: Long?, pin: Boolean, now: Long): ClipboardEntry {
    val session = sessionAt(since)
    if(session?.previousPin == true) return copy(sessionCopy = session.copy(pinned = pin), timestamp = now)
    return if(pinned == pin) this else copy(pinned = pin, timestamp = now)
}

internal fun ClipboardEntry.afterRemoval(since: Long?): ClipboardEntry? {
    val previousPin = sessionAt(since)?.previousPin ?: return null
    return copy(pinned = previousPin, sessionCopy = null)
}
