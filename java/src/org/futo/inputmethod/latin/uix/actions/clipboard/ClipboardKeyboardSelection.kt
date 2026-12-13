package org.futo.inputmethod.latin.uix.actions.clipboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import org.futo.inputmethod.latin.R
import org.futo.inputmethod.latin.common.Constants
import org.futo.inputmethod.latin.uix.ActionBarHeight

internal class ClipboardKeyboardSelection {
    private var keys by mutableStateOf(emptySet<String>())
    val active: Boolean get() = keys.isNotEmpty()

    fun contains(entry: ClipboardEntry): Boolean = entry.lazyListKey() in keys

    fun toggle(entry: ClipboardEntry) {
        val key = entry.lazyListKey()
        keys = if(key in keys) keys - key else keys + key
    }

    fun entries(visible: List<ClipboardEntry>): List<ClipboardEntry> =
        if(active) visible.filter(::contains) else emptyList()

    fun retainVisible(visible: List<ClipboardEntry>) {
        if(!active) return
        keys = keys.intersect(visible.map { it.lazyListKey() }.toSet())
    }

    fun clear() {
        keys = emptySet()
    }
}

internal fun clipboardSelectionText(
    entries: List<ClipboardEntry>,
    transform: (String) -> String = { it }
): String? {
    if(entries.isEmpty() || entries.any { it.text == null }) return null
    return entries.joinToString("\n") { transform(requireNotNull(it.text)) }
}

@Composable
internal fun ClipboardKeyboardSelectionActions(
    session: ClipboardKeyboardSession,
    modifier: Modifier,
    showCancel: Boolean = false
) {
    val view = LocalView.current
    val items = session.selected
    val pin = items.any { !it.pinned }
    val textOnly = items.isNotEmpty() && items.all { it.text != null }
    ClipboardKeyboardSelectionBar(
        modifier = modifier,
        count = items.size,
        canPaste = textOnly || items.size == 1,
        pin = pin,
        onCancel = if(showCancel) session.selection::clear else null,
        canPasteSpoiler = textOnly,
        onPaste = { spoiler -> session.paste(items, spoiler, view) },
        onPin = {
            session.history.setPinned(items, pin)
            session.selection.clear()
            session.keyboard.performHapticAndAudioFeedback(Constants.CODE_TAB, view)
        },
        onDelete = session::deleteSelection
    )
}

@Composable
internal fun ClipboardKeyboardSelectionBar(
    modifier: Modifier,
    count: Int,
    canPaste: Boolean,
    pin: Boolean,
    onCancel: (() -> Unit)?,
    canPasteSpoiler: Boolean,
    onPaste: (spoiler: Boolean) -> Unit,
    onPin: () -> Unit,
    onDelete: () -> Unit
) {
    val largeText = LocalDensity.current.fontScale > 1.2f
    Row(modifier.height(ActionBarHeight), verticalAlignment = Alignment.CenterVertically) {
        if(onCancel != null) {
            IconButton(onClick = onCancel) {
                Icon(painterResource(R.drawable.close), stringResource(R.string.clipboard_history_cancel_selection))
            }
        }
        BoxWithConstraints(Modifier.weight(1f)) {
            val label = stringResource(R.string.clipboard_history_selected_count, count)
            if(maxWidth < 88.dp || largeText) {
                Text(
                    count.toString(),
                    Modifier.clearAndSetSemantics { contentDescription = label }
                        .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
                        .padding(horizontal = 9.dp, vertical = 2.dp),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    style = MaterialTheme.typography.labelLarge, maxLines = 1
                )
            } else {
                Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            }
        }
        IconButton(onClick = onPin, enabled = count > 0, modifier = Modifier.width(40.dp)) {
            Icon(
                painterResource(if(pin) R.drawable.push_pin else R.drawable.clipboard_unpin),
                stringResource(if(pin) R.string.clipboard_history_pin_selected else R.string.clipboard_history_unpin_selected),
                Modifier.size(21.dp)
            )
        }
        IconButton(onClick = onDelete, enabled = count > 0, modifier = Modifier.width(40.dp)) {
            Icon(painterResource(R.drawable.trash), stringResource(R.string.clipboard_history_delete_selected),
                Modifier.size(20.dp), tint = MaterialTheme.colorScheme.error)
        }
        IconButton(onClick = { onPaste(true) }, enabled = canPasteSpoiler, modifier = Modifier.width(40.dp)) {
            Icon(painterResource(R.drawable.wrap_selection), stringResource(R.string.clipboard_keyboard_spoiler),
                Modifier.size(20.dp))
        }
        val textOnlyHint = stringResource(R.string.clipboard_keyboard_text_only)
        Button(
            onClick = { onPaste(false) },
            enabled = canPaste,
            modifier = Modifier.padding(end = 4.dp).height(32.dp)
                .semantics { if(!canPaste) stateDescription = textOnlyHint },
            contentPadding = PaddingValues(horizontal = 12.dp)
        ) {
            val paste = stringResource(R.string.clipboard_keyboard_paste)
            if(largeText) Icon(painterResource(R.drawable.clipboard), paste, Modifier.size(20.dp))
            else Text(paste, maxLines = 1)
        }
    }
}
