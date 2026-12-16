package app.dmusic

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

/** Un album di musica o un audiolibro: i brani sono i capitoli, in ordine. */
data class Album(val key: String, val title: String, val artist: String, val tracks: List<Track>) {
    val durationMs: Long get() = tracks.sumOf { it.durationMs }
    val cover: Track get() = tracks.first()
}

class Library(val songs: List<Track>, val albums: List<Album>, val books: List<Album>) {
    val byId: Map<Long, Track> = (songs + books.flatMap { it.tracks }).associateBy { it.id }

    companion object {
        val Empty = Library(emptyList(), emptyList(), emptyList())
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
        val songs = music.sortedBy { it.title.lowercase() }
        Library(
            songs = songs,
            albums = group(music).sortedBy { it.title.lowercase() },
            books = group(books).sortedBy { it.title.lowercase() },
        )
    }

    private fun group(tracks: List<Track>): List<Album> = tracks.groupBy { it.albumId }.map { (id, list) ->
        val sorted = list.sortedWith(compareBy<Track> { it.number }.thenBy { it.path.lowercase() })
        val artist = sorted.groupingBy { it.artist }.eachCount().maxBy { it.value }.key
        Album(id.toString(), sorted.first().album, artist, sorted)
    }
}

/** Preferenze: album spostati a mano tra musica e audiolibri, punto di ascolto di ogni libro, velocità. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("dmusic", Context.MODE_PRIVATE)

    val asBook: Set<String> get() = sp.getStringSet("asBook", emptySet())!!
    val asMusic: Set<String> get() = sp.getStringSet("asMusic", emptySet())!!

    fun moveToBooks(key: String) = sp.edit().putStringSet("asBook", asBook + key).putStringSet("asMusic", asMusic - key).apply()
    fun moveToMusic(key: String) = sp.edit().putStringSet("asMusic", asMusic + key).putStringSet("asBook", asBook - key).apply()

    data class Spot(val chapter: Int, val positionMs: Long)

    fun spot(bookKey: String): Spot? = sp.getString("spot_$bookKey", null)?.split(':')?.let {
        Spot(it[0].toInt(), it[1].toLong())
    }

    fun saveSpot(bookKey: String, chapter: Int, positionMs: Long) =
        sp.edit().putString("spot_$bookKey", "$chapter:$positionMs").putString("lastBook", bookKey).apply()

    val lastBook: String? get() = sp.getString("lastBook", null)

    var bookSpeed: Float
        get() = sp.getFloat("bookSpeed", 1f)
        set(v) = sp.edit().putFloat("bookSpeed", v).apply()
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
