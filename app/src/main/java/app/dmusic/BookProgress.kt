package app.dmusic

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Salva il punto degli audiolibri. Sta nel servizio perché un libro continua a suonare anche quando Android chiude la schermata.
 * In pausa non riscrive: il punto può essere arrivato nel frattempo dal server.
 */
internal class BookProgress(private val context: Context, private val player: ExoPlayer, private val scope: CoroutineScope) : Player.Listener {
    private val server = Server.get(context)
    /** Attivo solo mentre suona. */
    private var ticker: Job? = null
    private var lastSend = 0L

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        ticker?.cancel()
        ticker = null
        if (!isPlaying) return save()
        ticker = scope.launch {
            while (true) {
                delay(4000)
                save(send = false)
            }
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = save()

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK) save()
        // Coda sostituita mentre suonava: il punto del libro di prima è solo qui.
        else if (reason == Player.DISCONTINUITY_REASON_REMOVE && ticker != null) save(oldPosition.mediaItem, oldPosition.mediaItemIndex, oldPosition.positionMs)
    }

    /** Prima di rilasciare il lettore, che non avvisa più. */
    fun close() {
        if (ticker != null) save()
    }

    /** [send]: subito anche al server; altrimenti al massimo ogni 15 secondi. */
    private fun save(item: MediaItem? = player.currentMediaItem, chapter: Int = player.currentMediaItemIndex, positionMs: Long = player.currentPosition, send: Boolean = true) {
        if (item?.isBook != true) return
        Prefs.of(context).saveSpot(item.albumKey ?: return, chapter, positionMs)
        val now = SystemClock.elapsedRealtime()
        if (server.config != null && (send || now - lastSend > 15_000)) {
            lastSend = now
            scope.launch { runCatching { server.flush() } }
        }
    }
}
