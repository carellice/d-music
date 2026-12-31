package app.dmusic

import app.dmusic.Voice.Kind.*
import java.text.Normalizer

/** Una richiesta tradotta in qualcosa da suonare: un libro (dal punto salvato) o dei brani, da [start] o a caso. */
class VoicePick(val tracks: List<Track>, val start: Int = 0, val shuffled: Boolean = false, val book: Album? = null)

/** Trova nella libreria quello che l'assistente ha capito: «thriller michael jackson», «l'audiolibro dune». */
object Voice {
    /** In quest'ordine: a parità di somiglianza vince il primo. */
    enum class Kind(val label: String) { Playlist("Playlist"), Book("Audiolibri"), Artist("Artisti"), Song("Brani"), Album("Album") }

    private val music = setOf(Playlist, Artist, Song, Album)
    /** Parole che dicono cosa cercare. */
    private val hints: Map<String, Set<Kind>> = mapOf(
        "audiolibro audiolibri libro libri audiobook audiobooks book books" to setOf(Book),
        "playlist" to setOf(Playlist),
        "artista cantante gruppo artist band" to setOf(Artist),
        "canzone brano song track" to setOf(Song),
        "album disco" to setOf(Album),
        "musica music canzoni brani songs" to music,
    ).flatMap { (words, kinds) -> words.split(' ').map { it to kinds } }.toMap()
    private val fillers = ("il lo la i gli le l un uno una di d del dello della dell dei degli delle da su con per a al the of by to on with my " +
        "mio mia miei mie ultimo ultima last qualcosa tutto tutta metti mettimi riproduci suona ascolta ascoltare fai fammi partire avvia " +
        "leggi leggimi riprendi continua play listen start resume").split(' ').toSet()
    private val accents = Regex("\\p{M}+")
    private val notWord = Regex("[^\\p{L}\\p{N}]+")
    /** Il nome dell'app in fondo alla frase, anche trascritto «di music». */
    private val appName = Regex("\\bdi? ?music$")

    private fun plain(text: String) = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(accents, "").replace(notWord, " ").trim()

    /** Le parole che contano; tutte, se il titolo è fatto solo di articoli e simili. */
    private fun words(text: String): Set<String> {
        val all = plain(text).split(' ').filter { it.isNotEmpty() }
        return all.filter { it !in fillers }.ifEmpty { all }.toSet()
    }

    fun groups(kind: Kind, library: Library, playlists: List<Album>): List<Album> = when (kind) {
        Playlist -> playlists.filter { it.tracks.isNotEmpty() }
        Book -> library.books
        Artist -> library.artists
        Album -> library.albums
        Song -> emptyList()
    }

    fun open(kind: Kind, group: Album) =
        if (kind == Book) VoicePick(group.tracks, book = group) else VoicePick(group.tracks, shuffled = kind == Artist)

    private class Candidate(val kind: Kind, val title: Set<String>, val all: Set<String>, val pick: () -> VoicePick)
    private class Match(val said: Float, val title: Float, val candidate: Candidate)

    private fun match(said: Set<String>, c: Candidate): Match =
        // «acdc» e «AC/DC» sono la stessa cosa.
        if (said.joinToString("") == c.title.joinToString("")) Match(1f, 1f, c)
        else Match(said.count { it in c.all } / said.size.toFloat(), said.count { it in c.title } / c.title.size.coerceAtLeast(1).toFloat(), c)

    /** Null se nella libreria non c'è niente che somigli alla richiesta. */
    fun find(query: String, library: Library, playlists: List<Album>, lastBook: String?): VoicePick? {
        val said = plain(query).replace(appName, "").split(' ').filter { it.isNotEmpty() && it !in fillers }.toSet()
        if (hints.keys.containsAll(said)) {
            // Nessun titolo: «riprendi l'audiolibro» o «metti la musica».
            if (said.none { Book in hints.getValue(it) }) return library.songs.takeIf { it.isNotEmpty() }?.let { VoicePick(it, shuffled = true) }
            return (library.books.firstOrNull { it.key == lastBook } ?: library.books.firstOrNull())?.let { open(Book, it) }
        }
        val candidates = Kind.entries.flatMap { kind ->
            groups(kind, library, playlists).map { g ->
                val title = words(g.title)
                // Negli artisti e nelle playlist il sottotitolo è il numero di brani.
                Candidate(kind, title, if (g.isAlbum) title + words(g.artist) else title) { open(kind, g) }
            }
        } + library.songs.mapIndexed { i, t ->
            val title = words(t.title)
            Candidate(Song, title, title + words(t.artist) + words(t.album)) { VoicePick(library.songs, i) }
        }
        // «Libro» può indicare un audiolibro o stare nel titolo: si prova in tutti e due i modi.
        val readings = listOf(said to Kind.entries.toSet()) + said.filter { it in hints }.map { (said - it) to hints.getValue(it) }
        return readings.flatMap { (words, kinds) -> candidates.filter { it.kind in kinds }.map { match(words, it) } }
            .filter { it.said >= 0.6f }
            .maxWithOrNull(compareBy({ it.said }, { it.title }, { -it.candidate.kind.ordinal }))
            ?.candidate?.pick?.invoke()
    }
}
