package org.futo.inputmethod.latin.uix.actions.clipboard

import android.content.Context
import android.graphics.BitmapFactory
import androidx.collection.LruCache
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.futo.inputmethod.latin.R

private const val ClipboardCardMaxBitmapEdge = 768

// During a fling, newly visible cards have more screen time left than those about
// to scroll away. Decode those first and let Compose cancel the outgoing cards.
private val cardDecoder = ThreadPoolExecutor(
    3, 3, 30, TimeUnit.SECONDS,
    object : LinkedBlockingDeque<Runnable>() {
        override fun offer(task: Runnable) = offerFirst(task)
    }
) { task -> Thread(task, "Clipboard card decoder") }.apply {
    allowCoreThreadTimeOut(true)
}.asCoroutineDispatcher()

// A card can enter the viewport while its read-ahead is still decoding.
private val cardDecodeLocks = object : LruCache<File, Mutex>(64) {
    override fun create(key: File) = Mutex()
}

private suspend fun decodeCard(file: File): ImageBitmap? = withContext(cardDecoder) {
    checkNotNull(cardDecodeLocks[file]).withLock { decodeClipboardBitmap(file) }
}

internal suspend fun prefetchClipboardBitmap(file: File) {
    // Speculative reads must never generate video frames or trigger provider recovery.
    if(file.isClipboardImageFile() && !file.isClipboardGifFile() && cachedClipboardBitmap(file, true) == null) {
        decodeCard(file)
    }
}

private object ClipboardThumbCache {
    private const val MaxCacheBytes = 16 * 1024 * 1024

    private fun bitmapCache(): LruCache<String, ImageBitmap> =
        object : LruCache<String, ImageBitmap>(MaxCacheBytes) {
            override fun sizeOf(key: String, value: ImageBitmap): Int =
                (value.width.toLong() * value.height * 4L)
                    .coerceAtMost(Int.MAX_VALUE.toLong())
                    .toInt()
        }

    val cache: LruCache<String, ImageBitmap> = bitmapCache()
    val latestByRequest: LruCache<String, ImageBitmap> = bitmapCache()
}

private data class ClipboardBitmapSource(
    val file: File,
    val cacheKey: String
)

internal sealed class ClipboardBitmapLoadState {
    data object Loading : ClipboardBitmapLoadState()
    data object Unavailable : ClipboardBitmapLoadState()
    data class Loaded(val bitmap: ImageBitmap) : ClipboardBitmapLoadState()
}

private fun clipboardBitmapSource(
    imageFile: File,
    preferThumbnail: Boolean
): ClipboardBitmapSource? {
    val thumbnail = ClipboardUtil.thumbnailFor(imageFile)
    val file = when {
        preferThumbnail && thumbnail.exists() -> thumbnail
        imageFile.exists() -> imageFile
        thumbnail.exists() -> thumbnail
        else -> return null
    }
    return ClipboardBitmapSource(
        file = file,
        cacheKey = listOf(
            file.absolutePath,
            "thumbnail=$preferThumbnail",
            "modified=${file.lastModified()}",
            "length=${file.length()}"
        ).joinToString("|")
    )
}

private fun clipboardBitmapRequestKey(
    imageFile: File,
    preferThumbnail: Boolean
): String =
    "${imageFile.absolutePath}|thumbnail=$preferThumbnail"

internal fun clipboardBitmapCacheKey(
    imageFile: File,
    preferThumbnail: Boolean = true
): String? =
    clipboardBitmapSource(imageFile, preferThumbnail)?.cacheKey

internal fun decodeClipboardBitmap(
    imageFile: File,
    preferThumbnail: Boolean = true
): ImageBitmap? {
    val source = clipboardBitmapSource(imageFile, preferThumbnail) ?: return null
    val requestKey = clipboardBitmapRequestKey(imageFile, preferThumbnail)
    return ClipboardThumbCache.cache[source.cacheKey]?.also {
        ClipboardThumbCache.latestByRequest.put(requestKey, it)
    } ?: decodeClipboardBitmapSource(source, imageFile, preferThumbnail)?.also {
        ClipboardThumbCache.cache.put(source.cacheKey, it)
        ClipboardThumbCache.latestByRequest.put(requestKey, it)
    }
}

private fun decodeClipboardBitmapSource(
    source: ClipboardBitmapSource,
    originalFile: File,
    preferThumbnail: Boolean
): ImageBitmap? {
    val options = BitmapFactory.Options()
    if(preferThumbnail) {
        options.inJustDecodeBounds = true
        BitmapFactory.decodeFile(source.file.absolutePath, options)
        options.inSampleSize = clipboardCardBitmapSampleSize(options.outWidth, options.outHeight)
        options.inJustDecodeBounds = false
    }
    BitmapFactory.decodeFile(source.file.absolutePath, options)?.let {
        if(preferThumbnail) it.prepareToDraw()
        return it.asImageBitmap()
    }

    val thumbnail = generatedClipboardThumbnailFallback(originalFile, source.file) ?: return null
    return BitmapFactory.decodeFile(thumbnail.absolutePath)?.asImageBitmap()
}

// Cards never need a full-resolution original, even when its thumbnail is missing.
internal fun clipboardCardBitmapSampleSize(width: Int, height: Int): Int {
    var sample = 1
    val longestEdge = maxOf(width, height).toLong()
    while((longestEdge + sample - 1) / sample > ClipboardCardMaxBitmapEdge) sample *= 2
    return sample
}

private fun generatedClipboardThumbnailFallback(originalFile: File, failedSource: File): File? =
    if(originalFile.isClipboardGifFile() || originalFile.isClipboardVideoFile()) {
        // Otherwise generateThumbnail would reuse the thumbnail that just failed to decode.
        if(failedSource != originalFile) failedSource.delete()
        ClipboardUtil.generateThumbnail(originalFile)
    } else {
        null
    }

internal suspend fun loadClipboardBitmap(
    context: Context,
    imageFile: File,
    preferThumbnail: Boolean = true,
    recoverThumbnail: suspend (File) -> Unit = {
        withContext(Dispatchers.Main) { ClipboardHistoryManager.getInstance(context) }
            .recoverMediaThumbnail(it)
    }
): ImageBitmap? {
    val bitmap = if(preferThumbnail) decodeCard(imageFile) else decodeClipboardBitmap(imageFile, false)
    if(bitmap != null) return bitmap
    val video = imageFile.isClipboardVideoFile()
    if(!video && !imageFile.isClipboardGifFile()) return null

    // The grid and keyboard may request the same missing poster concurrently.
    return checkNotNull(cardDecodeLocks[imageFile]).withLock {
        val thumbnail = ClipboardUtil.thumbnailFor(imageFile)
        if(!thumbnail.isFile && video && imageFile.isFile) {
            ClipboardUtil.recoverVideoThumbnail(context, imageFile)
        }
        if(!thumbnail.isFile) recoverThumbnail(imageFile)
        if(thumbnail.isFile) decodeClipboardBitmap(imageFile, preferThumbnail) else null
    }
}

private fun cachedClipboardBitmap(
    imageFile: File,
    preferThumbnail: Boolean
): ImageBitmap? =
    ClipboardThumbCache.latestByRequest[clipboardBitmapRequestKey(imageFile, preferThumbnail)]

@Composable
internal fun rememberClipboardBitmap(
    imageFile: File?,
    bitmapOverride: ImageBitmap?,
    preferThumbnail: Boolean = true
): ImageBitmap? {
    if(bitmapOverride != null || imageFile == null) return bitmapOverride
    val context = LocalContext.current
    val requestKey = clipboardBitmapRequestKey(imageFile, preferThumbnail)

    return produceState<ImageBitmap?>(
        initialValue = cachedClipboardBitmap(imageFile, preferThumbnail),
        requestKey
    ) {
        value = withContext(Dispatchers.IO) {
            loadClipboardBitmap(context, imageFile, preferThumbnail)
        }
    }.value
}

@Composable
internal fun rememberClipboardBitmapLoadState(
    imageFile: File?,
    bitmapOverride: ImageBitmap?,
    preferThumbnail: Boolean = true
): ClipboardBitmapLoadState {
    bitmapOverride?.let { return ClipboardBitmapLoadState.Loaded(it) }
    if(imageFile == null) return ClipboardBitmapLoadState.Unavailable
    val context = LocalContext.current

    val cachedBitmap = cachedClipboardBitmap(imageFile, preferThumbnail)
    val requestKey = clipboardBitmapRequestKey(imageFile, preferThumbnail)
    val initialState = when {
        cachedBitmap != null -> ClipboardBitmapLoadState.Loaded(cachedBitmap)
        else -> ClipboardBitmapLoadState.Loading
    }

    return produceState<ClipboardBitmapLoadState>(
        initialValue = initialState,
        requestKey
    ) {
        value = withContext(Dispatchers.IO) {
            loadClipboardBitmap(context, imageFile, preferThumbnail)
        }?.let(ClipboardBitmapLoadState::Loaded)
            ?: ClipboardBitmapLoadState.Unavailable
    }.value
}

internal fun ClipboardEntry.keyboardExcerpt(): String? {
    fun String?.distinctFromLink() = this?.takeIf { it.isNotBlank() && it != text }
    val title = previewMetadata?.title.distinctFromLink()
    return previewText.distinctFromLink()?.takeUnless { it == title }
        ?: previewMetadata?.bodyText.distinctFromLink()
        ?: title
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ClipboardEntryView(
    entry: ClipboardEntry,
    embedDisplayMode: ClipboardEmbedDisplayMode,
    totalMediaCount: Int?,
    previewLoading: Boolean,
    selection: Boolean?,
    onPaste: (spoiler: Boolean) -> Unit,
    onSelect: () -> Unit,
    onRetry: (() -> Unit)? = null,
    retryEnabled: Boolean = true,
    onRearchive: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val showEmbed = embedDisplayMode != ClipboardEmbedDisplayMode.ShowRawClipboard
    val files = remember(entry, showEmbed) {
        when {
            entry.text == null -> listOfNotNull(entry.getFile(context))
            showEmbed -> entry.getPreviewFiles(context).take(4)
            else -> emptyList()
        }
    }
    val colors = MaterialTheme.colorScheme
    val hasMedia = files.isNotEmpty()
    val excerpt = if(showEmbed) entry.keyboardExcerpt() else null
    val hasCaption = entry.text != null && (excerpt != null || hasMedia)
    val pinned = entry.pinned && selection == null
    val showSpoiler = selection == null && entry.text != null
    val highlighted = pinned || selection == true
    val background = if(highlighted) colors.primaryContainer else colors.surfaceContainer
    val foreground = if(highlighted) colors.onPrimaryContainer else colors.onSurface

    Column(
        Modifier.fillMaxWidth()
            .clip(ClipboardTileShape)
            .background(background)
            .then(if(selection == true) Modifier.border(2.dp, colors.primary, ClipboardTileShape) else Modifier)
            .then(if(selection != null) Modifier.semantics { selected = selection } else Modifier)
            .combinedClickable(
                onClickLabel = stringResource(if(selection == null) R.string.clipboard_keyboard_paste else R.string.clipboard_history_select),
                onClick = { if(selection == null) onPaste(false) else onSelect() },
                onLongClickLabel = stringResource(R.string.clipboard_history_select),
                onLongClick = onSelect
            )
    ) {
        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
            if(hasMedia) {
                ClipboardKeyboardMedia(
                    files, totalMediaCount ?: files.size, hasCaption,
                    blur = entry.text != null && embedDisplayMode == ClipboardEmbedDisplayMode.ShowEmbedBlurred,
                    version = entry.previewFetchLastAttemptAt
                )
            } else {
                val text = excerpt ?: entry.text
                Text(
                    text?.take(500) ?: stringResource(R.string.clipboard_history_image_preview_unavailable),
                    modifier = Modifier.padding(
                        start = 12.dp, top = 10.dp, bottom = 10.dp,
                        end = if(showSpoiler || selection != null) 42.dp else 12.dp
                    ),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        textIndent = if(pinned) TextIndent(firstLine = 18.sp) else TextIndent.None
                    ),
                    color = foreground,
                    maxLines = 5, overflow = TextOverflow.Ellipsis
                )
            }
            if(selection != null) {
                Box(Modifier.align(Alignment.TopEnd).padding(7.dp)) {
                    ClipboardSelectionIndicator(selection, overMedia = hasMedia)
                }
            }
            if(pinned) {
                Icon(
                    painterResource(R.drawable.push_pin), stringResource(R.string.clipboard_history_filter_pinned),
                    Modifier.align(Alignment.TopStart).padding(8.dp)
                        .then(if(hasMedia) Modifier.background(Color.Black.copy(alpha = 0.6f), CircleShape) else Modifier)
                        .padding(4.dp).size(16.dp),
                    tint = if(hasMedia) Color.White else colors.onPrimaryContainer
                )
            }
            if(showSpoiler) {
                IconButton(
                    onClick = { onPaste(true) },
                    modifier = Modifier.align(Alignment.TopEnd).size(40.dp)
                ) {
                    Icon(
                        painterResource(R.drawable.wrap_selection),
                        stringResource(R.string.clipboard_keyboard_spoiler),
                        Modifier.background(
                            if(hasMedia) Color.Black.copy(alpha = 0.6f) else foreground.copy(alpha = 0.08f),
                            CircleShape
                        ).padding(5.dp).size(18.dp),
                        tint = if(hasMedia) Color.White else foreground
                    )
                }
            }
            if(previewLoading) {
                LinearProgressIndicator(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp))
            }
        }

        if(hasCaption) {
            Column(Modifier.padding(start = 12.dp, end = 12.dp, top = if(hasMedia) 8.dp else 0.dp, bottom = 10.dp)) {
                if(hasMedia && excerpt != null) {
                    Text(excerpt.take(160), style = MaterialTheme.typography.bodyMedium, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, color = foreground)
                }
                Text(
                    entry.text.orEmpty().take(500),
                    style = MaterialTheme.typography.bodySmall,
                    fontSize = 11.sp, lineHeight = 14.sp,
                    modifier = Modifier.padding(top = if(hasMedia && excerpt != null) 3.dp else 0.dp),
                    color = foreground.copy(alpha = 0.8f),
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
        }
        if(selection == null && (onRetry != null || onRearchive != null)) {
            TextButton(
                onClick = onRearchive ?: requireNotNull(onRetry),
                enabled = onRearchive != null || retryEnabled,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(painterResource(if(onRearchive != null) R.drawable.undo else R.drawable.refresh_cw),
                    null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(if(onRearchive != null) R.string.action_clipboard_manager_rearchive
                    else R.string.action_clipboard_manager_retry_preview))
            }
        }
    }
}

@Composable
private fun ClipboardKeyboardMedia(files: List<File>, total: Int, hasCaption: Boolean, blur: Boolean, version: Long?) {
    val image = if(blur) Modifier.blur(24.dp) else Modifier
    val label = stringResource(R.string.clipboard_history_preview_title)

    @Composable
    fun BoxScope.Tile(index: Int) {
        val file = files[index]
        val state = key(file, version) { rememberClipboardBitmapLoadState(file, null) }
        when(state) {
            is ClipboardBitmapLoadState.Loaded -> {
                val single = files.size == 1 && total <= 1
                val bitmap = state.bitmap
                Image(
                    bitmap, label, contentScale = if(single) ContentScale.Fit else ContentScale.Crop,
                    modifier = if(single) Modifier.heightIn(max = if(hasCaption) 144.dp else 176.dp)
                        .aspectRatio(bitmap.width.toFloat() / bitmap.height).then(image)
                    else Modifier.fillMaxSize().then(image)
                )
                if(file.isClipboardVideoFile()) ArchiveVideoBadge(Modifier.align(Alignment.BottomStart))
            }
            ClipboardBitmapLoadState.Loading -> Spacer(Modifier.fillMaxWidth().height(96.dp))
            ClipboardBitmapLoadState.Unavailable -> Icon(
                painterResource(R.drawable.image), stringResource(R.string.clipboard_history_image_preview_unavailable),
                Modifier.padding(12.dp).size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if(files.size == 1 && total <= 1) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Tile(0) }
    } else {
        ClipboardPreviewMediaCollage(files.size, total) { Tile(it) }
    }
}
