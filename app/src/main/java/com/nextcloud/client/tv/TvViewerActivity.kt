/*
 * NCTV - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.tv

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nextcloud.common.NextcloudClient
import com.owncloud.android.R
import com.owncloud.android.datamodel.OCFile
import com.owncloud.android.ui.activity.BaseActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Photos, PDFs and text on the big screen. Left and right move through the
 * photos of the row it was opened from; OK starts and stops a slideshow.
 * Anything it can't show is offered to another app on the TV.
 */
class TvViewerActivity : BaseActivity() {

    private var client by mutableStateOf<NextcloudClient?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val files = TvQueue.files
        if (files.isEmpty()) {
            finish()
            return
        }
        val start = TvQueue.start
        setContent { TvTheme(client) { Viewer(files, start) } }
        lifecycleScope.launch { client = clientRepository.getNextcloudClient() }
    }

    override fun onDestroy() {
        File(cacheDir, VIEW_DIR).deleteRecursively()
        super.onDestroy()
    }

    private fun keepScreenOn(on: Boolean) {
        if (on) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    @Composable
    private fun Viewer(files: List<OCFile>, start: Int) {
        var index by remember { mutableIntStateOf(start.coerceIn(0, files.lastIndex)) }
        val file = files[index]
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            when (TvFileKinds.of(file.mimeType, file.remotePath, file.isFolder)) {
                TvFileKinds.Kind.IMAGE -> PhotoPane(files, index) { index = it }
                TvFileKinds.Kind.PDF -> PdfPane(file)
                TvFileKinds.Kind.TEXT -> TextPane(file)
                else -> OtherPane(file)
            }
        }
    }

    // region Photos

    @Composable
    private fun PhotoPane(files: List<OCFile>, index: Int, onIndex: (Int) -> Unit) {
        val client = LocalTvClient.current
        val file = files[index]
        val (width, height) = screenPixels()
        var bitmap by remember(file.remotePath) { mutableStateOf<Bitmap?>(null) }
        var failed by remember(file.remotePath) { mutableStateOf(false) }
        var slideshow by remember { mutableStateOf(false) }
        var overlay by remember { mutableIntStateOf(0) }
        val focus = remember { FocusRequester() }

        LaunchedEffect(file.remotePath, client) {
            if (client == null) return@LaunchedEffect
            val shown = withContext(Dispatchers.IO) { TvImages.full(client, file, width, height) }
            bitmap = shown
            failed = shown == null
            // Get the next one ready while this one is looked at.
            files.getOrNull(index + 1)?.let { next ->
                if (TvFileKinds.of(next.mimeType, next.remotePath) == TvFileKinds.Kind.IMAGE) {
                    withContext(Dispatchers.IO) { TvImages.full(client, next, width, height) }
                }
            }
        }
        LaunchedEffect(slideshow, index) {
            keepScreenOn(slideshow)
            if (slideshow) {
                delay(SLIDE_MILLIS)
                onIndex(if (index < files.lastIndex) index + 1 else 0)
            }
        }
        LaunchedEffect(overlay, index) {
            delay(OVERLAY_MILLIS)
            overlay = -1
        }
        LaunchedEffect(Unit) { focus.requestFocus() }

        Box(
            Modifier
                .fillMaxSize()
                .focusRequester(focus)
                .focusable()
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (event.key) {
                        Key.DirectionRight, Key.PageDown, Key.MediaNext -> {
                            if (index < files.lastIndex) onIndex(index + 1)
                            true
                        }
                        Key.DirectionLeft, Key.PageUp, Key.MediaPrevious -> {
                            if (index > 0) onIndex(index - 1)
                            true
                        }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.Spacebar, Key.MediaPlayPause, Key.MediaPlay -> {
                            slideshow = !slideshow
                            overlay = if (overlay < 0) 0 else overlay + 1
                            true
                        }
                        Key.DirectionUp, Key.DirectionDown, Key.Info -> {
                            overlay = if (overlay < 0) 0 else overlay + 1
                            true
                        }
                        else -> false
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val shown = bitmap
            when {
                shown != null -> Image(
                    shown.asImageBitmap(),
                    contentDescription = file.fileName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                failed -> Text(stringResource(R.string.tv_cannot_open), style = MaterialTheme.typography.titleLarge, color = Color.White)
                else -> Text(stringResource(R.string.tv_loading), style = MaterialTheme.typography.titleLarge, color = Color.White)
            }
            if (overlay >= 0) {
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(48.dp)
                        .background(Color(0xAA000000), RoundedCornerShape(10.dp))
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    Text(file.fileName, style = MaterialTheme.typography.titleMedium, color = Color.White)
                    val position = stringResource(R.string.tv_photo_of, index + 1, files.size)
                    val label = if (slideshow) "$position · ${stringResource(R.string.tv_slideshow)}" else position
                    Text(label, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFDDDDDD))
                }
            }
        }
    }

    // endregion

    // region PDF

    private class Pdf(val descriptor: ParcelFileDescriptor, val renderer: PdfRenderer) {
        fun close() {
            renderer.close()
            descriptor.close()
        }
    }

    @Composable
    private fun PdfPane(file: OCFile) {
        val client = LocalTvClient.current
        val (width, height) = screenPixels()
        var pdf by remember { mutableStateOf<Pdf?>(null) }
        var failed by remember { mutableStateOf(false) }
        var page by remember { mutableIntStateOf(0) }
        var bitmap by remember { mutableStateOf<Bitmap?>(null) }
        val focus = remember { FocusRequester() }

        LaunchedEffect(client) {
            if (client == null) return@LaunchedEffect
            pdf = withContext(Dispatchers.IO) {
                val target = File(File(cacheDir, VIEW_DIR), "view.pdf")
                if (!TvImages.download(client, file, target)) return@withContext null
                try {
                    val descriptor = ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY)
                    Pdf(descriptor, PdfRenderer(descriptor))
                } catch (e: IOException) {
                    null
                } catch (e: SecurityException) {
                    null // password-protected
                }
            }
            failed = pdf == null
        }
        DisposableEffect(Unit) { onDispose { pdf?.close() } }
        LaunchedEffect(pdf, page) {
            val open = pdf ?: return@LaunchedEffect
            bitmap = withContext(Dispatchers.Default) {
                synchronized(open) {
                    open.renderer.openPage(page).use { p ->
                        val scale = minOf(width.toFloat() / p.width, height.toFloat() / p.height)
                        val out = Bitmap.createBitmap(
                            (p.width * scale).toInt().coerceAtLeast(1),
                            (p.height * scale).toInt().coerceAtLeast(1),
                            Bitmap.Config.ARGB_8888
                        )
                        out.eraseColor(android.graphics.Color.WHITE)
                        p.render(out, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        out
                    }
                }
            }
        }
        LaunchedEffect(Unit) { focus.requestFocus() }

        val pages = pdf?.renderer?.pageCount ?: 0
        if (failed) {
            OtherPane(file)
            return
        }
        Box(
            Modifier
                .fillMaxSize()
                .focusRequester(focus)
                .focusable()
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown || pages == 0) return@onKeyEvent false
                    when (event.key) {
                        Key.DirectionRight, Key.DirectionDown, Key.PageDown, Key.MediaNext, Key.Spacebar -> {
                            if (page < pages - 1) page++
                            true
                        }
                        Key.DirectionLeft, Key.DirectionUp, Key.PageUp, Key.MediaPrevious -> {
                            if (page > 0) page--
                            true
                        }
                        Key.MoveHome -> {
                            page = 0
                            true
                        }
                        Key.MoveEnd -> {
                            page = pages - 1
                            true
                        }
                        else -> false
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val shown = bitmap
            if (shown != null) {
                Image(shown.asImageBitmap(), contentDescription = file.fileName, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            } else {
                Text(stringResource(R.string.tv_downloading), style = MaterialTheme.typography.titleLarge, color = Color.White)
            }
            if (pages > 0) {
                Text(
                    stringResource(R.string.tv_page_of, page + 1, pages),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(32.dp)
                        .background(Color(0xAA000000), RoundedCornerShape(8.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }
    }

    // endregion

    // region Text

    @Composable
    private fun TextPane(file: OCFile) {
        val client = LocalTvClient.current
        var text by remember { mutableStateOf<String?>(null) }
        var failed by remember { mutableStateOf(false) }
        val scroll = rememberScrollState()
        val scope = rememberCoroutineScope()
        val focus = remember { FocusRequester() }

        LaunchedEffect(client) {
            if (client == null) return@LaunchedEffect
            if (file.fileLength > MAX_TEXT_BYTES) {
                failed = true
                return@LaunchedEffect
            }
            text = withContext(Dispatchers.IO) { TvImages.bytes(client, file)?.toString(Charsets.UTF_8) }
            failed = text == null
        }

        if (failed) {
            OtherPane(file)
            return
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
        Column(
            Modifier
                .fillMaxSize()
                .tvBackdrop()
                .focusRequester(focus)
                .focusable()
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                    val step = when (event.key) {
                        Key.DirectionDown -> SCROLL_STEP
                        Key.DirectionUp -> -SCROLL_STEP
                        Key.PageDown, Key.DirectionRight, Key.Spacebar -> SCROLL_PAGE
                        Key.PageUp, Key.DirectionLeft -> -SCROLL_PAGE
                        else -> return@onKeyEvent false
                    }
                    scope.launch { scroll.animateScrollBy(step) }
                    true
                }
                .verticalScroll(scroll)
                .padding(horizontal = 64.dp, vertical = 36.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(file.fileName, style = MaterialTheme.typography.headlineSmall)
            Text(
                text ?: stringResource(R.string.tv_loading),
                style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    // endregion

    // region Anything else

    @Composable
    private fun OtherPane(file: OCFile) {
        val client = LocalTvClient.current
        val (width, height) = screenPixels()
        var preview by remember { mutableStateOf<Bitmap?>(null) }
        var busy by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val focus = remember { FocusRequester() }

        LaunchedEffect(client) {
            if (client != null && file.isPreviewAvailable) {
                preview = withContext(Dispatchers.IO) { TvImages.preview(client, file, width / 2, height / 2, crop = false) }
            }
        }
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

        Column(
            Modifier.fillMaxSize().padding(48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically)
        ) {
            preview?.let {
                Image(
                    it.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(width = 640.dp, height = 360.dp)
                )
            }
            Text(file.fileName, style = MaterialTheme.typography.headlineSmall, color = Color.White)
            Text(stringResource(R.string.tv_cannot_open), style = MaterialTheme.typography.bodyLarge, color = Color(0xFFCCCCCC))
            TvButton(
                onClick = {
                    val ready = client
                    if (busy || ready == null) return@TvButton
                    busy = true
                    scope.launch {
                        openWithAnotherApp(ready, file)
                        busy = false
                    }
                },
                modifier = Modifier.focusRequester(focus)
            ) {
                Text(stringResource(if (busy) R.string.tv_downloading else R.string.tv_open_with))
            }
        }
    }

    /* Copies the file to the app's private cache and hands it over through the
       app's own FileProvider, read-only, to whichever app the person picks. */
    private suspend fun openWithAnotherApp(client: NextcloudClient, file: OCFile) {
        val target = File(File(cacheDir, SHARE_DIR), file.fileName)
        val ok = withContext(Dispatchers.IO) { TvImages.download(client, file, target) }
        if (!ok) {
            Toast.makeText(this, R.string.tv_could_not_load, Toast.LENGTH_LONG).show()
            return
        }
        val uri = FileProvider.getUriForFile(this, getString(R.string.file_provider_authority), target)
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, file.mimeType?.takeIf { it.contains('/') } ?: "*/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(Intent.createChooser(view, getString(R.string.tv_open_with)))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, R.string.tv_cannot_open, Toast.LENGTH_LONG).show()
        }
    }

    // endregion

    @Composable
    private fun screenPixels(): Pair<Int, Int> {
        val config = LocalConfiguration.current
        val density = LocalDensity.current.density
        val w = (config.screenWidthDp * density).toInt().coerceIn(MIN_WIDTH, MAX_SIDE)
        val h = (config.screenHeightDp * density).toInt().coerceIn(MIN_HEIGHT, MAX_SIDE)
        return w to h
    }

    companion object {
        private const val VIEW_DIR = "tv-view"
        private const val SHARE_DIR = "attachments/tv"
        private const val SLIDE_MILLIS = 6000L
        private const val OVERLAY_MILLIS = 3500L
        private const val MAX_TEXT_BYTES = 2L * 1024 * 1024
        private const val MAX_SIDE = 2560
        private const val MIN_WIDTH = 640
        private const val MIN_HEIGHT = 360
        private const val SCROLL_STEP = 160f
        private const val SCROLL_PAGE = 700f
    }
}
