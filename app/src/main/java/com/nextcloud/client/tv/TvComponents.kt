/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.tv

import android.graphics.Bitmap
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.owncloud.android.R
import com.owncloud.android.datamodel.OCFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A list that is loading, failed, or here. */
sealed interface TvLoad<out T> {
    data object Loading : TvLoad<Nothing>
    data object Failed : TvLoad<Nothing>

    /* Not a data class: two records of one file count as equal even after a rename, so
       a list compared by its contents looked unchanged and kept showing the old name. */
    class Done<T>(val items: T) : TvLoad<T>
}

/** Card sizes: wide for videos, folders and documents, square for photos and music. */
enum class TvCardShape(val width: Dp, val aspect: Float) {
    WIDE(240.dp, 16f / 9f),
    SQUARE(170.dp, 1f)
}

fun cardShapeFor(file: OCFile): TvCardShape = when (TvFileKinds.of(file.mimeType, file.remotePath, file.isFolder)) {
    TvFileKinds.Kind.IMAGE, TvFileKinds.Kind.AUDIO -> TvCardShape.SQUARE
    else -> TvCardShape.WIDE
}

@DrawableRes
fun iconFor(kind: TvFileKinds.Kind): Int = when (kind) {
    TvFileKinds.Kind.FOLDER -> R.drawable.folder
    TvFileKinds.Kind.IMAGE -> R.drawable.ic_image_grey600
    TvFileKinds.Kind.VIDEO -> R.drawable.ic_movie_grey600
    TvFileKinds.Kind.AUDIO -> R.drawable.ic_music_grey600
    TvFileKinds.Kind.PDF -> R.drawable.file_pdf
    TvFileKinds.Kind.TEXT -> R.drawable.file_text
    TvFileKinds.Kind.OFFICE -> R.drawable.file_doc
    TvFileKinds.Kind.OTHER -> R.drawable.ic_document_grey600
}

/** The server's preview of [file], or its kind's icon while there is none. */
@Composable
fun TvThumbnail(file: OCFile, widthPx: Int, heightPx: Int, modifier: Modifier = Modifier) {
    val client = LocalTvClient.current
    val kind = TvFileKinds.of(file.mimeType, file.remotePath, file.isFolder)
    var bitmap by remember(file.localId, file.etag) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(file.localId, file.etag, client) {
        if (client != null && kind != TvFileKinds.Kind.FOLDER && file.isPreviewAvailable) {
            // Some previews (unfinished documents, videos that start on black) come back as one flat colour: show the icon instead.
            bitmap = withContext(Dispatchers.IO) { TvImages.preview(client, file, widthPx, heightPx, crop = true)?.takeUnless(TvImages::looksBlank) }
        }
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        val shown = bitmap
        if (shown != null) {
            Image(shown.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            // Drawn in the theme's light colour: the stock grey icons all but vanish on a dark card.
            Icon(painterResource(iconFor(kind)), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(64.dp))
        }
        if (kind == TvFileKinds.Kind.VIDEO && shown != null) {
            Icon(
                painterResource(R.drawable.ic_play_arrow),
                contentDescription = null,
                tint = androidx.compose.ui.graphics.Color.White,
                modifier = Modifier.size(40.dp).background(
                    androidx.compose.ui.graphics.Color(0x88000000),
                    RoundedCornerShape(50)
                )
            )
        }
    }
}

/** One file as a card: picture on top, name under it. OK opens it. */
@Composable
fun TvFileCard(
    file: OCFile,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: TvCardShape = cardShapeFor(file),
    onLongClick: (() -> Unit)? = null
) {
    // The card grows out of its middle when the remote is on it, so the name under it
    // moves down by as much as the card's bottom edge does and is never covered.
    var focused by remember { mutableStateOf(false) }
    var cardHeight by remember { mutableIntStateOf(0) }
    val grown by animateFloatAsState(if (focused) 1f else 0f, label = "name")
    Column(modifier.width(shape.width)) {
        Card(
            onClick = onClick,
            onLongClick = onLongClick,
            scale = TvCardFocus.scale(),
            border = TvCardFocus.border(),
            glow = TvCardFocus.glow(),
            shape = TvCardFocus.shape(),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(shape.aspect)
                .onSizeChanged { cardHeight = it.height }
                .onFocusChanged { focused = it.hasFocus }
        ) {
            val px = (shape.width.value * 2).toInt()
            TvThumbnail(file, px, (px / shape.aspect).toInt(), Modifier.fillMaxSize())
        }
        Text(
            text = file.fileName,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .zIndex(1f)
                .graphicsLayer { translationY = grown * cardHeight * (CARD_GROW - 1f) / 2 }
                .padding(top = 8.dp, start = 2.dp, end = 2.dp)
        )
    }
}

/** A titled row of cards, as on the home screen. */
@Composable
fun TvShelfRow(
    title: String,
    load: TvLoad<List<OCFile>>,
    onOpen: (OCFile, List<OCFile>) -> Unit,
    onRetry: () -> Unit,
    here: FocusRequester = remember { FocusRequester() },
    onHold: ((OCFile, List<OCFile>) -> Unit)? = null,
    landOn: String? = null,
    onLanded: () -> Unit = {}
) {
    // After Try again the button stays (saying Loading) until the row arrives,
    // then the remote moves onto the row, so it is never left with nothing to stand on.
    var retrying by remember { mutableStateOf(false) }
    LaunchedEffect(load) {
        if (retrying && load !is TvLoad.Loading) {
            retrying = false
            withFrameNanos { }
            withFrameNanos { }
            runCatching { here.requestFocus() }
        }
    }
    Column(Modifier.fillMaxWidth()) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 48.dp, bottom = 12.dp)
        )
        when (load) {
            TvLoad.Loading -> if (retrying) {
                Box(Modifier.padding(start = 48.dp)) {
                    TvButton(onClick = {}, modifier = Modifier.focusRequester(here)) { Text(stringResource(R.string.tv_loading)) }
                }
            } else {
                TvNote(stringResource(R.string.tv_loading), Modifier.padding(start = 48.dp).height(60.dp))
            }
            TvLoad.Failed -> Box(Modifier.padding(start = 48.dp)) {
                TvButton(onClick = {
                    retrying = true
                    onRetry()
                }, modifier = Modifier.focusRequester(here)) { Text(stringResource(R.string.tv_try_again)) }
            }
            is TvLoad.Done -> if (load.items.isEmpty()) {
                TvNote(stringResource(R.string.tv_nothing_here), Modifier.padding(start = 48.dp).height(60.dp))
            } else {
                val state = rememberLazyListState()
                val lander = rememberTvLander(
                    landOn,
                    load.items,
                    isShown = { at -> state.layoutInfo.visibleItemsInfo.any { it.index == at } },
                    scrollTo = { state.scrollToItem(it) },
                    onLanded = onLanded
                )
                LazyRow(
                    state = state,
                    horizontalArrangement = Arrangement.spacedBy(TvSpacing.cardGap),
                    contentPadding = PaddingValues(horizontal = 48.dp, vertical = 12.dp),
                    modifier = Modifier.focusRequester(here).focusRestorer()
                ) {
                    items(load.items, key = { it.remotePath }) { file ->
                        TvFileCard(file, onClick = { onOpen(file, load.items) }, modifier = lander.modifierFor(file.remotePath), onLongClick = onHold?.let { { it(file, load.items) } })
                    }
                }
            }
        }
    }
}

@Composable
fun TvNote(text: String, modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A big icon-and-words tile, for actions like "New document". */
@Composable
fun TvActionCard(label: String, icon: Painter, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        onClick = onClick,
        scale = TvCardFocus.scale(),
        border = TvCardFocus.border(),
        glow = TvCardFocus.glow(),
        shape = TvCardFocus.shape(),
        modifier = modifier.width(220.dp).height(110.dp)
    ) {
        Column(
            Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(36.dp))
            Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp), maxLines = 1)
        }
    }
}
