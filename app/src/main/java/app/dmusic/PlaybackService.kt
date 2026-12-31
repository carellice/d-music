package app.dmusic

import android.app.PendingIntent
import android.content.Intent
import android.media.audiofx.LoudnessEnhancer
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlin.math.log10
import kotlin.math.roundToInt

internal val MediaItem.isBook: Boolean get() = mediaId.startsWith("b|")
internal val MediaItem.albumKey: String? get() = mediaId.split('|').getOrNull(2)

/** Il lettore vive qui: continua a suonare con lo schermo spento, con notifica e comandi delle cuffie. */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var bookFocus: BookFocus? = null
    private var bookProgress: BookProgress? = null
    private val scope = MainScope()
    // ExoPlayer also pauses on unplug. Cancel any pending narration restart
    // when the player was already paused for a navigation prompt.
    private val unplug = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context, intent: Intent) {
            if (intent.action == android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY) bookFocus?.cancelResume()
        }
    }
    /** Audio boost degli audiolibri: alza il volume oltre il 100% sulla sessione audio del lettore. */
    private var enhancer: LoudnessEnhancer? = null

    @androidx.annotation.OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        // In modalità server i brani arrivano dal server D Music, con il cookie dell'account.
        val server = Server.get(this)
        val http = ResolvingDataSource.Factory(DefaultHttpDataSource.Factory()) { spec ->
            spec.withAdditionalHeaders(server.headersFor(spec.uri))
        }
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(this, http)))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        val audioSession = Util.generateAudioSessionIdV21(this)
        player.audioSessionId = audioSession
        enhancer = runCatching { LoudnessEnhancer(audioSession) }.getOrNull()
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val focus = BookFocus(this, player)
        bookFocus = focus
        player.addListener(focus)
        val progress = BookProgress(this, player, scope)
        bookProgress = progress
        player.addListener(progress)
        androidx.core.content.ContextCompat.registerReceiver(
            this, unplug, android.content.IntentFilter(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        session = MediaSession.Builder(this, QueuePlayer(player, focus))
            .setSessionActivity(open)
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo) =
                    MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(BOOST).build())
                        .build()

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle,
                ): ListenableFuture<SessionResult> {
                    if (customCommand.customAction != BOOST.customAction) return super.onCustomCommand(session, controller, customCommand, args)
                    val gain = args.getFloat(GAIN, 1f).coerceIn(1f, 2f)
                    enhancer?.run {
                        setTargetGain((2000 * log10(gain)).roundToInt()) // millibel: 150% ≈ +3,5 dB, 200% ≈ +6 dB
                        enabled = gain > 1f
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }

                // L'indirizzo del file non attraversa il controller: viaggia in requestMetadata e si rimette qui.
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>,
                ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(
                    mediaItems.map { it.buildUpon().setUri(it.requestMetadata.mediaUri).build() }.toMutableList(),
                )
            })
            .build()
    }

    /**
     * Con il casuale attivo ExoPlayer mette i brani aggiunti in un punto a caso del giro.
     * Qui invece «Riproduci dopo» (subito dopo il brano attuale) suona davvero dopo, e «Aggiungi in coda» alla fine.
     */
    @androidx.annotation.OptIn(UnstableApi::class)
    private class QueuePlayer(private val exo: ExoPlayer, private val focus: BookFocus) : ForwardingPlayer(exo) {
        override fun pause() { focus.cancel(); super.pause() }
        override fun setPlayWhenReady(playWhenReady: Boolean) {
            if (!playWhenReady) focus.cancel()
            super.setPlayWhenReady(playWhenReady)
        }
        override fun stop() { focus.cancel(); super.stop() }
        override fun release() { focus.cancel(); super.release() }

        override fun addMediaItem(index: Int, mediaItem: MediaItem) = addMediaItems(index, listOf(mediaItem))

        override fun addMediaItems(index: Int, mediaItems: List<MediaItem>) {
            val current = exo.currentMediaItemIndex
            val next = index == current + 1
            super.addMediaItems(index, mediaItems)
            if (!exo.shuffleModeEnabled || exo.mediaItemCount == mediaItems.size) return
            val t = exo.currentTimeline
            val order = mutableListOf<Int>()
            var i = t.getFirstWindowIndex(true)
            while (i != C.INDEX_UNSET) {
                order += i
                i = t.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true)
            }
            val added = (index until index + mediaItems.size).toList()
            order.removeAll(added)
            val playing = exo.currentMediaItemIndex
            order.addAll(if (next) order.indexOf(playing) + 1 else order.size, added)
            exo.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order.toIntArray(), System.nanoTime()))
        }
    }

    companion object {
        /** Comando dell'app: argomento [GAIN] da 1 (100%) a 2 (200%). */
        val BOOST = SessionCommand("app.dmusic.BOOST", Bundle.EMPTY)
        const val GAIN = "gain"
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        unregisterReceiver(unplug)
        bookFocus = null
        bookProgress?.close()
        bookProgress = null
        scope.cancel()
        enhancer?.release()
        enhancer = null
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}
