package app.dmusic

import android.content.Context
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/** Music keeps Media3 focus management. Speech needs a fresh pause-on-duck request
 * even if the player already held focus for the preceding music queue. */
internal class BookFocus(context: Context, private val player: ExoPlayer) : Player.Listener {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var speech = false
    private var request: AudioFocusRequest? = null
    private var interrupted: String? = null
    private val handler = Handler(player.applicationLooper)

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (interrupted != null) cancel()
        val book = mediaItem?.mediaId?.startsWith("b|") == true
        if (speech != book) {
            cancel()
            speech = book
            val type = if (book) C.AUDIO_CONTENT_TYPE_SPEECH else C.AUDIO_CONTENT_TYPE_MUSIC
            val attributes = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(type).build()
            player.setAudioAttributes(attributes, !book)
        }
        update()
    }

    override fun onPlaybackStateChanged(playbackState: Int) = update()
    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = update()

    private fun update() {
        if (!speech || player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
            cancel()
            return
        }
        if (!player.playWhenReady) {
            if (interrupted == null) cancel()
            return
        }
        if (interrupted != null) cancel()
        if (request != null) return
        val attrs = android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build()
        lateinit var current: AudioFocusRequest
        current = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener({ event ->
                // Discard callbacks queued by a previous chapter or session.
                if (request === current) changed(event)
            }, handler).build()
        request = current
        if (audio.requestAudioFocus(current) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            request = null
            player.pause()
        }
    }

    private fun changed(event: Int) {
        when (event) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> if (player.playWhenReady) {
                interrupted = player.currentMediaItem?.mediaId
                player.pause()
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                val id = interrupted
                interrupted = null
                if (id != null && id == player.currentMediaItem?.mediaId && speech) player.play()
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                cancel()
                player.pause()
            }
        }
    }

    fun cancelResume() {
        if (interrupted != null) cancel()
    }

    fun cancel() {
        interrupted = null
        val old = request
        request = null
        if (old != null) audio.abandonAudioFocusRequest(old)
    }
}
