/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.tv

import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.nextcloud.client.player.media3.datasource.PlaybackDataSourceFactory
import com.nextcloud.client.player.util.PlayerUtil.getPlaybackUri
import com.nextcloud.common.NextcloudClient
import com.owncloud.android.R
import com.owncloud.android.datamodel.OCFile
import com.owncloud.android.lib.common.utils.Log_OC
import com.owncloud.android.ui.activity.BaseActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout
import javax.inject.Inject

/**
 * Videos and music on the TV. Files stream straight from the server, never
 * converted, so the server does no more work than sending the file.
 *
 * Android's own player goes first. If the TV can't decode a file (an old
 * codec, DTS sound and the like), the same file is played with VLC instead.
 * Where a film was left off is remembered on this TV.
 */
@OptIn(UnstableApi::class)
class TvPlayerActivity : BaseActivity() {

    @Inject
    lateinit var dataSourceFactory: PlaybackDataSourceFactory

    private lateinit var files: List<OCFile>
    private lateinit var playerView: PlayerView
    private lateinit var vlcLayout: VLCVideoLayout
    private lateinit var overlay: TextView
    private lateinit var songName: TextView

    private var exo: ExoPlayer? = null
    private var vlc: MediaPlayer? = null
    private var libVlc: LibVLC? = null
    private var relay: TvStreamRelay? = null
    private var client: NextcloudClient? = null
    private var vlcIndex = 0
    private var overlayJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        files = TvQueue.files
        if (files.isEmpty()) {
            finish()
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        playerView = PlayerView(this).apply {
            setShowSubtitleButton(true)
            setShowNextButton(files.size > 1)
            setShowPreviousButton(files.size > 1)
            controllerAutoShow = true
            // Fading out leaves just the progress bar for a moment, and OK then landed on the gear
            // instead of pause. Gone at once, OK always brings the controls back on pause.
            setControllerAnimationEnabled(false)
            artworkDisplayMode = PlayerView.ARTWORK_DISPLAY_MODE_FIT
            defaultArtwork = ContextCompat.getDrawable(this@TvPlayerActivity, R.drawable.ic_music_grey600)
        }
        vlcLayout = VLCVideoLayout(this).apply { visibility = View.GONE }
        overlay = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = OVERLAY_TEXT_SP
            setBackgroundColor(OVERLAY_BACKGROUND)
            setPadding(OVERLAY_PADDING, OVERLAY_PADDING / 2, OVERLAY_PADDING, OVERLAY_PADDING / 2)
            visibility = View.GONE
        }
        songName = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = SONG_TEXT_SP
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            visibility = View.GONE
        }
        val fill = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        root.addView(playerView, fill)
        root.addView(vlcLayout, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(
            overlay,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.START
            ).apply { setMargins(OVERLAY_MARGIN, 0, 0, OVERLAY_MARGIN) }
        )
        root.addView(
            songName,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START
            ).apply { setMargins(OVERLAY_MARGIN, OVERLAY_MARGIN, OVERLAY_MARGIN, 0) }
        )
        setContentView(root)
        // The remote's keys go to whatever has focus: the player's own controls.
        playerView.isFocusable = true
        playerView.requestFocus()

        lifecycleScope.launch { client = clientRepository.getNextcloudClient() }
        startExo(TvQueue.start)
    }

    override fun onStop() {
        savePosition()
        exo?.pause()
        vlc?.pause()
        super.onStop()
    }

    override fun onDestroy() {
        releaseExo()
        releaseVlc()
        relay?.close()
        relay = null
        super.onDestroy()
    }

    // region Android's player

    private fun startExo(index: Int) {
        releaseVlc()
        playerView.visibility = View.VISIBLE
        vlcLayout.visibility = View.GONE
        playerView.requestFocus()
        val player = ExoPlayer.Builder(this)
            .setRenderersFactory(
                DefaultRenderersFactory(this)
                    .setEnableDecoderFallback(true)
                    .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            )
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setHandleAudioBecomingNoisy(true)
            .build()
        exo = player
        playerView.player = player
        player.setMediaItems(files.map(::mediaItem), index, resumeAt(files[index]))
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                if (error.errorCode in FIRST_DECODING_ERROR until LAST_DECODING_ERROR) {
                    Log_OC.i(TAG, "Android's player can't play this (${error.errorCodeName}); trying VLC")
                    startVlc(player.currentMediaItemIndex)
                } else {
                    showOverlay(getString(R.string.tv_cannot_play))
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                // A film whose sound (or picture) the TV can't decode plays silently
                // in Android's player rather than failing: VLC decodes it in software.
                if (cannotDecode(tracks, C.TRACK_TYPE_AUDIO) || cannotDecode(tracks, C.TRACK_TYPE_VIDEO)) {
                    Log_OC.i(TAG, "a track can't be decoded here; trying VLC")
                    startVlc(player.currentMediaItemIndex, player.currentPosition)
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                showSongName(files.getOrNull(player.currentMediaItemIndex))
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    files.getOrNull(player.currentMediaItemIndex - 1)?.let(::clearPosition)
                }
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    files.getOrNull(player.currentMediaItemIndex)?.let(::clearPosition)
                    finish()
                }
            }
        })
        player.prepare()
        player.play()
        showSongName(files[index])
    }

    /* Music has no picture to tell the songs apart, so its name stays on the screen. */
    private fun showSongName(file: OCFile?) {
        val song = file?.takeIf { TvFileKinds.of(it.mimeType, it.remotePath, it.isFolder) == TvFileKinds.Kind.AUDIO }
        songName.text = song?.fileName.orEmpty()
        songName.visibility = if (song != null) View.VISIBLE else View.GONE
    }

    private fun cannotDecode(tracks: Tracks, type: Int): Boolean {
        val groups = tracks.groups.filter { it.type == type }
        return groups.isNotEmpty() && groups.none { it.isSupported }
    }

    private fun mediaItem(file: OCFile): MediaItem = MediaItem.Builder()
        .setUri(file.getPlaybackUri())
        .setMediaId(file.remotePath)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(file.fileName).setDisplayTitle(file.fileName).build())
        .build()

    private fun releaseExo() {
        exo?.let {
            playerView.player = null
            it.release()
        }
        exo = null
    }

    // endregion

    // region VLC

    /* VLC comes in the TV-only part of the app; without it, say the file can't be played. */
    private fun startVlc(index: Int, positionMs: Long = -1) {
        try {
            startVlcPlayer(index, positionMs)
        } catch (e: LinkageError) {
            Log_OC.w(TAG, "VLC isn't installed on this device: ${e.message}")
            showOverlay(getString(R.string.tv_cannot_play))
        }
    }

    private fun startVlcPlayer(index: Int, positionMs: Long) {
        val ready = client
        if (ready == null) {
            showOverlay(getString(R.string.tv_cannot_play))
            return
        }
        val file = files[index]
        val startAt = if (positionMs > 0) positionMs else resumeAt(file)
        releaseExo()
        releaseVlc()
        playerView.visibility = View.GONE
        vlcLayout.visibility = View.VISIBLE
        vlcIndex = index
        showSongName(file)

        val streams = relay ?: TvStreamRelay(ready).also { relay = it }
        val lib = LibVLC(this, arrayListOf("--audio-time-stretch", "--no-drop-late-frames", "--no-skip-frames"))
        val player = MediaPlayer(lib)
        libVlc = lib
        vlc = player
        player.attachViews(vlcLayout, null, true, false)
        val media = Media(lib, Uri.parse(streams.urlFor(file)))
        media.setHWDecoderEnabled(true, false)
        media.addOption(":network-caching=$NETWORK_CACHE_MS")
        player.media = media
        media.release()
        var resumed = startAt <= 0
        player.setEventListener { event ->
            when (event.type) {
                MediaPlayer.Event.Playing -> if (!resumed) {
                    resumed = true
                    player.time = startAt
                }
                MediaPlayer.Event.EndReached -> {
                    clearPosition(file)
                    if (vlcIndex < files.lastIndex) startExo(vlcIndex + 1) else finish()
                }
                MediaPlayer.Event.EncounteredError -> showOverlay(getString(R.string.tv_cannot_play))
            }
        }
        player.play()
        showOverlay(file.fileName)
    }

    private fun releaseVlc() {
        vlc?.let {
            it.setEventListener(null)
            it.stop()
            it.detachViews()
            it.release()
        }
        vlc = null
        libVlc?.release()
        libVlc = null
    }

    /* VLC has no on-screen controls of its own here, so the remote drives it:
       OK pauses, left and right skip back 10 s and ahead 30 s, up changes the
       subtitles and down the sound track. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val player = vlc ?: return super.dispatchKeyEvent(event)
        if (event.action != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_SPACE,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                if (player.isPlaying) player.pause() else player.play()
                showOverlay(position(player))
            }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> {
                player.time = (player.time - SKIP_BACK_MS).coerceAtLeast(0)
                showOverlay(position(player))
            }
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                player.time = (player.time + SKIP_AHEAD_MS).coerceAtMost((player.length - 1).coerceAtLeast(0))
                showOverlay(position(player))
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CAPTIONS -> {
                val tracks = player.spuTracks.orEmpty()
                if (tracks.isNotEmpty()) {
                    val next = tracks[(tracks.indexOfFirst { it.id == player.spuTrack } + 1) % tracks.size]
                    player.spuTrack = next.id
                    showOverlay(next.name)
                }
            }
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK -> {
                val tracks = player.audioTracks.orEmpty().filter { it.id >= 0 }
                if (tracks.isNotEmpty()) {
                    val next = tracks[(tracks.indexOfFirst { it.id == player.audioTrack } + 1) % tracks.size]
                    player.audioTrack = next.id
                    showOverlay(next.name)
                }
            }
            KeyEvent.KEYCODE_MEDIA_NEXT -> if (vlcIndex < files.lastIndex) startExo(vlcIndex + 1)
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> if (vlcIndex > 0) startExo(vlcIndex - 1)
            else -> return super.dispatchKeyEvent(event)
        }
        return true
    }

    private fun position(player: MediaPlayer): String =
        "${files[vlcIndex].fileName}  ${clock(player.time)} / ${clock(player.length)}"

    // endregion

    private fun showOverlay(text: String) {
        overlay.text = text
        overlay.visibility = View.VISIBLE
        overlayJob?.cancel()
        overlayJob = lifecycleScope.launch {
            delay(OVERLAY_MILLIS)
            overlay.visibility = View.GONE
        }
    }

    // region Where it was left off

    private fun prefs() = getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun key(file: OCFile) = "${file.remotePath}|${file.etag}"

    private fun resumeAt(file: OCFile): Long = prefs().getLong(key(file), 0L)

    private fun clearPosition(file: OCFile) = prefs().edit { remove(key(file)) }

    private fun savePosition() {
        val exoNow = exo
        val vlcNow = vlc
        val (file, at, length) = when {
            exoNow != null -> Triple(files.getOrNull(exoNow.currentMediaItemIndex), exoNow.currentPosition, exoNow.duration)
            vlcNow != null -> Triple(files.getOrNull(vlcIndex), vlcNow.time, vlcNow.length)
            else -> return
        }
        if (file == null) return
        // Only films worth coming back to: past the first minute and not at the credits.
        if (length > MIN_RESUME_LENGTH_MS && at > RESUME_MARGIN_MS && at < length - RESUME_MARGIN_MS) {
            prefs().edit { putLong(key(file), at) }
        } else if (length > 0 && at >= length - RESUME_MARGIN_MS) {
            clearPosition(file)
        }
    }

    // endregion

    companion object {
        private const val TAG = "TvPlayerActivity"
        private const val PREFS = "tv_resume"

        // PlaybackException's parsing (3xxx), decoding (4xxx) and audio-output (5xxx) errors.
        private const val FIRST_DECODING_ERROR = 3000
        private const val LAST_DECODING_ERROR = 6000

        private const val SKIP_BACK_MS = 10_000L
        private const val SKIP_AHEAD_MS = 30_000L
        private const val NETWORK_CACHE_MS = 3000
        private const val MIN_RESUME_LENGTH_MS = 5 * 60_000L
        private const val RESUME_MARGIN_MS = 60_000L
        private const val OVERLAY_MILLIS = 3500L
        private const val OVERLAY_TEXT_SP = 20f
        private const val SONG_TEXT_SP = 28f
        private const val OVERLAY_PADDING = 32
        private const val OVERLAY_MARGIN = 72
        private const val OVERLAY_BACKGROUND = 0xAA000000.toInt()

        private fun clock(ms: Long): String {
            val total = (ms / MILLIS).coerceAtLeast(0)
            val h = total / SECONDS_PER_HOUR
            val m = (total % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE
            val s = total % SECONDS_PER_MINUTE
            return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
        }

        private const val MILLIS = 1000
        private const val SECONDS_PER_HOUR = 3600
        private const val SECONDS_PER_MINUTE = 60
    }
}
