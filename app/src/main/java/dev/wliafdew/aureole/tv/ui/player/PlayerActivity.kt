package dev.wliafdew.aureole.tv.ui.player

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.TypedValue
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.TooltipCompat
import androidx.leanback.widget.BaseGridView
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.ui.CaptionStyleCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.wliafdew.aureole.tv.AureoleApp
import dev.wliafdew.aureole.tv.R
import dev.wliafdew.aureole.tv.data.SessionStore
import dev.wliafdew.aureole.tv.data.model.AudioTrackResponse
import dev.wliafdew.aureole.tv.data.model.ChapterResponse
import dev.wliafdew.aureole.tv.data.model.LanguageLabels
import dev.wliafdew.aureole.tv.data.model.LibraryBuilder
import dev.wliafdew.aureole.tv.data.model.LibraryItem
import dev.wliafdew.aureole.tv.data.model.ProgressReport
import dev.wliafdew.aureole.tv.data.model.ProgressResponse
import dev.wliafdew.aureole.tv.data.model.SessionResponse
import dev.wliafdew.aureole.tv.data.model.ShowGroup
import dev.wliafdew.aureole.tv.data.model.StartSessionPayload
import dev.wliafdew.aureole.tv.data.model.SubtitleTrackResponse
import dev.wliafdew.aureole.tv.databinding.ActivityPlayerBinding
import dev.wliafdew.aureole.tv.databinding.ItemEpisodeCardBinding
import dev.wliafdew.aureole.tv.databinding.ItemFilterChipBinding
import dev.wliafdew.aureole.tv.databinding.ItemTrackOptionBinding
import dev.wliafdew.aureole.tv.ui.common.TvUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import kotlin.math.abs

@OptIn(UnstableApi::class)
class PlayerActivity : AppCompatActivity() {

    private data class PickerOption(
        val id: String,
        val label: String,
        val selected: Boolean,
    )

    private enum class PickerKind { AUDIO, SUBTITLE, QUALITY, EPISODES }

    private lateinit var binding: ActivityPlayerBinding
    private var player: ExoPlayer? = null

    private var movieId: String = ""
    private var exploreSlug: String? = null
    private var trailerUrl: String? = null
    private var exploreEpisodeIndex: Int = 0
    private var exploreEpisodeCount: Int = 1
    private var exploreTitle: String = ""
    private var exploreSubtitle: String = ""
    private var currentItem: LibraryItem? = null
    private var currentShow: ShowGroup? = null
    private var drawerSeason: Int = 1
    private var showEpisodes: List<LibraryItem> = emptyList()
    private var prevEpisode: LibraryItem? = null
    private var nextEpisode: LibraryItem? = null

    private var session: SessionResponse? = null
    private var subtitles: List<SubtitleTrackResponse> = emptyList()
    private var activeAudioTrackId: Int? = null
    private var activeSubtitleTrackId: Int? = null
    private var subtitleSelectionApplied = false
    private var audioSelectionApplied = false
    private var forceH264Only = false
    private var activePicker: PickerKind? = null

    private val seekHold = SeekHold()
    private var pendingScrubTargetMs: Long? = null
    private var scrubOriginMs = 0L

    /** The remote's keys only choose a place, and OK goes there. The 10 s buttons go at once. */
    private var scrubNeedsOk = false
    private var resumeAfterScrub = false
    private lateinit var seekPreview: SeekPreview
    private lateinit var seekMarks: SeekMarksDrawable
    private val seekTickRunnable = Runnable { tickSeek() }

    private val uiHandler = Handler(Looper.getMainLooper())
    private val hideControlsRunnable = Runnable { hideControls() }
    private val hideToastRunnable = Runnable { TvUi.fadeOut(binding.toastBadge, 140L) }
    private val showSpinnerRunnable = Runnable { binding.loadingSpinner.visibility = View.VISIBLE }
    private val startupTimeoutRunnable = Runnable { onStartupTimedOut() }

    private var openJob: Job? = null
    private var remuxSeekJob: Job? = null
    private val remuxBuffer = RemuxBuffer()
    private var tickerJob: Job? = null
    private var lastSavedAtMs: Long = 0L
    private var lastLoadErrorMsg: String? = null
    private var startupRetryCount = 0
    private var currentStreamUrl: String? = null
    private var lastRequestedStartSecs: Double = 0.0

    private val trackAdapter = TrackOptionAdapter { option -> onPickerOptionSelected(option) }
    private lateinit var playerSeasonAdapter: PlayerSeasonAdapter
    private lateinit var playerEpisodeAdapter: PlayerEpisodeAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPlayerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        movieId = intent.getStringExtra(EXTRA_MOVIE_ID).orEmpty()
        exploreSlug = intent.getStringExtra(EXTRA_EXPLORE_SLUG)?.takeIf { it.isNotBlank() }
        trailerUrl = intent.getStringExtra(EXTRA_TRAILER_URL)?.takeIf { it.isNotBlank() }
        exploreEpisodeIndex = intent.getIntExtra(EXTRA_EXPLORE_EP_INDEX, 0)
        exploreTitle = intent.getStringExtra(EXTRA_EXPLORE_TITLE).orEmpty()
        exploreSubtitle = intent.getStringExtra(EXTRA_EXPLORE_SUBTITLE).orEmpty()
        val startSecs = intent.getDoubleExtra(EXTRA_START_SECS, 0.0)
        if (movieId.isBlank() && exploreSlug == null && trailerUrl == null) {
            finish()
            return
        }

        setupPlayer()
        setupControls()
        when {
            trailerUrl != null -> openTrailerStream(trailerUrl!!)
            exploreSlug != null -> openExploreStream(exploreEpisodeIndex)
            else -> {
                loadItemMetadata(movieId)
                openMedia(startSecs)
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // The key up of a held key goes to whatever took the focus.
        if (!hasFocus) seekHold.release(SystemClock.uptimeMillis())
    }

    override fun onStop() {
        super.onStop()
        cancelScrub(resume = false)
        player?.pause()
        flushProgressAsync()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiHandler.removeCallbacksAndMessages(null)
        openJob?.cancel()
        tickerJob?.cancel()
        flushProgressAsync()
        stopServerSessionAsync(session?.sessionId)
        session = null
        player?.release()
        player = null
    }

    private fun setupPlayer() {
        val app = AureoleApp.from(this)
        val dataSourceFactory = OkHttpDataSource.Factory(app.mediaHttpClient)

        // Memory-capped LoadControl tuned for weak 1-2 GB RAM Android TV boxes AND instant seeking:
        // - 500ms / 1000ms playback thresholds resume immediately on the first segment after a seek
        //   (instead of waiting for 2 full 4s segments).
        // - 20s backBuffer keeps recent video in RAM so -10s / -20s rewinds are 0ms instant!
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 12_000,
                /* maxBufferMs = */ 24_000,
                /* bufferForPlaybackMs = */ 500,
                /* bufferForPlaybackAfterRebufferMs = */ 1_000,
            )
            .setBackBuffer(
                /* backBufferDurationMs = */ RemuxBuffer.BACK_BUFFER_MS,
                /* retainBackBufferFromKeyframe = */ true,
            )
            .setTargetBufferBytes(24 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()

        val exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setLoadControl(loadControl)
            .build()
        // Snap seeks to nearest keyframe so weak TV hardware decoders display the new frame
        // immediately (1 frame decode) instead of decoding & discarding 100+ frames per seek.
        exo.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        exo.addAnalyticsListener(object : AnalyticsListener {
            override fun onLoadError(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: LoadEventInfo,
                mediaLoadData: MediaLoadData,
                error: IOException,
                wasCanceled: Boolean,
            ) {
                lastLoadErrorMsg = "${error.javaClass.simpleName}: ${error.message} (${loadEventInfo.uri})"
                Log.e(TAG, "Exo loadError uri=${loadEventInfo.uri} canceled=$wasCanceled err=${error.message}", error)
            }

            override fun onVideoDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long,
            ) {
                Log.i(TAG, "Video decoder ready: $decoderName (${initializationDurationMs}ms)")
            }

            override fun onAudioDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long,
            ) {
                Log.i(TAG, "Audio decoder ready: $decoderName (${initializationDurationMs}ms)")
            }

            override fun onVideoInputFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                format: Format,
                decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?,
            ) {
                Log.i(TAG, "Video format: ${format.sampleMimeType} ${format.width}x${format.height}")
            }
        })

        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                val stateName = when (playbackState) {
                    Player.STATE_IDLE -> "IDLE"
                    Player.STATE_BUFFERING -> "BUFFERING"
                    Player.STATE_READY -> "READY"
                    Player.STATE_ENDED -> "ENDED"
                    else -> playbackState.toString()
                }
                Log.i(TAG, "Playback state=$stateName posMs=${exo.currentPosition} bufMs=${exo.bufferedPosition}")
                when (playbackState) {
                    Player.STATE_BUFFERING -> {
                        showSpinnerSoon()
                    }
                    Player.STATE_READY -> {
                        cancelStartupWatchdog()
                        startupRetryCount = 0
                        hideSpinner()
                        if (pendingScrubTargetMs == null) endScrubDisplay()
                        applySubtitleTrackToExo()
                        applyDirectPlayAudioTrackToExo()
                        updateTimeUi()
                    }
                    Player.STATE_ENDED -> {
                        cancelStartupWatchdog()
                        if (trailerUrl != null) {
                            finish()
                            return
                        }
                        onMediaEnded()
                    }
                    else -> Unit
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updatePlayPauseIcon(isPlaying)
                if (isPlaying) {
                    scheduleHideControls()
                } else {
                    flushProgressAsync()
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                if (!subtitleSelectionApplied) {
                    applySubtitleTrackToExo()
                }
                if (!audioSelectionApplied) {
                    applyDirectPlayAudioTrackToExo()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                cancelStartupWatchdog()
                Log.e(TAG, "onPlayerError code=${error.errorCodeName} msg=${error.message}", error)
                val curPos = currentPositionSecs().takeIf { it > 0.5 } ?: lastRequestedStartSecs
                if (exploreSlug == null && trailerUrl == null && !forceH264Only) {
                    forceH264Only = true
                    showToast(getString(R.string.player_fallback_h264), durationMs = 4500L)
                    openMedia(curPos)
                } else {
                    hideSpinner()
                    showError(error.localizedMessage ?: "Lỗi giải mã video (${error.errorCodeName})")
                }
            }
        })

        player = exo
        binding.playerView.player = exo

        // 10-foot couch-readable TV subtitle styling (28sp white text + dark outline).
        binding.playerView.subtitleView?.apply {
            setStyle(
                CaptionStyleCompat(
                    Color.WHITE,
                    Color.argb(150, 0, 0, 0),
                    Color.TRANSPARENT,
                    CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                    Color.BLACK,
                    null,
                ),
            )
            setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setBottomPaddingFraction(0.065f)
        }
    }

    private fun onMediaEnded() {
        flushProgressAsync(forceFinished = true)
        val next = nextEpisode
        if (next != null) {
            switchToEpisode(next)
        } else if (exploreSlug != null && exploreEpisodeIndex + 1 < exploreEpisodeCount) {
            openExploreStream(exploreEpisodeIndex + 1)
        } else {
            showControls()
        }
    }

    /**
     * Remuxed segments run longer than the playlist says, so it still lists segments
     * after the movie is over and ExoPlayer never reports the end. See [RemuxBuffer].
     */
    private fun endRemuxAtItsDuration() {
        val exo = player ?: return
        if (session?.isRemux != true || pendingScrubTargetMs != null || !exo.playWhenReady) return
        if (exo.playbackState != Player.STATE_READY && exo.playbackState != Player.STATE_BUFFERING) return
        val durationMs = exo.duration
        if (durationMs <= 0 || exo.currentPosition < durationMs - REMUX_END_MARGIN_MS) return
        Log.i(TAG, "remux ended posMs=${exo.currentPosition} durMs=$durationMs")
        exo.pause()
        onMediaEnded()
    }

    private fun setupControls() {
        binding.trackRecycler.layoutManager = LinearLayoutManager(this)
        binding.trackRecycler.adapter = trackAdapter
        binding.trackRecycler.itemAnimator = null

        val density = resources.displayMetrics.density
        playerSeasonAdapter = PlayerSeasonAdapter { season ->
            if (drawerSeason != season) {
                drawerSeason = season
                renderEpisodesDrawerList(focusCurrent = false)
            }
        }
        binding.playerSeasonsRecycler.apply {
            setHorizontalSpacing((8 * density).toInt())
            windowAlignment = BaseGridView.WINDOW_ALIGN_LOW_EDGE
            windowAlignmentOffset = (36 * density).toInt()
            windowAlignmentOffsetPercent = BaseGridView.WINDOW_ALIGN_OFFSET_PERCENT_DISABLED
            itemAlignmentOffset = 0
            itemAlignmentOffsetPercent = 0f
            itemAnimator = null
            adapter = playerSeasonAdapter
        }

        playerEpisodeAdapter = PlayerEpisodeAdapter { ep ->
            if (ep.id == movieId) {
                closeTrackPicker()
            } else {
                val label = ep.episodeCode?.let { "$it · ${ep.name}" } ?: ep.name
                showToast("Chuyển sang $label")
                switchToEpisode(ep)
            }
        }
        binding.playerEpisodesRecycler.apply {
            setHorizontalSpacing((10 * density).toInt())
            windowAlignment = BaseGridView.WINDOW_ALIGN_BOTH_EDGE
            windowAlignmentOffset = 0
            windowAlignmentOffsetPercent = 50f
            itemAlignmentOffset = 0
            itemAlignmentOffsetPercent = 50f
            itemAnimator = null
            adapter = playerEpisodeAdapter
        }

        val controlIcons: List<Pair<View, () -> String>> = listOf(
            binding.playPauseBtn to {
                getString(if (player?.isPlaying == true) R.string.player_pause else R.string.player_play)
            },
            binding.rewindBtn to { getString(R.string.player_rewind_10) },
            binding.forwardBtn to { getString(R.string.player_forward_10) },
            binding.audioBtn to { getString(R.string.player_audio) },
            binding.subtitleBtn to { getString(R.string.player_subtitles) },
            binding.qualityBtn to { getString(R.string.player_quality) },
            binding.episodesBtn to { getString(R.string.player_episodes) },
            binding.prevEpBtn to { getString(R.string.action_prev_episode) },
            binding.nextEpBtn to { getString(R.string.action_next_episode) },
        )
        controlIcons.forEach { (view, labelProvider) ->
            TooltipCompat.setTooltipText(view, labelProvider())
            TvUi.applyFocusScale(view, scale = 1.07f) { hasFocus ->
                if (hasFocus) {
                    binding.focusedControlLabel.text = labelProvider()
                }
            }
        }
        binding.scrubRow.setOnFocusChangeListener { _, hasFocus ->
            binding.seekProgress.thumb = AppCompatResources.getDrawable(
                this,
                if (hasFocus) R.drawable.thumb_scrub_dot_focused else R.drawable.thumb_scrub_dot,
            )
            if (hasFocus) {
                binding.focusedControlLabel.text = getString(R.string.player_scrub_hint)
            }
        }
        listOf(
            binding.skipIntroBtn,
            binding.errorRetryBtn,
            binding.errorBackBtn,
        ).forEach { TvUi.applyFocusScale(it, scale = 1.045f) }

        updatePlayPauseIcon(isPlaying = true)

        seekPreview = SeekPreview(
            box = binding.seekPreview,
            image = binding.seekPreviewImage,
            time = binding.seekPreviewTime,
            bar = binding.seekProgress,
            barRow = binding.scrubRow,
            scope = lifecycleScope,
            urlFor = { secs, readyOnly ->
                val ready = if (readyOnly) "&ready=1" else ""
                if (exploreSlug != null || trailerUrl != null) {
                    null
                } else {
                    AureoleApp.from(this).api.resolveUrl("/api/movies/$movieId/preview?at=$secs$ready")
                }
            },
        )
        seekMarks = SeekMarksDrawable(5 * density)
        (binding.seekProgress.progressDrawable.mutate() as? LayerDrawable)?.addLayer(seekMarks)

        binding.playPauseBtn.setOnClickListener {
            togglePlayPause()
            scheduleHideControls()
        }
        binding.rewindBtn.setOnClickListener {
            jump(direction = -1)
            scheduleHideControls()
        }
        binding.forwardBtn.setOnClickListener {
            jump(direction = +1)
            scheduleHideControls()
        }
        binding.audioBtn.setOnClickListener { openTrackPicker(PickerKind.AUDIO) }
        binding.subtitleBtn.setOnClickListener { openTrackPicker(PickerKind.SUBTITLE) }
        binding.qualityBtn.setOnClickListener { openTrackPicker(PickerKind.QUALITY) }
        binding.episodesBtn.setOnClickListener { openTrackPicker(PickerKind.EPISODES) }

        binding.prevEpBtn.setOnClickListener {
            if (exploreSlug != null) {
                if (exploreEpisodeIndex > 0) openExploreStream(exploreEpisodeIndex - 1)
            } else {
                prevEpisode?.let(::switchToEpisode)
            }
        }
        binding.nextEpBtn.setOnClickListener {
            if (exploreSlug != null) {
                if (exploreEpisodeIndex + 1 < exploreEpisodeCount) openExploreStream(exploreEpisodeIndex + 1)
            } else {
                nextEpisode?.let(::switchToEpisode)
            }
        }

        binding.skipIntroBtn.setOnClickListener {
            val chapter = activeIntroChapter() ?: return@setOnClickListener
            seekAbsolute((chapter.endSecs * 1000.0).toLong())
            binding.skipIntroBtn.visibility = View.GONE
            showToast("Đã bỏ qua phần mở đầu")
        }

        binding.errorRetryBtn.setOnClickListener {
            binding.errorOverlay.visibility = View.GONE
            when {
                trailerUrl != null -> openTrailerStream(trailerUrl!!)
                exploreSlug != null -> openExploreStream(exploreEpisodeIndex)
                else -> openMedia(currentPositionSecs())
            }
        }
        binding.errorBackBtn.setOnClickListener { finish() }

        tickerJob = lifecycleScope.launch {
            while (isActive) {
                updateTimeUi()
                updateSkipIntro()
                endRemuxAtItsDuration()
                val now = System.currentTimeMillis()
                if (player?.isPlaying == true && now - lastSavedAtMs >= 15_000L) {
                    lastSavedAtMs = now
                    flushProgressAsync()
                }
                delay(500L)
            }
        }
    }

    private fun loadItemMetadata(id: String) {
        val snap = AureoleApp.from(this).libraryRepository.snapshot
        val item = snap?.itemById?.get(id)
        currentItem = item
        if (item != null) {
            binding.playerTitle.text = item.headline
            binding.playerSubtitle.text = if (item.episodeCode != null) {
                "${item.episodeCode} · ${item.name}"
            } else {
                listOfNotNull(item.year?.toString(), item.quality).joinToString(" · ")
            }
            val show = item.showKey?.let { snap.showByKey[it] }
            currentShow = show
            drawerSeason = item.season ?: show?.seasons?.firstOrNull() ?: 1
            showEpisodes = show?.episodes.orEmpty()
            prevEpisode = show?.let { LibraryBuilder.episodeBefore(it, item.id) }
            nextEpisode = show?.let { LibraryBuilder.episodeAfter(it, item.id) }
        } else {
            binding.playerTitle.text = getString(R.string.app_name)
            binding.playerSubtitle.text = ""
            currentShow = null
            showEpisodes = emptyList()
            prevEpisode = null
            nextEpisode = null
        }

        binding.episodesBtn.visibility = if (showEpisodes.size > 1) View.VISIBLE else View.GONE
        binding.prevEpBtn.visibility = if (prevEpisode != null) View.VISIBLE else View.GONE
        binding.nextEpBtn.visibility = if (nextEpisode != null) View.VISIBLE else View.GONE

        val saved = snap?.progressById?.get(id)
        activeAudioTrackId = saved?.audioTrack
        activeSubtitleTrackId = saved?.subtitleTrack
    }

    private fun switchToEpisode(ep: LibraryItem) {
        cancelScrub(resume = false)
        flushProgressAsync()
        stopServerSessionAsync(session?.sessionId)
        session = null
        movieId = ep.id
        forceH264Only = false
        closeTrackPicker()
        loadItemMetadata(ep.id)
        val p = AureoleApp.from(this).libraryRepository.snapshot?.progressById?.get(ep.id)
        val startSecs = if (p != null && !p.finished) p.resumeSecs else 0.0
        openMedia(startSecs)
    }

    private fun openTrailerStream(rawUrl: String) {
        openJob?.cancel()
        cancelStartupWatchdog()
        pendingScrubTargetMs = null
        lastLoadErrorMsg = null

        binding.playerTitle.text = exploreTitle.ifBlank { getString(R.string.app_name) }
        binding.playerSubtitle.text = exploreSubtitle.ifBlank { "Trailer" }
        binding.streamModeBadge.text = "Trailer"
        binding.audioBtn.visibility = View.GONE
        binding.subtitleBtn.visibility = View.GONE
        binding.qualityBtn.visibility = View.GONE
        binding.episodesBtn.visibility = View.GONE
        binding.prevEpBtn.visibility = View.GONE
        binding.nextEpBtn.visibility = View.GONE
        binding.loadingSpinner.visibility = View.VISIBLE
        binding.errorOverlay.visibility = View.GONE

        val app = AureoleApp.from(this)
        val resolved = app.api.resolveUrl(rawUrl)
        if (resolved == null) {
            hideSpinner()
            showError("Không mở được luồng phát trailer.")
            return
        }
        currentStreamUrl = resolved
        val exo = player ?: return
        armStartupWatchdog()
        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse(resolved))
            .setMimeType(MimeTypes.APPLICATION_M3U8)
            .build()
        exo.setMediaItem(mediaItem, 0L)
        exo.prepare()
        exo.playWhenReady = true
    }

    private fun openExploreStream(epIndex: Int) {
        val slug = exploreSlug ?: return
        openJob?.cancel()
        cancelStartupWatchdog()
        pendingScrubTargetMs = null
        lastLoadErrorMsg = null
        exploreEpisodeIndex = epIndex.coerceAtLeast(0)

        binding.playerTitle.text = exploreTitle.ifBlank { getString(R.string.app_name) }
        binding.playerSubtitle.text = exploreSubtitle
        binding.streamModeBadge.text = "Khám phá"
        binding.audioBtn.visibility = View.GONE
        binding.subtitleBtn.visibility = View.GONE
        binding.qualityBtn.visibility = View.GONE
        binding.episodesBtn.visibility = View.GONE
        binding.loadingSpinner.visibility = View.VISIBLE
        binding.errorOverlay.visibility = View.GONE

        val app = AureoleApp.from(this)
        openJob = lifecycleScope.launch {
            try {
                val res = app.api.exploreStream(slug, exploreEpisodeIndex)
                exploreEpisodeCount = res.episodeCount.coerceAtLeast(1)
                binding.playerTitle.text = res.name.ifBlank { exploreTitle }
                binding.playerSubtitle.text = listOfNotNull(
                    res.episodeLabel.takeIf { it.isNotBlank() },
                    res.serverName.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                binding.prevEpBtn.visibility = if (exploreEpisodeIndex > 0) View.VISIBLE else View.GONE
                binding.nextEpBtn.visibility = if (exploreEpisodeIndex + 1 < exploreEpisodeCount) View.VISIBLE else View.GONE

                val streamUrl = app.api.resolveUrl(res.url)
                if (streamUrl == null) {
                    showError("Nguồn Khám phá chưa có luồng phát cho tập này.")
                    return@launch
                }
                currentStreamUrl = streamUrl
                val exo = player ?: return@launch
                armStartupWatchdog()
                val mediaItem = MediaItem.Builder()
                    .setUri(Uri.parse(streamUrl))
                    .setMimeType(MimeTypes.APPLICATION_M3U8)
                    .build()
                exo.setMediaItem(mediaItem, 0L)
                exo.prepare()
                exo.playWhenReady = true
            } catch (e: Exception) {
                hideSpinner()
                showError(e.message ?: "Không mở được luồng phát Khám phá.")
            }
        }
    }

    private fun openMedia(startSecs: Double) {
        openJob?.cancel()
        cancelStartupWatchdog()
        pendingScrubTargetMs = null
        lastLoadErrorMsg = null
        lastRequestedStartSecs = startSecs.coerceAtLeast(0.0)
        binding.loadingSpinner.visibility = View.VISIBLE
        binding.errorOverlay.visibility = View.GONE

        val app = AureoleApp.from(this)
        val store = app.sessionStore
        val previousSessionId = session?.sessionId
        session = null

        openJob = lifecycleScope.launch {
            val t0 = SystemClock.elapsedRealtime()
            Log.i(TAG, "openMedia start movieId=$movieId startSecs=$lastRequestedStartSecs quality=${store.qualityPreset} h264Only=$forceH264Only")
            stopServerSessionAsync(previousSessionId)
            try {
                val quality = store.qualityPreset
                val bpsDeferred = async {
                    if (quality == "auto") {
                        withTimeoutOrNull(3_500L) { app.api.measureBandwidth() } ?: 8_000_000L
                    } else {
                        12_000_000L
                    }
                }
                val subsDeferred = async {
                    withTimeoutOrNull(4_000L) {
                        runCatching { app.api.listSubtitles(movieId) }.getOrDefault(emptyList())
                    } ?: emptyList()
                }

                val bps = bpsDeferred.await()
                Log.i(TAG, "measureBandwidth done bps=$bps elapsed=${SystemClock.elapsedRealtime() - t0}ms")

                val caps = DeviceCapabilities.detect(this@PlayerActivity, forceH264Only)
                val payload = StartSessionPayload(
                    movieId = movieId,
                    measuredBps = bps,
                    startSecs = lastRequestedStartSecs,
                    audioTrack = activeAudioTrackId,
                    qualityTier = if (quality == "auto") null else quality,
                    clientCapabilities = caps,
                )

                val created = try {
                    app.api.startSession(payload)
                } catch (e: Exception) {
                    Log.w(TAG, "startSession failed (audioTrack=${payload.audioTrack}): ${e.message}")
                    if (payload.audioTrack != null) {
                        activeAudioTrackId = null
                        app.api.startSession(payload.copy(audioTrack = null))
                    } else {
                        throw e
                    }
                }
                Log.i(
                    TAG,
                    "startSession ok id=${created.sessionId} direct=${created.isDirectPlay} remux=${created.isRemux} " +
                        "tier=${created.transcodeTier} elapsed=${SystemClock.elapsedRealtime() - t0}ms",
                )

                val allSubs = subsDeferred.await().filter { it.isText && !it.vttUrl.isNullOrBlank() }
                Log.i(TAG, "listSubtitles done count=${allSubs.size} elapsed=${SystemClock.elapsedRealtime() - t0}ms")

                session = created
                subtitles = allSubs
                activeAudioTrackId = created.audioTrack ?: resolvePreferredAudioTrack(created.audioTracks)
                activeSubtitleTrackId = resolveInitialSubtitleTrack(allSubs)

                updateStreamModeBadge(created)
                attachToExoPlayer(created, allSubs, lastRequestedStartSecs)
            } catch (e: Exception) {
                cancelStartupWatchdog()
                Log.e(TAG, "openMedia failed after ${SystemClock.elapsedRealtime() - t0}ms: ${e.message}", e)
                hideSpinner()
                showError(e.message ?: getString(R.string.state_error_generic))
            }
        }
    }

    private fun resolvePreferredAudioTrack(tracks: List<AudioTrackResponse>): Int? {
        if (tracks.isEmpty()) return null
        val pref = AureoleApp.from(this).sessionStore.preferredAudioLang
        if (!pref.isNullOrBlank()) {
            tracks.firstOrNull { LanguageLabels.matchesLanguage(it.language, pref) }?.let { return it.trackId }
        }
        return tracks.firstOrNull { it.isDefault }?.trackId ?: tracks.first().trackId
    }

    private fun resolveInitialSubtitleTrack(tracks: List<SubtitleTrackResponse>): Int? {
        if (tracks.isEmpty()) return null
        val store = AureoleApp.from(this).sessionStore

        activeSubtitleTrackId?.let { savedId ->
            tracks.firstOrNull { it.trackId == savedId }?.let { return it.trackId }
        }

        currentItem?.showKey?.let { key ->
            when (val showChoice = store.getShowSubtitleChoice(key)) {
                null -> Unit
                SessionStore.SUB_CHOICE_OFF -> return null
                else -> tracks.firstOrNull { LanguageLabels.matchesLanguage(it.language, showChoice) }
                    ?.let { return it.trackId }
            }
        }

        val prefLang = store.effectiveSubtitleLang ?: return null
        return tracks.firstOrNull { LanguageLabels.matchesLanguage(it.language, prefLang) }?.trackId
    }

    private fun attachToExoPlayer(
        sess: SessionResponse,
        subs: List<SubtitleTrackResponse>,
        startSecs: Double,
    ) {
        val exo = player ?: return
        val app = AureoleApp.from(this)
        // For HLS (Remux/Transcode), prefer master_playlist_url so ExoPlayer uses Aureole's
        // fast chunked HLS WebVTT subtitles instead of blocking video startup on full-file VTT extraction!
        val rawStreamUrl = if (sess.isDirectPlay && !sess.directUrl.isNullOrBlank()) {
            sess.directUrl
        } else {
            sess.masterPlaylistUrl ?: sess.playlistUrl ?: sess.directUrl
        }
        val streamUrl = app.api.resolveUrl(rawStreamUrl)
        if (streamUrl == null) {
            showError("Máy chủ không trả về địa chỉ phát video.")
            return
        }
        currentStreamUrl = streamUrl

        val mediaItemBuilder = MediaItem.Builder()
            .setUri(Uri.parse(streamUrl))

        if (sess.isDirectPlay) {
            val subConfigs = subs.mapNotNull { track ->
                val vtt = app.api.resolveUrl(track.vttUrl) ?: return@mapNotNull null
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(vtt))
                    .setId(subtitleTrackKey(track.trackId))
                    .setMimeType(MimeTypes.TEXT_VTT)
                    .setLanguage(track.language ?: "und")
                    .setLabel(LanguageLabels.formatSubtitleTrack(track))
                    .setSelectionFlags(if (track.trackId == activeSubtitleTrackId) C.SELECTION_FLAG_DEFAULT else 0)
                    .build()
            }
            mediaItemBuilder.setSubtitleConfigurations(subConfigs)
        } else {
            mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }

        // A remux playlist does not know where its keyframes are; see RemuxBuffer.
        exo.setSeekParameters(if (sess.isRemux) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC)

        subtitleSelectionApplied = false
        audioSelectionApplied = false

        val startMs = (startSecs.coerceAtLeast(0.0) * 1000.0).toLong()
        Log.i(TAG, "attachToExoPlayer url=$streamUrl direct=${sess.isDirectPlay} startMs=$startMs subs=${subs.size}")
        remuxSeekJob?.cancel()
        remuxBuffer.restartedAt(startMs)
        armStartupWatchdog()
        exo.setMediaItem(mediaItemBuilder.build(), startMs)
        exo.prepare()
        exo.playWhenReady = true
    }

    private fun armStartupWatchdog() {
        uiHandler.removeCallbacks(startupTimeoutRunnable)
        uiHandler.postDelayed(startupTimeoutRunnable, STARTUP_TIMEOUT_MS)
    }

    private fun cancelStartupWatchdog() {
        uiHandler.removeCallbacks(startupTimeoutRunnable)
    }

    private fun onStartupTimedOut() {
        val exo = player ?: return
        if (exo.playbackState == Player.STATE_READY) return
        Log.e(
            TAG,
            "Startup timed out after ${STARTUP_TIMEOUT_MS}ms state=${exo.playbackState} url=$currentStreamUrl lastLoadErr=$lastLoadErrorMsg",
        )
        if (exploreSlug == null && trailerUrl == null && startupRetryCount < 1) {
            startupRetryCount += 1
            forceH264Only = true
            showToast("Luồng phát phản hồi chậm, đang thử lại bằng H.264…", 3500L)
            openMedia(lastRequestedStartSecs)
            return
        }
        exo.stop()
        hideSpinner()
        val detail = lastLoadErrorMsg?.let { "\n($it)" }.orEmpty()
        showError("Quá thời gian chờ luồng phát từ máy chủ.$detail")
    }

    private fun applySubtitleTrackToExo() {
        val exo = player ?: return
        val wantedId = activeSubtitleTrackId
        val params = exo.trackSelectionParameters.buildUpon()
        if (wantedId == null) {
            params.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            params.clearOverridesOfType(C.TRACK_TYPE_TEXT)
            exo.trackSelectionParameters = params.build()
            subtitleSelectionApplied = true
            return
        }

        val targetKey = subtitleTrackKey(wantedId)
        val wantedTrack = subtitles.firstOrNull { it.trackId == wantedId }
        val groups = exo.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
        if (groups.isEmpty()) return

        fun select(group: Tracks.Group, idx: Int) {
            params.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            params.clearOverridesOfType(C.TRACK_TYPE_TEXT)
            params.addOverride(TrackSelectionOverride(group.mediaTrackGroup, idx))
            exo.trackSelectionParameters = params.build()
            subtitleSelectionApplied = true
        }

        // 1. Exact DirectPlay id match
        for (group in groups) {
            for (i in 0 until group.length) {
                if (group.getTrackFormat(i).id == targetKey) {
                    select(group, i)
                    return
                }
            }
        }
        // 2. Exact HLS master.m3u8 NAME / label match
        if (wantedTrack != null) {
            for (group in groups) {
                for (i in 0 until group.length) {
                    val fmt = group.getTrackFormat(i)
                    if (!fmt.label.isNullOrBlank() && fmt.label.equals(wantedTrack.label, ignoreCase = true)) {
                        select(group, i)
                        return
                    }
                }
            }
            // 3. Language match
            for (group in groups) {
                for (i in 0 until group.length) {
                    if (LanguageLabels.matchesLanguage(group.getTrackFormat(i).language, wantedTrack.language)) {
                        select(group, i)
                        return
                    }
                }
            }
        }
        // 4. Fallback: positional index in text tracks
        val wantedIndex = subtitles.indexOfFirst { it.trackId == wantedId }
        if (wantedIndex >= 0) {
            val flat = mutableListOf<Pair<Tracks.Group, Int>>()
            for (g in groups) {
                for (i in 0 until g.length) flat += g to i
            }
            flat.getOrNull(wantedIndex)?.let { (g, idx) -> select(g, idx) }
        }
    }

    private fun applyDirectPlayAudioTrackToExo(): Boolean {
        val exo = player ?: return false
        val sess = session ?: return false
        if (!sess.isDirectPlay) {
            audioSelectionApplied = true
            return true
        }
        val wantedTrackId = activeAudioTrackId ?: return true
        val trackIndexInList = sess.audioTracks.indexOfFirst { it.trackId == wantedTrackId }
        if (trackIndexInList < 0) return false

        val audioGroups = exo.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        if (audioGroups.isEmpty()) return false

        val flat = mutableListOf<Pair<Tracks.Group, Int>>()
        for (g in audioGroups) {
            for (i in 0 until g.length) flat += g to i
        }
        val matched = flat.getOrNull(trackIndexInList) ?: run {
            val wantedLang = sess.audioTracks[trackIndexInList].language
            flat.firstOrNull { (g, i) -> LanguageLabels.matchesLanguage(g.getTrackFormat(i).language, wantedLang) }
        } ?: return false

        if (!matched.first.isTrackSupported(matched.second)) return false

        val params = exo.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .addOverride(TrackSelectionOverride(matched.first.mediaTrackGroup, matched.second))
            .build()
        exo.trackSelectionParameters = params
        audioSelectionApplied = true
        return true
    }

    private fun switchAudioTrack(track: AudioTrackResponse) {
        val sess = session ?: return
        if (track.trackId == activeAudioTrackId) {
            closeTrackPicker()
            return
        }
        activeAudioTrackId = track.trackId
        audioSelectionApplied = false
        closeTrackPicker()

        val app = AureoleApp.from(this)
        if (!track.language.isNullOrBlank()) {
            app.sessionStore.preferredAudioLang = track.language
            lifecycleScope.launch {
                runCatching {
                    val updated = app.api.setPreferences(track.language, app.sessionStore.effectiveSubtitleLang)
                    app.libraryRepository.updateCachedUser(updated)
                }
            }
        }

        if (sess.isDirectPlay && applyDirectPlayAudioTrackToExo()) {
            showToast("Âm thanh: ${LanguageLabels.formatAudioTrack(track)}")
            flushProgressAsync()
            return
        }

        val posSecs = currentPositionSecs()
        binding.loadingSpinner.visibility = View.VISIBLE
        lifecycleScope.launch {
            try {
                val updated = app.api.switchAudio(sess.sessionId, track.trackId, posSecs)
                val merged = updated.copy(directUrl = updated.directUrl ?: sess.directUrl)
                session = merged
                activeAudioTrackId = merged.audioTrack ?: track.trackId
                updateStreamModeBadge(merged)
                attachToExoPlayer(merged, subtitles, posSecs)
                showToast("Âm thanh: ${LanguageLabels.formatAudioTrack(track)}")
            } catch (_: Exception) {
                openMedia(posSecs)
            }
        }
    }

    private fun selectSubtitleTrack(track: SubtitleTrackResponse?) {
        activeSubtitleTrackId = track?.trackId
        subtitleSelectionApplied = false
        applySubtitleTrackToExo()
        closeTrackPicker()

        val app = AureoleApp.from(this)
        val store = app.sessionStore
        currentItem?.showKey?.let { key ->
            store.saveShowSubtitleChoice(key, track?.language ?: SessionStore.SUB_CHOICE_OFF)
        }
        store.preferredSubtitleLang = track?.language
        lifecycleScope.launch {
            runCatching {
                val updated = app.api.setPreferences(store.preferredAudioLang, track?.language)
                app.libraryRepository.updateCachedUser(updated)
            }
        }

        val label = track?.let { LanguageLabels.formatSubtitleTrack(it) } ?: getString(R.string.player_sub_off)
        showToast("Phụ đề: $label")
        flushProgressAsync()
    }

    private fun selectQuality(preset: String) {
        val store = AureoleApp.from(this).sessionStore
        closeTrackPicker()
        if (store.qualityPreset == preset) return
        store.qualityPreset = preset
        forceH264Only = false
        openMedia(currentPositionSecs())
    }

    // ------------------------------------------------------------------ Track Picker UI

    private fun openTrackPicker(kind: PickerKind) {
        activePicker = kind
        uiHandler.removeCallbacks(hideControlsRunnable)

        if (kind == PickerKind.EPISODES) {
            TvUi.slideOutToEnd(binding.trackPanel, 100L)
            val show = currentShow ?: return
            drawerSeason = currentItem?.season ?: show.seasons.firstOrNull() ?: 1
            binding.episodesShowName.text = show.name
            TvUi.loadLogo(binding.episodesShowLogo, binding.episodesShowName, show.logoUrl)
            TvUi.slideInFromBottom(binding.episodesDrawer, 160L)
            renderEpisodesDrawerList(focusCurrent = true)
            return
        }

        TvUi.slideOutToBottom(binding.episodesDrawer, 100L)
        TvUi.slideInFromEnd(binding.trackPanel, 160L)
        binding.trackPanelEmpty.visibility = View.GONE

        val options: List<PickerOption> = when (kind) {
            PickerKind.AUDIO -> {
                binding.trackPanelTitle.text = getString(R.string.player_audio)
                val list = session?.audioTracks.orEmpty()
                if (list.isEmpty()) {
                    binding.trackPanelEmpty.text = getString(R.string.player_no_audio)
                    binding.trackPanelEmpty.visibility = View.VISIBLE
                }
                list.map { t ->
                    PickerOption(
                        id = t.trackId.toString(),
                        label = LanguageLabels.formatAudioTrack(t),
                        selected = t.trackId == activeAudioTrackId,
                    )
                }
            }
            PickerKind.SUBTITLE -> {
                binding.trackPanelTitle.text = getString(R.string.player_subtitles)
                if (subtitles.isEmpty()) {
                    binding.trackPanelEmpty.text = getString(R.string.player_no_subs)
                    binding.trackPanelEmpty.visibility = View.VISIBLE
                }
                val off = PickerOption(
                    id = "off",
                    label = getString(R.string.player_sub_off),
                    selected = activeSubtitleTrackId == null,
                )
                listOf(off) + subtitles.map { s ->
                    PickerOption(
                        id = s.trackId.toString(),
                        label = LanguageLabels.formatSubtitleTrack(s),
                        selected = s.trackId == activeSubtitleTrackId,
                    )
                }
            }
            PickerKind.QUALITY -> {
                binding.trackPanelTitle.text = getString(R.string.player_quality)
                val current = AureoleApp.from(this).sessionStore.qualityPreset
                listOf(
                    "auto" to getString(R.string.player_quality_auto),
                    "original" to getString(R.string.player_quality_original),
                    "1080p-8m" to getString(R.string.player_quality_1080p),
                    "720p-4m" to getString(R.string.player_quality_720p),
                    "480p-1.2m" to getString(R.string.player_quality_480p),
                ).map { (value, label) ->
                    PickerOption(id = value, label = label, selected = value == current)
                }
            }
            PickerKind.EPISODES -> emptyList()
        }

        trackAdapter.submit(options)
        binding.trackRecycler.post {
            val idx = options.indexOfFirst { it.selected }.coerceAtLeast(0)
            binding.trackRecycler.scrollToPosition(idx)
            binding.trackRecycler.findViewHolderForAdapterPosition(idx)?.itemView?.requestFocus()
                ?: binding.trackRecycler.requestFocus()
        }
    }

    private fun renderEpisodesDrawerList(focusCurrent: Boolean) {
        val show = currentShow ?: return
        val progressById = AureoleApp.from(this).libraryRepository.snapshot?.progressById.orEmpty()
        val seasons = show.seasons
        if (seasons.isNotEmpty()) {
            binding.playerSeasonsRecycler.visibility = View.VISIBLE
            playerSeasonAdapter.submit(seasons.map { it to (it == drawerSeason) })
        } else {
            binding.playerSeasonsRecycler.visibility = View.GONE
        }

        val eps = show.episodesForSeason(drawerSeason)
        binding.episodesCountBadge.text = getString(R.string.detail_episode_count, eps.size)
        playerEpisodeAdapter.submit(eps, movieId, progressById)
        val idx = eps.indexOfFirst { it.id == movieId }.coerceAtLeast(0)
        binding.playerEpisodesRecycler.post {
            binding.playerEpisodesRecycler.selectedPosition = idx
            if (focusCurrent) {
                binding.playerEpisodesRecycler.requestFocus()
            }
        }
    }

    private fun onPickerOptionSelected(option: PickerOption) {
        when (activePicker) {
            PickerKind.AUDIO -> {
                val trackId = option.id.toIntOrNull() ?: return
                val track = session?.audioTracks?.firstOrNull { it.trackId == trackId } ?: return
                switchAudioTrack(track)
            }
            PickerKind.SUBTITLE -> {
                if (option.id == "off") {
                    selectSubtitleTrack(null)
                } else {
                    val trackId = option.id.toIntOrNull() ?: return
                    val track = subtitles.firstOrNull { it.trackId == trackId } ?: return
                    selectSubtitleTrack(track)
                }
            }
            PickerKind.QUALITY -> selectQuality(option.id)
            PickerKind.EPISODES -> {
                val ep = showEpisodes.firstOrNull { it.id == option.id }
                if (ep != null && ep.id != movieId) {
                    showToast("Chuyển sang ${option.label}")
                    switchToEpisode(ep)
                } else {
                    closeTrackPicker()
                }
            }
            null -> closeTrackPicker()
        }
    }

    private fun closeTrackPicker() {
        val previous = activePicker
        activePicker = null
        TvUi.slideOutToEnd(binding.trackPanel, 130L)
        TvUi.slideOutToBottom(binding.episodesDrawer, 130L)
        when (previous) {
            PickerKind.AUDIO -> binding.audioBtn.requestFocus()
            PickerKind.SUBTITLE -> binding.subtitleBtn.requestFocus()
            PickerKind.QUALITY -> binding.qualityBtn.requestFocus()
            PickerKind.EPISODES -> binding.episodesBtn.requestFocus()
            null -> Unit
        }
        scheduleHideControls()
    }

    // ------------------------------------------------------------------ D-pad & Progressive Scrubbing

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && isChoosing && handleChoosingKey(event)) return true
        if (event.action == KeyEvent.ACTION_DOWN) {
            val scrubFocused = binding.scrubRow.hasFocus()
            when (event.keyCode) {
                KeyEvent.KEYCODE_BACK -> {
                    if (activePicker != null) {
                        closeTrackPicker()
                        return true
                    }
                    if (binding.controlsOverlay.visibility == View.VISIBLE) {
                        hideControls()
                        return true
                    }
                }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    togglePlayPause()
                    showControls()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY -> {
                    player?.play()
                    showControls()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    player?.pause()
                    showControls()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_STOP -> {
                    flushProgressAsync()
                    finish()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    pressSeek(direction = -1, isRepeat = event.repeatCount > 0)
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    pressSeek(direction = +1, isRepeat = event.repeatCount > 0)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (activePicker == null && (binding.controlsOverlay.visibility != View.VISIBLE || scrubFocused)) {
                        pressSeek(direction = -1, isRepeat = event.repeatCount > 0)
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (activePicker == null && (binding.controlsOverlay.visibility != View.VISIBLE || scrubFocused)) {
                        pressSeek(direction = +1, isRepeat = event.repeatCount > 0)
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER -> {
                    if (activePicker == null && binding.errorOverlay.visibility != View.VISIBLE) {
                        if (binding.controlsOverlay.visibility != View.VISIBLE) {
                            if (binding.skipIntroBtn.visibility == View.VISIBLE) {
                                binding.skipIntroBtn.performClick()
                            } else {
                                showControls()
                            }
                            return true
                        }
                        if (scrubFocused) {
                            if (event.repeatCount == 0) togglePlayPause()
                            return true
                        }
                    }
                }
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (activePicker == null &&
                        binding.controlsOverlay.visibility != View.VISIBLE &&
                        binding.errorOverlay.visibility != View.VISIBLE
                    ) {
                        showControls()
                        return true
                    }
                }
            }
            if (binding.controlsOverlay.visibility == View.VISIBLE && activePicker == null) {
                scheduleHideControls()
            }
        }
        if (event.action == KeyEvent.ACTION_UP && event.keyCode in SEEK_KEYS) {
            seekHold.release(SystemClock.uptimeMillis())
        }
        return super.dispatchKeyEvent(event)
    }

    private val isChoosing: Boolean get() = scrubNeedsOk && pendingScrubTargetMs != null

    /** Keys while a place is being chosen. Left and Right are handled as usual. */
    private fun handleChoosingKey(event: KeyEvent): Boolean {
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY -> if (event.repeatCount == 0) commitScrub()
            KeyEvent.KEYCODE_BACK -> cancelScrub(resume = true)
            KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN -> Unit
            else -> return false
        }
        return true
    }

    /** Moves the dot and its picture; the video waits, paused, until OK. See [SeekHold]. */
    private fun pressSeek(direction: Int, isRepeat: Boolean = false) {
        val exo = player ?: return
        if (binding.errorOverlay.visibility == View.VISIBLE) return
        if (!isChoosing) {
            // Still loading counts as playing: it was going to.
            resumeAfterScrub = exo.playWhenReady
            exo.pause()
            scrubNeedsOk = true
        }
        stepSeek(direction, isRepeat)
    }

    /** The 10 s buttons. Quick presses add up to one seek. */
    private fun jump(direction: Int) {
        if (isChoosing) return
        scrubNeedsOk = false
        stepSeek(direction, isRepeat = false)
        seekHold.release(SystemClock.uptimeMillis())
    }

    private fun stepSeek(direction: Int, isRepeat: Boolean) {
        moveScrub(seekHold.press(direction, isRepeat, SystemClock.uptimeMillis()))
        uiHandler.removeCallbacks(seekTickRunnable)
        uiHandler.postDelayed(seekTickRunnable, SEEK_TICK_MS)
    }

    private fun tickSeek() {
        val now = SystemClock.uptimeMillis()
        val move = seekHold.tick(player?.duration?.takeIf { it > 0 } ?: 0L, now)
        if (!seekHold.isActive) {
            val target = pendingScrubTargetMs ?: return
            if (scrubNeedsOk) seekPreview.restAt(target) else commitScrub()
            return
        }
        if (move != 0L) {
            moveScrub(move)
        }
        uiHandler.postDelayed(seekTickRunnable, SEEK_TICK_MS)
    }

    private fun moveScrub(deltaMs: Long) {
        val exo = player ?: return
        if (deltaMs == 0L) return
        val duration = exo.duration.takeIf { it > 0 } ?: 0L
        val base = pendingScrubTargetMs
            ?: exo.currentPosition.coerceAtLeast(0L).also { scrubOriginMs = it }
        // Holding on to the end must not skip to the next episode.
        val last = if (duration > 0L) maxOf(base, duration - END_GUARD_MS) else Long.MAX_VALUE
        val target = (base + deltaMs).coerceIn(0L, last)
        pendingScrubTargetMs = target

        showSeekBar()
        renderTimeUi(target, duration)
        if (scrubNeedsOk) {
            updateSkipIntro()
            binding.playerView.subtitleView?.visibility = View.INVISIBLE
            binding.focusedControlLabel.text = getString(R.string.player_scrub_confirm)
            seekPreview.moveTo(target)
        } else {
            val moved = target - scrubOriginMs
            val sign = if (moved < 0) "−" else "+"
            val distance = LanguageLabels.formatDuration(abs(moved) / 1000.0)
            showToast("$sign$distance   ${LanguageLabels.formatDuration(target / 1000.0)}", 1500L)
        }
    }

    /** Shows the bar at once and keeps it for as long as the seek goes on. */
    private fun showSeekBar() {
        uiHandler.removeCallbacks(hideControlsRunnable)
        val overlay = binding.controlsOverlay
        val wasHidden = overlay.visibility != View.VISIBLE
        overlay.animate().cancel()
        overlay.alpha = 1f
        overlay.visibility = View.VISIBLE
        liftSubtitles(true)
        if (wasHidden || scrubNeedsOk) binding.scrubRow.requestFocus()
    }

    /** Goes to the chosen place. The picture stays until the video is there. */
    private fun commitScrub() {
        val target = pendingScrubTargetMs ?: return
        val origin = scrubOriginMs
        val chosen = scrubNeedsOk
        stopScrub()
        if (chosen) binding.focusedControlLabel.text = getString(R.string.player_scrub_hint)
        // Held against the start or the end: the video has played on, do not pull it back.
        if (target != origin) seekAbsolute(target) else endScrubDisplay()
        if (chosen) player?.play()
        scheduleHideControls()
    }

    /** Leaves the video where it was. */
    private fun cancelScrub(resume: Boolean) {
        if (pendingScrubTargetMs == null) return
        val chosen = scrubNeedsOk
        stopScrub()
        endScrubDisplay()
        updateTimeUi()
        if (chosen) {
            binding.focusedControlLabel.text = getString(R.string.player_scrub_hint)
            if (resume && resumeAfterScrub) player?.play()
        }
        hideControls()
    }

    private fun stopScrub() {
        uiHandler.removeCallbacks(seekTickRunnable)
        seekHold.stop()
        pendingScrubTargetMs = null
        scrubNeedsOk = false
    }

    private fun endScrubDisplay() {
        seekPreview.hide()
        binding.playerView.subtitleView?.visibility = View.VISIBLE
    }

    /** Most seeks are quicker than this, and a spinner that only flashes is worse than none. */
    private fun showSpinnerSoon() {
        uiHandler.removeCallbacks(showSpinnerRunnable)
        uiHandler.postDelayed(showSpinnerRunnable, SPINNER_DELAY_MS)
    }

    private fun hideSpinner() {
        uiHandler.removeCallbacks(showSpinnerRunnable)
        binding.loadingSpinner.visibility = View.GONE
    }

    private fun togglePlayPause() {
        val exo = player ?: return
        if (exo.isPlaying) exo.pause() else exo.play()
    }

    private fun seekAbsolute(targetMs: Long) {
        val exo = player ?: return
        val remux = session?.takeIf { it.isRemux }
        if (remux != null) {
            seekRemux(exo, remux.sessionId, targetMs)
            return
        }
        // Do NOT race an async `seekSession(forceRestart=true)` call against `exo.seekTo`:
        // - Back-buffer (20s) + ExoPlayer forward buffer make short rewinds/skips 0ms instant.
        // - Aureole's `/hls/{session}/seg_N.m4s` automatically serves RAM cache hits (~65 segments)
        //   in <5ms and cleanly restarts FFmpeg once on a cache miss with zero `SeekSuperseded` drops.
        Log.i(TAG, "seekAbsolute targetMs=$targetMs curMs=${exo.currentPosition} bufMs=${exo.bufferedPosition}")
        exo.seekTo(targetMs)
        updateTimeUi()
    }

    /** Seeks by real sample times; see [RemuxBuffer] for why the playlist cannot be used. */
    private fun seekRemux(exo: ExoPlayer, sessionId: String, targetMs: Long) {
        val inBuffer = remuxBuffer.holds(targetMs, exo.currentPosition, exo.bufferedPosition)
        Log.i(TAG, "seekRemux targetMs=$targetMs curMs=${exo.currentPosition} bufMs=${exo.bufferedPosition} inBuffer=$inBuffer")
        if (inBuffer) {
            // On the exact start of a listed segment ExoPlayer would use the playlist after all.
            exo.seekTo(if (targetMs % 1_000L == 0L) targetMs + 1L else targetMs)
            updateTimeUi()
            return
        }

        // Stopped first, so no request for the old run reaches the server after the restart.
        remuxSeekJob?.cancel()
        cancelStartupWatchdog()
        exo.stop()
        exo.seekTo(targetMs)
        updateTimeUi()
        lastRequestedStartSecs = targetMs / 1000.0
        showSpinnerSoon()
        remuxSeekJob = lifecycleScope.launch {
            try {
                AureoleApp.from(this@PlayerActivity).api.seekSession(sessionId, targetMs / 1000.0)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "seekSession failed: ${e.message}")
                if (session?.sessionId == sessionId) openMedia(targetMs / 1000.0)
                return@launch
            }
            if (session?.sessionId != sessionId) return@launch
            remuxBuffer.restartedAt(targetMs)
            armStartupWatchdog()
            exo.prepare()
        }
    }

    private fun showControls() {
        TvUi.fadeIn(binding.controlsOverlay, 140L)
        liftSubtitles(true)
        updateTimeUi()
        if (binding.controlsOverlay.findFocus() == null) {
            binding.playPauseBtn.requestFocus()
        }
        scheduleHideControls()
    }

    private fun updatePlayPauseIcon(isPlaying: Boolean) {
        binding.playPauseBtn.setImageResource(
            if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
        )
        val label = getString(if (isPlaying) R.string.player_pause else R.string.player_play)
        binding.playPauseBtn.contentDescription = label
        TooltipCompat.setTooltipText(binding.playPauseBtn, label)
        if (binding.playPauseBtn.hasFocus()) {
            binding.focusedControlLabel.text = label
        }
    }

    private fun hideControls() {
        if (activePicker != null || pendingScrubTargetMs != null) return
        TvUi.fadeOut(binding.controlsOverlay, 130L)
        liftSubtitles(false)
    }

    /** Keeps subtitles above the seek bar while the controls are up. Moved as a whole, as cues can set their own line. */
    private fun liftSubtitles(lifted: Boolean) {
        val view = binding.playerView.subtitleView ?: return
        view.translationY = if (lifted) -view.height * SUBTITLE_LIFT else 0f
    }

    private fun scheduleHideControls() {
        uiHandler.removeCallbacks(hideControlsRunnable)
        if (player?.isPlaying == true && activePicker == null) {
            uiHandler.postDelayed(hideControlsRunnable, 5_000L)
        }
    }

    private fun updateTimeUi() {
        // While seeking, the bar shows the target and not where the video still is.
        if (pendingScrubTargetMs != null) return
        val exo = player ?: return
        val posMs = exo.currentPosition.coerceAtLeast(0L)
        val durMs = exo.duration.takeIf { it > 0 } ?: 0L
        renderTimeUi(posMs, durMs)
    }

    private fun renderTimeUi(posMs: Long, durMs: Long) {
        binding.positionText.text = LanguageLabels.formatDuration(posMs / 1000.0)
        binding.durationText.text = LanguageLabels.formatDuration(durMs / 1000.0)
        if (durMs > 0L) {
            seekMarks.show(session?.chapters.orEmpty(), durMs)
            binding.seekProgress.progress = ((posMs * 10_000L) / durMs).toInt().coerceIn(0, 10_000)
        }
    }

    private fun activeIntroChapter(): ChapterResponse? {
        val posSecs = currentPositionSecs()
        return session?.chapters.orEmpty().firstOrNull { ch ->
            ch.kind.equals("intro", ignoreCase = true) && posSecs >= ch.startSecs && posSecs < ch.endSecs - 1.0
        }
    }

    private fun updateSkipIntro() {
        val show = activeIntroChapter() != null && activePicker == null && !isChoosing && binding.errorOverlay.visibility != View.VISIBLE
        binding.skipIntroBtn.visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun updateStreamModeBadge(sess: SessionResponse) {
        val text = when {
            sess.isDirectPlay -> getString(R.string.player_direct_badge)
            sess.isRemux -> getString(R.string.player_remux_badge)
            else -> {
                val tier = sess.transcodeTier
                if (!tier.isNullOrBlank()) "${getString(R.string.player_hls_badge)} · $tier"
                else getString(R.string.player_hls_badge)
            }
        }
        binding.streamModeBadge.text = text
    }

    private fun showToast(message: String, durationMs: Long = 2400L) {
        binding.toastBadge.text = message
        if (binding.toastBadge.visibility == View.VISIBLE) {
            // Starting the fade again on every seek step would keep it half faded.
            binding.toastBadge.animate().cancel()
            binding.toastBadge.alpha = 1f
        } else {
            TvUi.fadeIn(binding.toastBadge, 110L)
        }
        uiHandler.removeCallbacks(hideToastRunnable)
        uiHandler.postDelayed(hideToastRunnable, durationMs)
    }

    private fun showError(message: String) {
        cancelScrub(resume = false)
        endScrubDisplay()
        binding.errorMessage.text = message
        binding.errorOverlay.visibility = View.VISIBLE
        binding.errorRetryBtn.requestFocus()
    }

    private fun currentPositionSecs(): Double =
        ((player?.currentPosition ?: 0L).coerceAtLeast(0L)) / 1000.0

    private fun flushProgressAsync(forceFinished: Boolean = false) {
        if (trailerUrl != null || exploreSlug != null || movieId.isBlank()) return
        val exo = player ?: return
        val durationSecs = (exo.duration.takeIf { it > 0 } ?: return) / 1000.0
        val posSecs = if (forceFinished) durationSecs else currentPositionSecs()
        if (posSecs < 2.0 && !forceFinished) return

        val app = AureoleApp.from(this)
        val id = movieId
        val report = ProgressReport(
            positionSecs = posSecs,
            durationSecs = durationSecs,
            audioTrack = activeAudioTrackId,
            subtitleTrack = activeSubtitleTrackId,
        )
        CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                val saved = app.api.saveProgress(id, report)
                app.libraryRepository.updateCachedProgress(saved)
            }
        }
    }

    private fun stopServerSessionAsync(sessionId: String?) {
        if (sessionId.isNullOrBlank()) return
        val app = AureoleApp.from(this)
        CoroutineScope(Dispatchers.IO).launch {
            app.api.stopSession(sessionId)
        }
    }

    private fun subtitleTrackKey(trackId: Int): String = "aureole-sub-$trackId"

    private class TrackOptionAdapter(
        private val onClick: (PickerOption) -> Unit,
    ) : RecyclerView.Adapter<TrackOptionAdapter.VH>() {

        private var items: List<PickerOption> = emptyList()

        fun submit(list: List<PickerOption>) {
            items = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val b = ItemTrackOptionBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            TvUi.applyFocusScale(b.root, scale = 1.025f)
            return VH(b)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val opt = items[position]
            holder.binding.optionLabel.text = opt.label
            holder.binding.optionCheck.visibility = if (opt.selected) View.VISIBLE else View.INVISIBLE
            holder.binding.root.isSelected = opt.selected
            holder.binding.root.setOnClickListener { onClick(opt) }
        }

        override fun getItemCount(): Int = items.size

        class VH(val binding: ItemTrackOptionBinding) : RecyclerView.ViewHolder(binding.root)
    }

    private class PlayerSeasonAdapter(
        private val onClick: (Int) -> Unit,
    ) : RecyclerView.Adapter<PlayerSeasonAdapter.VH>() {

        private var items: List<Pair<Int, Boolean>> = emptyList()

        fun submit(list: List<Pair<Int, Boolean>>) {
            items = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val b = ItemFilterChipBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            TvUi.applyFocusScale(b.root, scale = 1.05f)
            return VH(b)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val (season, selected) = items[position]
            val tv = holder.binding.root
            tv.text = tv.context.getString(R.string.detail_seasons, season)
            tv.isSelected = selected
            tv.setOnClickListener { onClick(season) }
        }

        override fun getItemCount(): Int = items.size

        class VH(val binding: ItemFilterChipBinding) : RecyclerView.ViewHolder(binding.root)
    }

    private class PlayerEpisodeAdapter(
        private val onClick: (LibraryItem) -> Unit,
    ) : RecyclerView.Adapter<PlayerEpisodeAdapter.VH>() {

        private var items: List<LibraryItem> = emptyList()
        private var currentId: String = ""
        private var progressById: Map<String, ProgressResponse> = emptyMap()

        fun submit(
            list: List<LibraryItem>,
            activeId: String,
            progress: Map<String, ProgressResponse>,
        ) {
            items = list
            currentId = activeId
            progressById = progress
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val b = ItemEpisodeCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            TvUi.clipRounded(b.stillClip, 8f)
            TvUi.applyFocusScale(b.root, scale = 1.05f)
            return VH(b)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val ep = items[position]
            val b = holder.binding
            val isCurrent = ep.id == currentId
            val p = progressById[ep.id]
            val finished = p?.finished == true

            b.codeBadge.text = ep.episodeCode ?: "Tập ${ep.episode ?: 1}"
            b.episodeTitle.text = ep.name
            b.episodeOverview.text = ep.overview?.takeIf { it.isNotBlank() } ?: " "

            if (ep.runtimeMins != null && ep.runtimeMins > 0) {
                b.durationBadge.text = b.root.context.getString(R.string.detail_minutes, ep.runtimeMins)
                b.durationBadge.visibility = View.VISIBLE
            } else {
                b.durationBadge.visibility = View.GONE
            }

            b.playingBadge.visibility = if (isCurrent) View.VISIBLE else View.GONE
            b.watchedBadge.visibility = if (!isCurrent && finished) View.VISIBLE else View.GONE

            if (p != null && p.durationSecs > 0.0 && (finished || p.positionSecs >= 10.0)) {
                b.episodeProgress.progress = if (finished) 100 else ((p.positionSecs / p.durationSecs) * 100).toInt().coerceIn(1, 100)
                b.episodeProgress.visibility = View.VISIBLE
            } else {
                b.episodeProgress.visibility = View.GONE
            }

            TvUi.loadArt(b.stillImage, ep.wideUrl, 400, 224)
            b.root.setOnClickListener { onClick(ep) }
        }

        override fun getItemCount(): Int = items.size

        class VH(val binding: ItemEpisodeCardBinding) : RecyclerView.ViewHolder(binding.root)
    }

    companion object {
        private const val SUBTITLE_LIFT = 0.25f
        private const val SEEK_TICK_MS = 50L
        private const val SPINNER_DELAY_MS = 800L
        private const val END_GUARD_MS = 10_000L
        private val SEEK_KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_MEDIA_REWIND,
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
        )

        private const val TAG = "AureolePlayer"
        private const val STARTUP_TIMEOUT_MS = 18_000L
        private const val EXTRA_MOVIE_ID = "movie_id"
        private const val REMUX_END_MARGIN_MS = 1_000L
        private const val EXTRA_START_SECS = "start_secs"
        private const val EXTRA_EXPLORE_SLUG = "explore_slug"
        private const val EXTRA_EXPLORE_EP_INDEX = "explore_ep_index"
        private const val EXTRA_EXPLORE_TITLE = "explore_title"
        private const val EXTRA_EXPLORE_SUBTITLE = "explore_subtitle"
        private const val EXTRA_TRAILER_URL = "trailer_url"

        fun createIntent(context: Context, movieId: String, startSecs: Double = 0.0): Intent =
            Intent(context, PlayerActivity::class.java)
                .putExtra(EXTRA_MOVIE_ID, movieId)
                .putExtra(EXTRA_START_SECS, startSecs)

        fun createExploreIntent(
            context: Context,
            slug: String,
            episodeIndex: Int = 0,
            title: String = "",
            subtitle: String = "",
        ): Intent = Intent(context, PlayerActivity::class.java)
            .putExtra(EXTRA_EXPLORE_SLUG, slug)
            .putExtra(EXTRA_EXPLORE_EP_INDEX, episodeIndex)
            .putExtra(EXTRA_EXPLORE_TITLE, title)
            .putExtra(EXTRA_EXPLORE_SUBTITLE, subtitle)

        fun createTrailerIntent(
            context: Context,
            hlsUrl: String,
            title: String = "",
        ): Intent = Intent(context, PlayerActivity::class.java)
            .putExtra(EXTRA_TRAILER_URL, hlsUrl)
            .putExtra(EXTRA_EXPLORE_TITLE, title)
            .putExtra(EXTRA_EXPLORE_SUBTITLE, "Trailer")
    }
}
