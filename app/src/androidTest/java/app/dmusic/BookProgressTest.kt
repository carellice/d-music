package app.dmusic

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class BookProgressTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val key = "test-book"
    private fun main(action: () -> Unit) = instrumentation.runOnMainSync(action)
    private fun spot() = Prefs(context).spot(key)!!
    private fun await(what: String, condition: () -> Boolean) {
        repeat(200) {
            var ok = false
            main { ok = condition() }
            if (ok) return
            Thread.sleep(50)
        }
        fail("$what: ${Prefs(context).spot(key)}")
    }

    /** Solo il lettore, senza schermata: il punto si salva lo stesso. */
    @Test fun savesTheSpotWithoutTheScreen() {
        assumeTrue("Con un server collegato scriverebbe nel suo account", Server.get(context).config == null)
        val wav = File(context.cacheDir, "silence.wav")
        val n = 16000 * 2 * 60
        wav.writeBytes(ByteBuffer.allocate(n + 44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(n + 36).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(16000).putInt(32000)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(n).array())
        fun item(id: String) = MediaItem.Builder().setMediaId(id).setUri(Uri.fromFile(wav)).build()
        val book = listOf(item("b|1|$key"), item("b|2|$key"))
        val song = item("m|3|album")
        val saved = context.getSharedPreferences("dmusic", 0)
        val lastBook = saved.getString("lastBook", null)
        val scope = MainScope()
        lateinit var player: ExoPlayer
        main {
            player = ExoPlayer.Builder(context).build()
            player.addListener(BookProgress(context, player, scope))
        }
        fun playBook(chapter: Int, positionMs: Long) {
            main { player.setMediaItems(book, chapter, positionMs); player.prepare(); player.play() }
            await("Il libro non parte") { player.isPlaying }
        }
        try {
            playBook(1, 10_000)
            await("Non salva mentre suona") { spot().let { it.chapter == 1 && it.positionMs > 12_000 } }
            main { player.seekTo(30_000) }
            await("Non salva lo spostamento") { spot().positionMs >= 30_000 && player.isPlaying }

            Thread.sleep(1500)
            main { player.setMediaItem(song) }
            assertTrue("Passare alla musica perde il punto: ${spot()}", spot().chapter == 1 && spot().positionMs > 31_000)

            playBook(1, 40_000)
            Thread.sleep(1500)
            main { player.stop(); player.clearMediaItems() }
            assertTrue("Stop perde il punto: ${spot()}", spot().chapter == 1 && spot().positionMs > 41_000)

            // In pausa il punto può arrivare dal server: cambiare coda non lo deve riscrivere.
            playBook(0, 0)
            main { player.pause(); Prefs(context).saveSpot(key, 1, 5_000); player.setMediaItem(song) }
            assertEquals(Prefs.Spot(1, 5_000), spot())
        } finally {
            main { player.release(); scope.cancel() }
            saved.edit().remove("spot_$key").putString("lastBook", lastBook).commit()
            wav.delete()
        }
    }
}
