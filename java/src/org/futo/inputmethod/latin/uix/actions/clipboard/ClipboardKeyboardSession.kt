package org.futo.inputmethod.latin.uix.actions.clipboard

import android.view.View
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.futo.inputmethod.latin.R
import org.futo.inputmethod.latin.common.Constants
import org.futo.inputmethod.latin.uix.ActionTextEditController
import org.futo.inputmethod.latin.uix.DialogRequestItem
import org.futo.inputmethod.latin.uix.KeyboardManagerForAction
import org.futo.inputmethod.latin.uix.getSetting

// Enough to see the previous link before the cursor, including long query strings.
private const val MaxLinkPasteContext = 2048

// Kept for the lifetime of one keyboard panel, including when it docks above the keys.
internal class ClipboardKeyboardSession(
    val keyboard: KeyboardManagerForAction,
    val history: ClipboardHistoryManager
) {
    private val context = keyboard.getContext()
    val selection = ClipboardKeyboardSelection()
    val searchText = mutableStateOf("")
    val searchEditor = ActionTextEditController()
    var searching by mutableStateOf(false)
    var pinnedOnly by mutableStateOf(false)
    var query by mutableStateOf(parseClipboardSearch(""))

    // Link formatting keeps track of consecutive pastes from the same post.
    private val formatter by lazy {
        ClipboardLinkPasteFormatter(
            context.getSetting(ClipboardPixivLinkPasteDomain),
            context.getSetting(ClipboardXLinkPasteDomain),
            context.getSetting(ClipboardMastodonLinkPasteDomain),
            context.getSetting(ClipboardCleanLinks)
        )
    }

    val clips by derivedStateOf {
        keyboardClips(history.visibleHistory, context.getSetting(ClipboardShowPinnedOnTop), pinnedOnly)
    }
    val visible by derivedStateOf {
        val index = history.searchIndex
        clips.filter { index.matches(it, query) }
    }
    val selected by derivedStateOf { selection.entries(visible) }

    fun closeSearch() {
        searching = false
        searchText.value = ""
        query = parseClipboardSearch("")
        keyboard.forceActionWindowAboveKeyboard(false)
    }

    fun paste(items: List<ClipboardEntry>, spoiler: Boolean, view: View) {
        val single = items.singleOrNull()
        if(single != null && single.text == null) {
            val file = single.getFile(context) ?: return
            val mime = single.mimeTypes.firstOrNull() ?: return
            if(!keyboard.typeUri(createClipboardContentUri(file, mime), single.mimeTypes, true)) return
        } else {
            val text = clipboardSelectionText(items) { raw ->
                val count = history.pasteImageCount(raw)
                if(spoiler) formatter.wrappedTextForPaste(raw, count) else formatter.textForPaste(raw, count)
            } ?: return
            keyboard.typeText(separatedLinkPaste(keyboard.getTextBeforeCursor(MaxLinkPasteContext), text))
        }
        items.forEach(history::onPaste)
        selection.clear()
        keyboard.performHapticAndAudioFeedback(Constants.CODE_OUTPUT_TEXT, view)
    }

    fun deleteSelection() {
        val items = selected
        if(items.isEmpty()) return
        val single = items.singleOrNull()
        fun delete() {
            history.removeAll(items)
            selection.clear()
        }
        if(single != null && !single.pinned && context.getSetting(ClipboardSkipDeleteConfirmation)) {
            delete()
            return
        }
        keyboard.requestDialog(
            when {
                single == null -> context.getString(R.string.clipboard_keyboard_delete_confirmation, items.size)
                single.text == null -> context.getString(R.string.action_clipboard_manager_remove_item_confirm_dialog_image)
                else -> context.getString(R.string.action_clipboard_manager_remove_item_confirm_dialog,
                    sanitizeClipboardText(single.text, 24))
            },
            listOf(
                DialogRequestItem(context.getString(R.string.clipboard_history_cancel_selection)) {},
                DialogRequestItem(context.getString(R.string.clipboard_history_action_delete), ::delete)
            )
        ) {}
    }
}

internal fun keyboardClips(
    entries: List<ClipboardEntry>,
    pinnedFirst: Boolean,
    pinnedOnly: Boolean
): List<ClipboardEntry> = sortedClipboardEntries(
    entries.filter { it != DefaultClipboardEntry && (!pinnedOnly || it.pinned) },
    showPinnedOnTop = pinnedFirst && !pinnedOnly
)
