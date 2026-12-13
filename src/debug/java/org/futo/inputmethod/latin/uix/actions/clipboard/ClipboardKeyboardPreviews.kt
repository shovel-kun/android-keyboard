package org.futo.inputmethod.latin.uix.actions.clipboard

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import org.futo.inputmethod.latin.uix.ActionWindowBar

@Preview(widthDp = 360, heightDp = 290)
@Composable
private fun ClipboardKeyboardClips() = KeyboardPreview()

@Preview(widthDp = 360, heightDp = 290)
@Composable
private fun ClipboardKeyboardSelectionPreview() = KeyboardPreview(selecting = true)

@Preview(widthDp = 320, heightDp = 290, fontScale = 1.5f)
@Composable
private fun ClipboardKeyboardLargeText() = KeyboardPreview(selecting = true)

@Preview(widthDp = 360, heightDp = 240)
@Composable
private fun ClipboardKeyboardEmptyPreview() = KeyboardPreview(empty = true)

@Composable
private fun KeyboardPreview(selecting: Boolean = false, empty: Boolean = false) {
    val context = LocalContext.current
    val mode = ClipboardEmbedDisplayMode.ShowEmbed
    MaterialTheme(colorScheme = if(selecting) darkColorScheme() else lightColorScheme()) {
        Surface {
            Column(Modifier.fillMaxSize()) {
                ActionWindowBar(
                    windowTitleBar = {
                        if(selecting) {
                            ClipboardKeyboardSelectionBar(
                                Modifier.weight(1f), count = 2, canPaste = true, pin = true,
                                onCancel = null, canPasteSpoiler = true, onPaste = {}, onPin = {}, onDelete = {}
                            )
                        } else {
                            ClipboardKeyboardHeader(hasPins = !empty, pinnedOnly = false, missing = 0,
                                onFetch = {}, onToggle = {}, onSearch = {})
                        }
                    },
                    windowToolbarControls = { if(!selecting) ClipboardKeyboardPreviewToggle(mode) {} },
                    canExpand = true, onBack = {}, onExpand = {}
                )
                if(empty) {
                    ClipboardKeyboardEmpty(searching = false, pinnedOnly = false) {}
                } else {
                    val clips = remember {
                        val samples = BrowserSamples(context.clipboardDir).clips
                        val link = samples[1]
                        val post = link.copy(previewMetadata = link.previewMetadata?.copy(
                            bodyText = "Low tide at the pier this morning."
                        ))
                        listOf(post, samples[0], samples[4], samples[2], samples[3], samples[5])
                    }
                    ClipboardKeyboardGrid(clips, rememberLazyStaggeredGridState(), singleColumn = false) { entry ->
                        ClipboardEntryView(
                            entry, mode, entry.previewMetadata?.imageCount, previewLoading = false,
                            selection = if(selecting) entry == clips[0] || entry == clips[1] else null,
                            onPaste = {}, onSelect = {}
                        )
                    }
                }
            }
        }
    }
}
