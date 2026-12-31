package app.dmusic

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Track(
    val id: Long,
    val uri: Uri,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val number: Int,
    val path: String,
)

/**
 * Un album di musica o un audiolibro: i brani sono i capitoli, in ordine. Una cartella ha anche le sue sottocartelle
 * ([folders]): i loro brani sono in [tracks], dopo quelli che stanno direttamente nella cartella ([own]).
 */
data class Album(val key: String, val title: String, val artist: String, val tracks: List<Track>, val folders: List<Album> = emptyList()) {
    val own: List<Track> get() = tracks.dropLast(folders.sumOf { it.tracks.size })
    fun withSubfolders(): List<Album> = listOf(this) + folders.flatMap { it.withSubfolders() }
    val durationMs: Long get() = tracks.sumOf { it.durationMs }
    val cover: Track? get() = tracks.firstOrNull()
    /** Un album vero (chiave = id dell'album): solo questi si spostano tra musica e audiolibri o si salvano offline. */
    val isAlbum: Boolean get() = key.toLongOrNull() != null
}

class Library(val songs: List<Track>, val albums: List<Album>, val books: List<Album>) {
    val byId: Map<Long, Track> = (songs + books.flatMap { it.tracks }).associateBy { it.id }

    /** I brani di ogni artista, album per album. Sottotitolo: quanti brani. */
    val artists: List<Album> by lazy {
        songs.groupBy { it.artist }.map { (name, list) ->
            Album("artist:$name", name, "${list.size} ${if (list.size == 1) "brano" else "brani"}", list.sortedWith(compareBy<Track> { it.album.lowercase() }.thenBy { it.number }.thenBy { naturalKey(it.path) }))
        }.sortedBy { it.title.lowercase() }
    }

    /** Le cartelle principali del telefono (o del server), con dentro le loro sottocartelle. */
    val folders: List<Album> by lazy {
        var top = songs.groupBy { volume.find(it.path)?.value.orEmpty() }.flatMap { (root, list) ->
            val f = folder(root, list)
            if (f.own.isEmpty()) f.folders else f.folders + Album(f.key, "Senza cartella", "/", f.own)
        }
        // Se è tutto in «Music», le cartelle principali sono quelle che ci stanno dentro.
        while (top.size == 1 && top[0].own.isEmpty()) top = top[0].folders
        top.sortedBy { naturalKey(it.title) }
    }

    /** La cartella [dir], dove [list] sono tutti i brani che contiene a ogni livello. Sottotitolo: la cartella sopra. */
    private fun folder(dir: String, list: List<Track>): Album {
        val (own, deeper) = list.partition { it.path.lastIndexOf('/') <= dir.length }
        val folders = deeper.groupBy { it.path.substring(0, it.path.indexOf('/', dir.length + 1)) }.map { (d, l) -> folder(d, l) }.sortedBy { naturalKey(it.title) }
        val above = "${dir.substringBeforeLast('/')}/".removePrefix("/storage/emulated/0/").trimEnd('/').ifEmpty { "/" }
        return Album("folder:$dir", dir.substringAfterLast('/'), above, own.sortedBy { naturalKey(it.path) } + folders.flatMap { it.tracks }, folders)
    }

    companion object {
        val Empty = Library(emptyList(), emptyList(), emptyList())
        /** La memoria del telefono e le schede SD: le cartelle principali stanno lì dentro. */
        private val volume = Regex("^/storage/(emulated/\\d+|[0-9A-F]{4}-[0-9A-F]{4})(?=/)")
    }
}

object LibraryLoader {
    private val bookPath = Regex("audio ?books?|audiolibr|h[öo]rb[üu]ch|livres? audio", RegexOption.IGNORE_CASE)
    private val skipPath = Regex("/(whatsapp|telegram|recordings|call|voice ?recorder|registrazioni)/", RegexOption.IGNORE_CASE)

    @Suppress("DEPRECATION")
    suspend fun load(context: Context, prefs: Prefs): Library = withContext(Dispatchers.IO) {
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val q = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val cols = buildList {
            add(MediaStore.Audio.Media._ID); add(MediaStore.Audio.Media.TITLE); add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM); add(MediaStore.Audio.Media.ALBUM_ID); add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.TRACK); add(MediaStore.Audio.Media.DATA)
            if (q) add(MediaStore.Audio.Media.IS_AUDIOBOOK)
        }.toTypedArray()
        val where = "${MediaStore.Audio.Media.IS_RINGTONE} = 0 AND ${MediaStore.Audio.Media.IS_NOTIFICATION} = 0 AND " +
            "${MediaStore.Audio.Media.IS_ALARM} = 0 AND ${MediaStore.Audio.Media.DURATION} >= 20000"
        val music = mutableListOf<Track>()
        val books = mutableListOf<Track>()
        context.contentResolver.query(collection, cols, where, null, null)?.use { c ->
            val iId = c.getColumnIndexOrThrow(cols[0]); val iTitle = c.getColumnIndexOrThrow(cols[1])
            val iArtist = c.getColumnIndexOrThrow(cols[2]); val iAlbum = c.getColumnIndexOrThrow(cols[3])
            val iAlbumId = c.getColumnIndexOrThrow(cols[4]); val iDur = c.getColumnIndexOrThrow(cols[5])
            val iTrack = c.getColumnIndexOrThrow(cols[6]); val iData = c.getColumnIndexOrThrow(cols[7])
            val iBook = if (q) c.getColumnIndexOrThrow(cols[8]) else -1
            while (c.moveToNext()) {
                val path = c.getString(iData).orEmpty()
                if (skipPath.containsMatchIn(path)) continue
                val id = c.getLong(iId)
                val folder = File(path).parentFile?.name.orEmpty()
                val album = c.getString(iAlbum).orEmpty().takeUnless { it.isBlank() || it == "<unknown>" } ?: folder.ifBlank { "Sconosciuto" }
                val track = Track(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    title = c.getString(iTitle).orEmpty().ifBlank { File(path).nameWithoutExtension },
                    artist = c.getString(iArtist).orEmpty().takeUnless { it.isBlank() || it == "<unknown>" } ?: "Artista sconosciuto",
                    album = album,
                    albumId = c.getLong(iAlbumId),
                    durationMs = c.getLong(iDur),
                    number = c.getInt(iTrack) % 1000,
                    path = path,
                )
                val key = track.albumId.toString()
                val auto = (iBook >= 0 && c.getInt(iBook) != 0) || bookPath.containsMatchIn(path) || path.endsWith(".m4b", true)
                val isBook = key !in prefs.asMusic && (auto || key in prefs.asBook)
                if (isBook) books += track else music += track
            }
        }
        build(music, books)
    }

    /** La libreria dell'account sul server: stesse regole di quella del telefono. */
    fun fromServer(tracks: JSONArray, prefs: Prefs, server: Server): Library {
        val music = mutableListOf<Track>()
        val books = mutableListOf<Track>()
        for (i in 0 until tracks.length()) {
            val o = tracks.getJSONObject(i)
            val path = o.getString("path")
            if (o.getLong("durationMs") < 20000 || skipPath.containsMatchIn(path)) continue
            val id = o.getLong("id")
            val track = Track(
                id = id,
                uri = server.streamUri(id),
                title = o.getString("title"),
                artist = o.getString("artist"),
                album = o.getString("album"),
                albumId = o.getLong("albumId"),
                durationMs = o.getLong("durationMs"),
                number = o.getInt("number"),
                path = path,
            )
            val key = track.albumId.toString()
            val isBook = key !in prefs.asMusic && (o.optBoolean("auto") || key in prefs.asBook)
            if (isBook) books += track else music += track
        }
        return build(music, books)
    }

    private fun build(music: List<Track>, books: List<Track>): Library {
        val songs = music.sortedBy { it.title.lowercase() }
        return Library(
            songs = songs,
            albums = group(music).sortedBy { it.title.lowercase() },
            books = group(books).sortedBy { it.title.lowercase() },
        )
    }

    private fun group(tracks: List<Track>): List<Album> = tracks.groupBy { it.albumId }.map { (id, list) ->
        val sorted = list.sortedWith(compareBy<Track> { it.number }.thenBy { naturalKey(it.path) })
        val artist = sorted.groupingBy { it.artist }.eachCount().maxBy { it.value }.key
        Album(id.toString(), sorted.first().album, artist, sorted)
    }
}

/** "Part 2" prima di "Part 10": ogni numero nel testo diventa lungo 20 cifre, così l'ordine del testo è quello dei numeri. */
internal fun naturalKey(s: String) = s.lowercase().replace(Regex("\\d+")) { it.value.trimStart('0').padStart(20, '0') }

/**
 * Preferenze: album spostati a mano tra musica e audiolibri, punto di ascolto di ogni libro, velocità.
 * In modalità server stanno in un file a parte e ogni modifica va anche in coda per il server
 * (stesse chiavi della PWA; gli insiemi come array JSON, la velocità come testo).
 */
class Prefs(context: Context, name: String = "dmusic", private val server: Server? = null) {
    private val sp = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    val asBook: Set<String> get() = sp.getStringSet("asBook", emptySet())!!
    val asMusic: Set<String> get() = sp.getStringSet("asMusic", emptySet())!!

    fun moveToBooks(key: String) = setGroups(asBook + key, asMusic - key)
    fun moveToMusic(key: String) = setGroups(asBook - key, asMusic + key)

    private fun setGroups(books: Set<String>, music: Set<String>) {
        sp.edit().putStringSet("asBook", books).putStringSet("asMusic", music).apply()
        server?.queue("asBook", JSONArray(books.toList()).toString())
        server?.queue("asMusic", JSONArray(music.toList()).toString())
    }

    data class Spot(val chapter: Int, val positionMs: Long)

    fun spot(bookKey: String): Spot? = sp.getString("spot_$bookKey", null)?.split(':')?.let {
        Spot(it[0].toInt(), it[1].toLong())
    }

    fun saveSpot(bookKey: String, chapter: Int, positionMs: Long) {
        // In pausa il punto non cambia: niente da riscrivere né da mandare al server.
        if (lastBook == bookKey && sp.getString("spot_$bookKey", null) == "$chapter:$positionMs") return
        sp.edit().putString("spot_$bookKey", "$chapter:$positionMs").putString("lastBook", bookKey).apply()
        server?.queue("spot_$bookKey", "$chapter:$positionMs")
        server?.queue("lastBook", bookKey)
    }

    val lastBook: String? get() = sp.getString("lastBook", null)

    var bookSpeed: Float
        get() = sp.getFloat("bookSpeed", 1f)
        set(v) {
            sp.edit().putFloat("bookSpeed", v).apply()
            server?.queue("bookSpeed", v.toString())
        }

    /** Audio boost degli audiolibri (1 = 100%, fino a 2 = 200%). Solo su questo telefono: la PWA non lo usa. */
    var bookBoost: Float
        get() = sp.getFloat("bookBoost", 1f)
        set(v) = sp.edit().putFloat("bookBoost", v).apply()

    /** Playlist: nome → id dei brani, in ordine. In JSON come la PWA salverebbe: [{"name":…, "ids":[…]}]. */
    var playlists: List<Pair<String, List<Long>>>
        get() = runCatching {
            val a = JSONArray(sp.getString("playlists", "[]"))
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                val ids = o.getJSONArray("ids")
                o.getString("name") to (0 until ids.length()).map { ids.getLong(it) }
            }
        }.getOrDefault(emptyList())
        set(v) {
            val json = JSONArray(v.map { (name, ids) -> JSONObject().put("name", name).put("ids", JSONArray(ids)) }).toString()
            sp.edit().putString("playlists", json).apply()
            server?.queue("playlists", json)
        }

    fun clear() = sp.edit().clear().commit()

    companion object {
        fun server(context: Context) = Prefs(context, "dmusic_server", Server.get(context))

        /** In modalità server le preferenze sono quelle dell'account, sincronizzate con la PWA. */
        fun of(context: Context) = if (Server.get(context).config != null) server(context) else Prefs(context)
    }

    /** Le preferenze arrivate dal server, tranne quelle [waiting] ancora da mandare. True se musica/libri sono cambiati. */
    fun applyServer(prefs: JSONObject, waiting: Set<String>): Boolean {
        fun set(key: String) = prefs.optString(key).takeIf { it.isNotEmpty() }
            ?.let { s -> runCatching { JSONArray(s).let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } }.getOrNull() }
            ?: emptySet()
        val before = asBook to asMusic
        val edit = sp.edit()
        if ("asBook" !in waiting) edit.putStringSet("asBook", set("asBook"))
        if ("asMusic" !in waiting) edit.putStringSet("asMusic", set("asMusic"))
        for (key in prefs.keys()) {
            if (key in waiting || prefs.isNull(key)) continue
            val v = prefs.getString(key)
            when {
                key == "lastBook" || key == "playlists" || key.startsWith("spot_") -> edit.putString(key, v)
                key == "bookSpeed" -> v.toFloatOrNull()?.let { edit.putFloat(key, it) }
            }
        }
        edit.commit()
        return before != (asBook to asMusic)
    }
}

fun formatTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600
    return if (h > 0) "%d:%02d:%02d".format(h, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

fun formatLong(ms: Long): String {
    val m = ms / 60000
    return if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min"
}
