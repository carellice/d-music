package app.dmusic

import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class BookFocusTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private fun main(action: () -> Unit) = instrumentation.runOnMainSync(action)
    private fun await(condition: () -> Boolean) {
        repeat(120) {
            var ok = false
            main { ok = condition() }
            if (ok) return
            Thread.sleep(50)
        }
        fail("Playback did not reach the expected state")
    }

    @Test fun musicThenSpeechPausesAndResumesOnlyAfterTemporaryLoss() {
        val wav = File(context.cacheDir, "silence.wav")
        val n = 16000 * 2 * 30
        wav.writeBytes(ByteBuffer.allocate(n + 44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(n + 36).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(16000).putInt(32000)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(n).array())
        val manager = context.getSystemService(AudioManager::class.java)
        lateinit var player: ExoPlayer
        lateinit var focus: BookFocus
        fun load(id: String) = main {
            player.setMediaItem(MediaItem.Builder().setMediaId(id).setUri(android.net.Uri.fromFile(wav)).build())
            player.prepare()
            player.play()
        }
        main {
            player = ExoPlayer.Builder(context).setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, true).build()
            focus = BookFocus(context, player)
            player.addListener(focus)
        }
        try {
            load("m|song")
            await { player.isPlaying }
            load("b|chapter")
            await { player.isPlaying && player.audioAttributes.contentType == C.AUDIO_CONTENT_TYPE_SPEECH }
            for (loss in listOf(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT, AudioManager.AUDIOFOCUS_GAIN)) {
                val prompt = AudioFocusRequest.Builder(loss).setOnAudioFocusChangeListener { }.build()
                try {
                    assertEquals(AudioManager.AUDIOFOCUS_REQUEST_GRANTED, manager.requestAudioFocus(prompt))
                    await { !player.isPlaying }
                    // Wait for the renderer to acknowledge its final position after pause.
                    Thread.sleep(200)
                    var pausedAt = 0L
                    main { pausedAt = player.currentPosition }
                    Thread.sleep(300)
                    main { assertEquals(pausedAt, player.currentPosition) }
                } finally { manager.abandonAudioFocusRequest(prompt) }
                if (loss != AudioManager.AUDIOFOCUS_GAIN) await { player.isPlaying }
            }
            Thread.sleep(400)
            main { assertFalse(player.playWhenReady) }
            main { player.play() }
            await { player.isPlaying }
            val prompt = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setOnAudioFocusChangeListener { }.build()
            try {
                assertEquals(AudioManager.AUDIOFOCUS_REQUEST_GRANTED, manager.requestAudioFocus(prompt))
                await { !player.isPlaying }
                main { focus.cancelResume() }
            } finally { manager.abandonAudioFocusRequest(prompt) }
            Thread.sleep(400)
            main { assertFalse(player.playWhenReady) }
            load("m|other")
            await { player.isPlaying && player.audioAttributes.contentType == C.AUDIO_CONTENT_TYPE_MUSIC }
        } finally {
            main { focus.cancel(); player.release() }
            wav.delete()
        }
    }
}
