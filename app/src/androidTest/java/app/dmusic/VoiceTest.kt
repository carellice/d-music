package app.dmusic

import android.content.ComponentName
import android.content.ContentValues
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.net.Uri
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class VoiceTest {
    private var id = 0L
    private fun album(key: Long, title: String, artist: String, vararg songs: String) = Album(key.toString(), title, artist, songs.mapIndexed { i, s ->
        Track(++id, Uri.EMPTY, s, artist, title, key, 60_000, i + 1, "/Music/$title/$s.mp3")
    })

    private val albums = listOf(
        album(1, "Thriller", "Michael Jackson", "Thriller", "Beat It"),
        album(2, "Greatest Hits", "Queen", "Killer Queen", "Bohemian Rhapsody"),
        album(3, "Back in Black", "AC/DC", "Hells Bells"),
        album(4, "Emozioni", "Lucio Battisti", "La canzone del sole", "È dall'amore che nasce l'uomo"),
    )
    private val books = listOf(
        album(10, "Dune", "Frank Herbert", "Capitolo 1", "Capitolo 2"),
        album(11, "Il libro della giungla", "Rudyard Kipling", "Capitolo 1"),
    )
    private val library = Library(albums.flatMap { it.tracks }.sortedBy { it.title.lowercase() }, albums, books)
    private val playlists = listOf(Album("pl:Palestra", "Palestra", "1 brano", albums[2].tracks), Album("pl:Vuota", "Vuota", "0 brani", emptyList()))

    /** Quello che parte: «libro X», «a caso N brani» o il titolo del primo brano. */
    private fun said(query: String, lastBook: String? = "11"): String? = Voice.find(query, library, playlists, lastBook)?.let {
        it.book?.let { b -> "libro ${b.title}" } ?: if (it.shuffled) "a caso ${it.tracks.size}" else "${it.tracks[it.start].title} di ${it.tracks.size}"
    }

    @Test fun findsWhatWasSaid() {
        val expected = mapOf(
            "Thriller" to "Thriller di 7", // il brano, dentro tutta la musica
            "l'album Thriller" to "Thriller di 2",
            "metti Thriller di Michael Jackson su D Music" to "Thriller di 7",
            "queen" to "a caso 2", // l'artista, non «Killer Queen»
            "la musica dei Queen" to "a caso 2",
            "bohemian rhapsody queen" to "Bohemian Rhapsody di 7",
            "acdc" to "a caso 1",
            "la canzone del sole" to "La canzone del sole di 7",
            "e dall'amore che nasce l'uomo" to "È dall'amore che nasce l'uomo di 7",
            "la playlist palestra" to "Hells Bells di 1",
            "Dune" to "libro Dune",
            "metti l'audiolibro Dune su di music" to "libro Dune",
            "dune di frank herbert" to "libro Dune",
            "il libro della giungla" to "libro Il libro della giungla",
            "riprendi l'audiolibro" to "libro Il libro della giungla",
            "" to "a caso 7",
            "metti la musica su D Music" to "a caso 7",
            "la playlist vuota" to null,
            "Vasco Rossi" to null,
        )
        assertEquals(expected, expected.mapValues { said(it.key) })
        assertEquals("libro Dune", said("il mio audiolibro", lastBook = null))
        assertNull(Voice.find("", Library.Empty, emptyList(), null))
    }

    // ---------- Il giro completo, come lo fa l'assistente: collegarsi al servizio e mandare le parole ----------

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun insert(folder: String, title: String, seconds: Int): Uri {
        val n = 16000 * 2 * seconds
        val wav = ByteBuffer.allocate(n + 44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(n + 36).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(16000).putInt(32000)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(n).array()
        val uri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "$title.wav")
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/x-wav")
            put(MediaStore.Audio.Media.RELATIVE_PATH, folder)
        })!!
        context.contentResolver.openOutputStream(uri)!!.use { it.write(wav) }
        // La libreria scarta i file corti: prima Android deve leggerne la durata.
        await("$title non è indicizzato") {
            context.contentResolver.query(uri, arrayOf(MediaStore.Audio.Media.DURATION), null, null, null)!!.use { it.moveToFirst() && it.getLong(0) > 0 }
        }
        return uri
    }

    private fun await(what: String, condition: () -> Boolean) {
        repeat(200) {
            if (condition()) return
            Thread.sleep(50)
        }
        fail(what)
    }

    private fun connect(): MediaBrowser {
        val connected = CountDownLatch(1)
        lateinit var browser: MediaBrowser
        instrumentation.runOnMainSync {
            browser = MediaBrowser(context, ComponentName(context, PlaybackService::class.java), object : MediaBrowser.ConnectionCallback() {
                override fun onConnected() = connected.countDown()
            }, null)
            browser.connect()
        }
        assertTrue("Il servizio non accetta il collegamento", connected.await(30, TimeUnit.SECONDS))
        return browser
    }

    /** I titoli di una cartella, come li chiede Android Auto; null o vuoto se il servizio non li dà. */
    private fun children(browser: MediaBrowser, parent: String): List<MediaBrowser.MediaItem>? {
        val answer = CompletableFuture<List<MediaBrowser.MediaItem>?>()
        instrumentation.runOnMainSync {
            browser.subscribe(parent, object : MediaBrowser.SubscriptionCallback() {
                override fun onChildrenLoaded(parentId: String, children: MutableList<MediaBrowser.MediaItem>) { answer.complete(children) }
                override fun onError(parentId: String) { answer.complete(null) }
            })
        }
        return answer.get(10, TimeUnit.SECONDS)
    }

    @Test fun otherAppsDoNotSeeTheLibraryButAChosenBookPlays() {
        val file = insert("Audiobooks/Quokka", "Quokka uno", 30)
        val browser = connect()
        try {
            assertTrue(children(browser, browser.root).isNullOrEmpty())
            assertTrue(children(browser, "Book").isNullOrEmpty())
            val key = context.contentResolver.query(file, arrayOf(MediaStore.Audio.Media.ALBUM_ID), null, null, null)!!.use { it.moveToFirst(); it.getLong(0) }
            val controller = MediaController(context, browser.sessionToken)
            // Il libro da solo, ad app appena avviata: su Android 17 l'audio va chiesto con il servizio già in primo piano.
            controller.transportControls.playFromMediaId("Book/$key", null)
            await("Il libro scelto non parte") { controller.playbackState?.state == PlaybackState.STATE_PLAYING && controller.metadata?.description?.title == "Quokka uno" }
            controller.transportControls.stop()
        } finally {
            instrumentation.runOnMainSync { browser.disconnect() }
            context.contentResolver.delete(file, null, null)
        }
    }

    /** Serve la musica del telefono (nessun server collegato) e Android 10 o successivo. */
    @Test fun assistantStartsMusicAndBooksWithoutTheScreen() {
        val files = listOf(insert("Music/Zufolo", "Zufolo", 30), insert("Audiobooks/Quokka", "Quokka uno", 30), insert("Audiobooks/Quokka", "Quokka due", 30))
        val browser = connect()
        try {
            val controller = MediaController(context, browser.sessionToken)
            fun playing(title: String) = controller.playbackState?.state == PlaybackState.STATE_PLAYING &&
                controller.metadata?.description?.title?.toString() == title
            val key = context.contentResolver.query(files[1], arrayOf(MediaStore.Audio.Media.ALBUM_ID), null, null, null)!!.use { it.moveToFirst(); it.getLong(0).toString() }

            controller.transportControls.playFromSearch("zufolo", null)
            await("La musica non parte") { playing("Zufolo") }

            // Il libro riparte dal punto salvato e il servizio salva quello nuovo da solo.
            Prefs(context).saveSpot(key, 1, 10_000)
            controller.transportControls.playFromSearch("l'audiolibro quokka", null)
            await("Il libro non riparte dal secondo capitolo") { playing("Quokka uno") }
            assertTrue(controller.playbackState!!.position >= 10_000)
            Thread.sleep(1500)
            controller.transportControls.pause()
            await("Il punto non si salva") { Prefs(context).spot(key)!!.let { it.chapter == 1 && it.positionMs > 10_500 } }

            // Passare alla musica mentre il libro suona non perde il punto.
            controller.transportControls.play()
            await("Il libro non riprende") { playing("Quokka uno") }
            Thread.sleep(1500)
            controller.transportControls.playFromSearch("zufolo", null)
            await("La musica non torna") { playing("Zufolo") }
            assertTrue(Prefs(context).spot(key)!!.positionMs > 12_000)

            // Niente di simile: quello che suona continua.
            controller.transportControls.playFromSearch("xyzxyz", null)
            Thread.sleep(1500)
            assertTrue(playing("Zufolo"))

            // Anche Stop salva il punto.
            val before = Prefs(context).spot(key)!!.positionMs
            controller.transportControls.playFromSearch("riprendi l'audiolibro", null)
            await("L'ultimo libro non riprende") { playing("Quokka uno") }
            Thread.sleep(1500)
            controller.transportControls.stop()
            await("Stop perde il punto") { Prefs(context).spot(key)!!.let { it.chapter == 1 && it.positionMs > before + 1000 } }
        } finally {
            instrumentation.runOnMainSync { browser.disconnect() }
            files.forEach { context.contentResolver.delete(it, null, null) }
        }
    }
}
