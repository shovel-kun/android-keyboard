# Clipboard screenshot review

Run from the repository root with Python 3.9+ and the usual Android build environment.

```sh
tools/clipboard-previews/render.py
```

Open [the local gallery](../../build/compose-previews/clipboard.html) after the build. Each browser screen shows the saved baseline on the left and the current render on the right. Select an image for full resolution. The gallery also includes the other clipboard previews, including cleanup, OCR and tag suggestions.

The script applies [Compose AI Tools](https://github.com/yschimke/compose-ai-tools) only for this invocation via a Gradle init script. It renders unstableDebug with Robolectric. No IDE plugin, emulator or global CLI is required. The first build can download dependencies, Android test images and the project's usual model assets. Version 2.101.0 was tested with this project's AGP 8.10.1, below the tool's documented minimum. Recheck rendering when upgrading either.

To iterate on one function, use its name directly. This updates the PNG in `build/compose-previews/renders/`. Run the script again for the full gallery.

```sh
./gradlew -I tools/clipboard-previews/init.gradle composePreviewRender --preview '*ClipboardBrowserHistory'
```

Use `--preview '*ClipboardKeyboard*'` to review the keyboard’s Clips panel at its actual height. Check that a post shows its media, excerpt and copied URL, that selection fits at 320 dp with large text, and that the empty state has no pasteable tiles.

On a device, tap a post to paste its link. Tap the top-right `||` button to paste the link wrapped as a spoiler. Try both gestures on a pinned note, where the pin should appear at the top left. Standalone images should have no spoiler button. Long-press the note and add an image to the selection. Paste and spoiler should dim without moving the pin and delete buttons.

## Fresh clipboard session

Start with a synthetic pinned note and a saved post. Long-press the toolbar clipboard icon while an archive search is open. Check that the icon changes, the search closes and the keyboard and full-screen browser both show an empty Clips view. The previous Quick Clip should disappear and the keyboard’s paste shortcut should ignore the previous system clip.

Copy a new note, then copy the pinned text again. Both should appear without a pin. Delete the second copy and restart the keyboard. Only the new note should remain visible. Long-press the same icon again and check that the original pin, the new note and the archive are all present. A second fresh session should start empty.

## Baselines

Only run the following command when intentionally replacing the reference images after review. Ordinary renders leave them untouched.

```sh
tools/clipboard-previews/render.py --record
```

Review changes under `tools/clipboard-previews/baselines/` with the corresponding code. Each full screen needs its own uniquely named `ClipboardBrowser…` function in [ClipboardBrowserPreviews.kt](../../src/debug/java/org/futo/inputmethod/latin/uix/actions/clipboard/ClipboardBrowserPreviews.kt). Keep fixtures synthetic. The sample images come from the same debug drawing helper as cleanup. The previews use production composables with fixed Material colors, local data and inert action callbacks. They do not exercise live clipboard access, keyboard input, downloads or navigation.

The standard viewport is 390 × 780 dp. Large text uses 360 × 780 dp at 1.5×. Clips switches to a single column at larger font sizes. Clips, Archive and Cleanup each have their own selection previews. Downloads covers empty, populated, large-text and dark batch states. The gallery also includes archive deletion, metadata, download failure details, OCR and the Clips viewer. The archive tab has separate previews for zero archives and a search with no results.

The archive renders cover the captioned gallery, compact grid and full-screen viewer. The viewer samples include a multi-image post, a portrait, large text and a failed download. New screens appear without a baseline until reviewed. The original reference set uses five posts. The current debug data adds nine posts with different aspect ratios so you can evaluate the compact grid.

Compare ClipboardBrowserHistory and ClipboardBrowserHistoryCollapsed to check the filter row. ClipboardBrowserArchiveNarrow and ClipboardBrowserArchiveWide show which actions fit at 360 and 480 dp. Check both search previews for query, clear button and result count.

On a device, scroll down through Clips until the filter row hides. Scroll up to bring it back. Open search, enter a query and tap × to clear it. Back should restore the tabs. Check that the Archive grid keeps its position during a Clips search. When a download needs attention, check for its count on the toolbar or under More → Downloads.

For a manual check on a device, open a filtered archive, tap the second tile in a collage, swipe to the next post and go back. Check that the correct media opens, the viewer follows the filtered order, and the grid keeps its position. Tap the image to hide controls, double-tap to zoom, and pinch and pan. Check copy, sharing, video playback and OCR with synthetic files.

To check selection, use synthetic posts on an isolated test device. Long-press a post, tap another and cancel deletion. Check Select all, Back, then the compact grid toggle. Delete two of three test posts and verify the remaining post still opens. Back out of the viewer and select it again. The action should read “Copy link” for one post and “Copy links” for several. With a filter active, verify that Select all and Copy links include only the visible results, in gallery order. The matching-clips checkbox should start unchecked.
