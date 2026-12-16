package app.dmusic

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class Section { Music, Books }

/** Stato dell'app: libreria, navigazione, lettore collegato al servizio e aggiornamenti. */
class Hub(private val context: Context, private val scope: CoroutineScope) {
    val prefs = Prefs(context)

    var library by mutableStateOf(Library.Empty)
    var loaded by mutableStateOf(false)
    var section by mutableStateOf(Section.Music)
    var openAlbum by mutableStateOf<Album?>(null)
    var openBook by mutableStateOf<Album?>(null)
    var playerOpen by mutableStateOf(false)
    var infoOpen by mutableStateOf(false)
    var update by mutableStateOf<UpdateState>(UpdateState.Idle)
    var toast by mutableStateOf<String?>(null)

    private var controller: MediaController? = null
    var isPlaying by mutableStateOf(false)
    var current by mutableStateOf<MediaItem?>(null)
    var index by mutableIntStateOf(0)
    var count by mutableIntStateOf(0)
    var position by mutableLongStateOf(0L)
    var duration by mutableLongStateOf(0L)
    var shuffle by mutableStateOf(false)
    var repeat by mutableIntStateOf(Player.REPEAT_MODE_OFF)
    var speed by mutableFloatStateOf(1f)
    /** Quando scatta il timer di spegnimento (tempo di SystemClock.elapsedRealtime), null se spento. */
    var sleepAt by mutableStateOf<Long?>(null)
    private var sleepJob: Job? = null
    private var lastSave = 0L

    val currentTrack: Track? get() = current?.mediaId?.split('|')?.getOrNull(1)?.toLongOrNull()?.let { library.byId[it] }
    val isBook: Boolean get() = current?.mediaId?.startsWith("b|") == true
    private val currentAlbumKey: String? get() = current?.mediaId?.split('|')?.getOrNull(2)

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = sync()
        override fun onIsPlayingChanged(playing: Boolean) {
            if (!playing) saveSpot(force = true)
        }
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = saveSpot(force = true)
    }

    fun connect() {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(listener)
            sync()
        }, ContextCompat.getMainExecutor(context))
    }

    fun release() {
        saveSpot(force = true)
        controller?.removeListener(listener)
        controller?.release()
        controller = null
    }

    fun reload() = scope.launch {
        library = runCatching { LibraryLoader.load(context, prefs) }.getOrDefault(Library.Empty)
        loaded = true
        // Le schede aperte puntano agli album appena ricaricati.
        openAlbum = openAlbum?.let { o -> library.albums.firstOrNull { it.key == o.key } }
        openBook = openBook?.let { o -> library.books.firstOrNull { it.key == o.key } }
    }

    private fun sync() {
        val c = controller ?: return
        isPlaying = c.isPlaying
        current = c.currentMediaItem
        index = c.currentMediaItemIndex
        count = c.mediaItemCount
        shuffle = c.shuffleModeEnabled
        repeat = c.repeatMode
        speed = c.playbackParameters.speed
        tick()
    }

    /** Chiamato di continuo mentre l'app è visibile: posizione e salvataggio del punto nei libri. */
    fun tick() {
        val c = controller ?: return
        position = c.currentPosition
        duration = c.duration.takeIf { it > 0 } ?: currentTrack?.durationMs ?: 0L
        saveSpot(force = false)
    }

    private fun saveSpot(force: Boolean) {
        val c = controller ?: return
        if (!isBook) return
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastSave < 4000) return
        lastSave = now
        currentAlbumKey?.let { prefs.saveSpot(it, c.currentMediaItemIndex, c.currentPosition) }
    }

    private fun Track.toItem(book: Boolean): MediaItem = MediaItem.Builder()
        .setMediaId("${if (book) "b" else "m"}|$id|$albumId")
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .build(), // la copertina per notifica e blocco schermo la legge ExoPlayer dal file

        )
        .build()

    fun playSongs(tracks: List<Track>, start: Int, shuffled: Boolean = false) {
        val c = controller ?: return
        saveSpot(force = true)
        c.setMediaItems(tracks.map { it.toItem(false) }, start.coerceIn(0, tracks.lastIndex), 0L)
        c.shuffleModeEnabled = shuffled
        c.setPlaybackParameters(PlaybackParameters(1f))
        c.prepare()
        c.play()
    }

    fun playBook(book: Album, chapter: Int? = null) {
        val c = controller ?: return
        if (chapter == null && currentAlbumKey == book.key && isBook) {
            c.play()
            return
        }
        saveSpot(force = true)
        val spot = prefs.spot(book.key)
        val start = chapter ?: spot?.chapter ?: 0
        val pos = if (chapter == null || chapter == spot?.chapter) spot?.positionMs ?: 0L else 0L
        c.setMediaItems(book.tracks.map { it.toItem(true) }, start.coerceIn(0, book.tracks.lastIndex), pos)
        c.shuffleModeEnabled = false
        c.repeatMode = Player.REPEAT_MODE_OFF
        c.setPlaybackParameters(PlaybackParameters(prefs.bookSpeed))
        c.prepare()
        c.play()
        prefs.saveSpot(book.key, start, pos)
    }

    /** Punto e avanzamento complessivo (0..1) di un libro, anche se non è quello in riproduzione. */
    fun progress(book: Album): Pair<Int, Float> {
        val spot = prefs.spot(book.key) ?: return 0 to 0f
        val live = isBook && currentAlbumKey == book.key
        val chapter = if (live) index else spot.chapter
        val pos = if (live) position else spot.positionMs
        val done = book.tracks.take(chapter).sumOf { it.durationMs } + pos
        return chapter to (done.toFloat() / book.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f)
    }

    fun toggle() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else {
            if (c.playbackState == Player.STATE_ENDED) c.seekTo(0, 0)
            c.play()
        }
    }

    fun next() = controller?.seekToNextMediaItem()
    fun previous() = controller?.run { if (currentPosition > 3000) seekTo(0) else seekToPreviousMediaItem() }
    fun seekTo(ms: Long) { controller?.seekTo(ms); position = ms }
    fun skip(deltaMs: Long) = controller?.run { seekTo((currentPosition + deltaMs).coerceIn(0, duration.coerceAtLeast(0))) }
    fun toggleShuffle() = controller?.run { shuffleModeEnabled = !shuffleModeEnabled }
    fun cycleRepeat() = controller?.run {
        repeatMode = when (repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun cycleSpeed() {
        val steps = listOf(0.8f, 1f, 1.2f, 1.5f, 1.75f, 2f)
        val nextSpeed = steps.firstOrNull { it > speed + 0.01f } ?: steps.first()
        controller?.setPlaybackParameters(PlaybackParameters(nextSpeed))
        if (isBook) prefs.bookSpeed = nextSpeed
    }

    // shortcut: il timer vive nello scope dell'Activity, se Android la distrugge in background il timer si perde; passare al servizio se capita.
    fun cycleSleep() {
        val steps = listOf(15, 30, 45, 60)
        val left = sleepAt?.let { ((it - SystemClock.elapsedRealtime()) / 60000).toInt() + 1 }
        val minutes = if (left == null) steps.first() else steps.firstOrNull { it > left }
        sleepJob?.cancel()
        if (minutes == null) {
            sleepAt = null
            toast = "Timer spento"
            return
        }
        sleepAt = SystemClock.elapsedRealtime() + minutes * 60_000L
        toast = "Mi fermo tra $minutes minuti"
        sleepJob = scope.launch {
            delay(minutes * 60_000L)
            controller?.pause()
            sleepAt = null
        }
    }

    fun moveToBooks(album: Album) {
        prefs.moveToBooks(album.key)
        openAlbum = null
        toast = "«${album.title}» è tra gli audiolibri"
        reload()
    }

    fun moveToMusic(book: Album) {
        prefs.moveToMusic(book.key)
        openBook = null
        toast = "«${book.title}» è tornato nella musica"
        reload()
    }

    fun checkUpdate(silent: Boolean) {
        if (update is UpdateState.Checking || update is UpdateState.Downloading) return
        update = UpdateState.Checking
        scope.launch {
            update = runCatching { Updater.check(context) }.getOrNull()?.let { UpdateState.Available(it) }
                ?: if (silent) UpdateState.Idle else UpdateState.UpToDate
        }
    }

    fun downloadUpdate() {
        val release = (update as? UpdateState.Available)?.release ?: return
        if (!Updater.canInstall(context)) {
            Updater.openInstallPermission(context)
            return
        }
        update = UpdateState.Downloading(release, 0f)
        scope.launch {
            update = try {
                val file = Updater.download(context, release) { p -> update = UpdateState.Downloading(release, p) }
                UpdateState.Ready(release, file)
            } catch (e: Exception) {
                toast = "Download non riuscito"
                UpdateState.Available(release)
            }
            (update as? UpdateState.Ready)?.let { Updater.install(context, it.file) }
        }
    }
}
