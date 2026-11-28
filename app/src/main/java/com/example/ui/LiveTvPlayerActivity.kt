package com.example.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.databinding.ActivityLiveTvPlayerBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class LiveTvPlayerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLiveTvPlayerBinding
    private var player: ExoPlayer? = null
    private var probeJob: Job? = null

    private var streamUrl: String = ""
    private var alternateUrls: List<String> = emptyList()
    private var channelName: String = ""
    private var fallbackWebUrl: String? = null
    private var channelUserAgent: String? = null
    private var channelReferrer: String? = null

    private val probeClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityLiveTvPlayerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, binding.root).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        channelName = intent.getStringExtra(EXTRA_CHANNEL_NAME).orEmpty()
        streamUrl = intent.getStringExtra(EXTRA_STREAM_URL).orEmpty()
        alternateUrls = intent.getStringArrayListExtra(EXTRA_ALTERNATE_URLS).orEmpty()
        fallbackWebUrl = intent.getStringExtra(EXTRA_FALLBACK_URL)
        channelUserAgent = intent.getStringExtra(EXTRA_USER_AGENT)
        channelReferrer = intent.getStringExtra(EXTRA_REFERRER)

        binding.tvPlayerChannelName.text = channelName

        TvFocusHelper.attachTvFocusAnimation(binding.btnPlayerRetry, scaleUp = 1.06f)
        TvFocusHelper.attachTvFocusAnimation(binding.btnPlayerFallback, scaleUp = 1.06f)

        binding.btnPlayerRetry.setOnClickListener {
            binding.layoutPlayerError.visibility = View.GONE
            binding.layoutPlayerBuffering.visibility = View.VISIBLE
            releasePlayer()
            startStreamResolution()
        }

        binding.btnPlayerFallback.setOnClickListener {
            val targetUrl = fallbackWebUrl
                ?: "https://www.youtube.com/results?search_query=${Uri.encode("$channelName live")}"
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
            } catch (_: Exception) {
            }
        }
    }

    override fun onStart() {
        super.onStart()
        startStreamResolution()
    }

    override fun onStop() {
        super.onStop()
        releasePlayer()
    }

    private fun startStreamResolution() {
        val candidates = (listOf(streamUrl) + alternateUrls)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()

        if (candidates.isEmpty()) {
            showPlayerError()
            return
        }

        binding.layoutPlayerBuffering.visibility = View.VISIBLE
        binding.layoutPlayerError.visibility = View.GONE

        probeJob?.cancel()
        probeJob = lifecycleScope.launch {
            val resolved = withContext(Dispatchers.IO) {
                resolveFirstPlayableStream(candidates)
            }
            if (resolved != null) {
                initializePlayer(resolved.url, resolved.userAgent, resolved.referrer)
            } else {
                showPlayerError()
            }
        }
    }

    private data class ResolvedStream(
        val url: String,
        val userAgent: String,
        val referrer: String?
    )

    private fun resolveFirstPlayableStream(candidates: List<String>): ResolvedStream? {
        val headerProfiles = buildList {
            if (!channelUserAgent.isNullOrBlank() || !channelReferrer.isNullOrBlank()) {
                add(
                    (channelUserAgent ?: BROWSER_USER_AGENT) to channelReferrer
                )
            }
            add(BROWSER_USER_AGENT to channelReferrer)
            add(BROWSER_USER_AGENT to null)
        }.distinct()

        for (candidate in candidates) {
            for ((ua, ref) in headerProfiles) {
                if (isStreamAccessible(candidate, ua, ref)) {
                    return ResolvedStream(candidate, ua, ref)
                }
            }
        }
        return null
    }

    private fun isStreamAccessible(url: String, userAgent: String, referrer: String?): Boolean {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept", "*/*")
        if (!referrer.isNullOrBlank()) {
            builder.header("Referer", referrer)
            originFromUrl(referrer)?.let { builder.header("Origin", it) }
        }
        return try {
            probeClient.newCall(builder.build()).execute().use { response ->
                response.isSuccessful
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun originFromUrl(rawUrl: String): String? {
        return try {
            val uri = Uri.parse(rawUrl)
            val scheme = uri.scheme ?: return null
            val host = uri.host ?: return null
            "$scheme://$host"
        } catch (_: Exception) {
            null
        }
    }

    @OptIn(UnstableApi::class)
    private fun initializePlayer(
        resolvedUrl: String,
        userAgent: String,
        referrer: String?
    ) {
        val headers = buildMap {
            put("Accept", "*/*")
            if (!referrer.isNullOrBlank()) {
                put("Referer", referrer)
                originFromUrl(referrer)?.let { put("Origin", it) }
            }
        }

        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(userAgent)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(12_000)
            .setReadTimeoutMs(15_000)
            .setDefaultRequestProperties(headers)

        val exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(this).setDataSourceFactory(httpDataSourceFactory)
            )
            .build()
        player = exo
        binding.playerView.player = exo

        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> {
                        binding.layoutPlayerBuffering.visibility = View.VISIBLE
                        binding.layoutPlayerError.visibility = View.GONE
                    }
                    Player.STATE_READY -> {
                        binding.layoutPlayerBuffering.visibility = View.GONE
                        binding.layoutPlayerError.visibility = View.GONE
                    }
                    else -> Unit
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                showPlayerError()
            }
        })

        val mediaBuilder = MediaItem.Builder().setUri(resolvedUrl)
        if (resolvedUrl.contains(".m3u8", ignoreCase = true)) {
            mediaBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        exo.setMediaItem(mediaBuilder.build())
        exo.prepare()
        exo.playWhenReady = true
    }

    private fun showPlayerError() {
        binding.layoutPlayerBuffering.visibility = View.GONE
        binding.layoutPlayerError.visibility = View.VISIBLE
        binding.btnPlayerFallback.requestFocus()
    }

    private fun releasePlayer() {
        probeJob?.cancel()
        probeJob = null
        binding.playerView.player = null
        player?.release()
        player = null
    }

    companion object {
        private const val EXTRA_CHANNEL_NAME = "extra_channel_name"
        private const val EXTRA_STREAM_URL = "extra_stream_url"
        private const val EXTRA_ALTERNATE_URLS = "extra_alternate_urls"
        private const val EXTRA_FALLBACK_URL = "extra_fallback_url"
        private const val EXTRA_USER_AGENT = "extra_user_agent"
        private const val EXTRA_REFERRER = "extra_referrer"

        private const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

        fun createIntent(
            context: Context,
            channelName: String,
            streamUrl: String,
            fallbackWebUrl: String?,
            userAgent: String? = null,
            referrer: String? = null,
            alternateUrls: List<String> = emptyList()
        ): Intent {
            return Intent(context, LiveTvPlayerActivity::class.java).apply {
                putExtra(EXTRA_CHANNEL_NAME, channelName)
                putExtra(EXTRA_STREAM_URL, streamUrl)
                putExtra(EXTRA_FALLBACK_URL, fallbackWebUrl)
                putExtra(EXTRA_USER_AGENT, userAgent)
                putExtra(EXTRA_REFERRER, referrer)
                putStringArrayListExtra(EXTRA_ALTERNATE_URLS, ArrayList(alternateUrls))
            }
        }
    }
}
