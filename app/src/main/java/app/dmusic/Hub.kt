package app.dmusic

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import androidx.core.os.bundleOf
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

/** Le schede della musica. */
enum class MusicTab(val label: String) { Songs("Brani"), Artists("Artisti"), Albums("Album"), Folders("Cartelle"), Playlists("Playlist") }

/** Stato dell'app: libreria, navigazione, lettore collegato al servizio e aggiornamenti. */
/** Chiave di [Hub.saving] per «Scarica tutto»: non può coincidere con quella di un album. */
const val ALL = "\u0000all"

class Hub(private val context: Context, private val scope: CoroutineScope) {
    val server = Server.get(context)
    private val localPrefs = Prefs(context)
    private val serverPrefs = Prefs(context, "dmusic_server", server)
    /** In modalità server le preferenze sono quelle dell'account, sincronizzate con la PWA. */
    val prefs: Prefs get() = if (server.config != null) serverPrefs else localPrefs
    /** Album e libri in download per l'ascolto offline: chiave → avanzamento 0..1. */
    var saving by mutableStateOf<Map<String, Float>>(emptyMap())

    var library by mutableStateOf(Library.Empty)
    var loaded by mutableStateOf(false)
    var section by mutableStateOf(Section.Music)
    var musicTab by mutableStateOf(MusicTab.Songs)
    /** Album, artista, cartella o playlist aperti nella musica. */
    var openAlbum by mutableStateOf<Album?>(null)
    /** Il brano tenuto premuto, con la playlist da cui viene (per «Togli dalla playlist»). */
    var trackMenu by mutableStateOf<Pair<Track, String?>?>(null)
    var queueOpen by mutableStateOf(false)
    var playlists by mutableStateOf<List<Album>>(emptyList())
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
    /** La coda del lettore, nell'ordine in cui è stata messa. */
    var queue by mutableStateOf<List<MediaItem>>(emptyList())
    /** Gli indici di [queue] che suonano dopo il brano attuale, nell'ordine in cui suoneranno (anche col casuale). */
    var upcoming by mutableStateOf<List<Int>>(emptyList())
    var position by mutableLongStateOf(0L)
    var duration by mutableLongStateOf(0L)
    var shuffle by mutableStateOf(false)
    var repeat by mutableIntStateOf(Player.REPEAT_MODE_OFF)
    var speed by mutableFloatStateOf(1f)
    /** Audio boost in uso (1 = 100%): per la musica sempre 1, per i libri quello scelto. */
    var boost by mutableFloatStateOf(1f)
    /** Quando scatta il timer di spegnimento (tempo di SystemClock.elapsedRealtime), null se spento. */
    var sleepAt by mutableStateOf<Long?>(null)
    private var sleepJob: Job? = null
    private var lastSave = 0L
    private var lastSend = 0L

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
            if (isBook) applyBoost(prefs.bookBoost)
        }, ContextCompat.getMainExecutor(context))
    }

    fun release() {
        saveSpot(force = true)
        controller?.removeListener(listener)
        controller?.release()
        controller = null
    }

    fun reload() = scope.launch {
        if (server.config == null) {
            show(runCatching { LibraryLoader.load(context, prefs) }.getOrDefault(Library.Empty))
            return@launch
        }
        // Subito l'ultima copia salvata, poi quella del server.
        if (!loaded) server.cached()?.optJSONArray("tracks")?.let { show(LibraryLoader.fromServer(it, prefs, server)) }
        refresh(force = true)
    }

    /** Modalità server: manda le modifiche e riprende la libreria se è cambiata (ogni 30 secondi e da Info). */
    suspend fun refresh(force: Boolean = false) {
        if (server.config == null) return
        try {
            val tracks = server.pull(prefs) ?: if (force || !loaded) server.cached()?.optJSONArray("tracks") else null
            tracks?.let { show(LibraryLoader.fromServer(it, prefs, server)) }
        } catch (e: ServerException) {
            server.problem = e.message
            // Offline: la copia salvata, con le modifiche fatte sul telefono.
            if (force || !loaded) show(server.cached()?.optJSONArray("tracks")?.let { LibraryLoader.fromServer(it, prefs, server) } ?: Library.Empty)
        }
    }

    private fun show(lib: Library) {
        library = lib
        loaded = true
        loadPlaylists()
        // Le schede aperte puntano agli album appena ricaricati.
        openAlbum = openAlbum?.let { group(it.key) }
        openBook = openBook?.let { o -> library.books.firstOrNull { it.key == o.key } }
    }

    suspend fun connectServer(url: String, username: String, password: String, invite: String?) {
        server.connect(url, username, password, invite)
        serverPrefs.clear()
        switchedMode()
    }

    fun disconnectServer() = scope.launch {
        server.disconnect()
        switchedMode()
        toast = "Di nuovo con la musica del telefono"
    }

    private fun switchedMode() {
        controller?.run { stop(); clearMediaItems() }
        openAlbum = null
        openBook = null
        loaded = false
        library = Library.Empty
        reload()
    }

    fun saveOffline(album: Album) {
        if (album.key in saving) return
        saving = saving + (album.key to 0f)
        scope.launch {
            try {
                server.save(album.tracks) { p -> saving = saving + (album.key to p) }
                toast = "«${album.title}» si ascolta anche offline"
            } catch (e: ServerException) {
                toast = e.message
            }
            saving = saving - album.key
            refresh(force = true)
        }
    }

    /** Tutta la musica e tutti gli audiolibri del server, in un colpo solo. */
    val allTracks: List<Track> get() = library.byId.values.toList()

    // shortcut: il download vive nello scope dell'Activity come «Salva offline»; se Android la chiude si ferma, e al nuovo tocco riparte dai brani mancanti.
    fun saveAll() {
        if (ALL in saving) return
        val tracks = allTracks
        if (tracks.isEmpty()) return
        saving = saving + (ALL to 0f)
        scope.launch {
            try {
                server.save(tracks) { p -> saving = saving + (ALL to p) }
                toast = "Musica e audiolibri si ascoltano anche offline"
            } catch (e: ServerException) {
                toast = e.message
            }
            saving = saving - ALL
            refresh(force = true)
        }
    }

    fun removeOffline(album: Album) {
        server.remove(album.tracks)
        toast = "«${album.title}» non è più salvato sul telefono"
        scope.launch { refresh(force = true) }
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
        queue = List(c.mediaItemCount) { c.getMediaItemAt(it) }
        upcoming = buildList {
            val t = c.currentTimeline
            if (t.isEmpty) return@buildList
            var i = t.getNextWindowIndex(c.currentMediaItemIndex, Player.REPEAT_MODE_OFF, c.shuffleModeEnabled)
            while (i != androidx.media3.common.C.INDEX_UNSET) {
                add(i)
                i = t.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, c.shuffleModeEnabled)
            }
        }
        tick()
    }

    fun trackOf(item: MediaItem): Track? = item.mediaId.split('|').getOrNull(1)?.toLongOrNull()?.let { library.byId[it] }

    // ---------- Gruppi e playlist ----------

    /** Album, artista, cartella o playlist con questa chiave, nella libreria attuale. */
    fun group(key: String): Album? = when {
        key.startsWith("artist:") -> library.artists.firstOrNull { it.key == key }
        key.startsWith("folder:") -> library.folders.firstOrNull { it.key == key }
        key.startsWith("pl:") -> playlists.firstOrNull { it.key == key }
        else -> library.albums.firstOrNull { it.key == key }
    }

    private fun loadPlaylists() {
        // Una playlist può essere vuota: la copertina la disegna Artwork dal nome.
        playlists = prefs.playlists.map { (name, ids) ->
            val tracks = ids.mapNotNull { library.byId[it] }
            Album("pl:$name", name, "${tracks.size} ${if (tracks.size == 1) "brano" else "brani"}", tracks)
        }
        openAlbum = openAlbum?.let { o -> if (o.key.startsWith("pl:")) group(o.key) else o }
    }

    private fun editPlaylists(change: (MutableList<Pair<String, List<Long>>>) -> Unit) {
        prefs.playlists = prefs.playlists.toMutableList().also(change)
        loadPlaylists()
        if (server.config != null) scope.launch { runCatching { server.flush() } }
    }

    /** Crea la playlist (se non c'è) e ci mette il brano. False se il nome è vuoto. */
    fun addToPlaylist(name: String, track: Track?): Boolean {
        val n = name.trim()
        if (n.isEmpty()) return false
        editPlaylists { list ->
            val i = list.indexOfFirst { it.first.equals(n, ignoreCase = true) }
            if (i < 0) list += n to listOfNotNull(track?.id)
            else if (track != null) list[i] = list[i].first to (list[i].second + track.id)
        }
        toast = if (track == null) "Playlist «$n» creata" else "«${track.title}» è in «$n»"
        return true
    }

    fun removeFromPlaylist(key: String, track: Track) = editPlaylists { list ->
        val i = list.indexOfFirst { "pl:${it.first}" == key }
        // Se il brano c'è due volte se ne toglie uno solo.
        if (i >= 0) list[i] = list[i].first to (list[i].second.toMutableList().apply { remove(track.id) })
    }

    fun deletePlaylist(playlist: Album) {
        editPlaylists { list -> list.removeAll { "pl:${it.first}" == playlist.key } }
        openAlbum = null
        toast = "Playlist «${playlist.title}» eliminata"
    }

    // ---------- Coda ----------

    /** «Riproduci dopo»: subito dopo il brano attuale. Con un audiolibro o niente in coda, parte subito. */
    fun playNext(track: Track) = enqueue(track, next = true)

    fun addToQueue(track: Track) = enqueue(track, next = false)

    private fun enqueue(track: Track, next: Boolean) {
        val c = controller ?: return
        if (c.mediaItemCount == 0 || isBook) {
            playSongs(listOf(track), 0)
            return
        }
        c.addMediaItem(if (next) c.currentMediaItemIndex + 1 else c.mediaItemCount, track.toItem(false))
        toast = if (next) "«${track.title}» parte dopo" else "«${track.title}» è in coda"
    }

    fun playAt(index: Int) = controller?.run { seekTo(index, 0); play() }
    fun removeAt(index: Int) = controller?.removeMediaItem(index)
    fun move(from: Int, to: Int) = controller?.moveMediaItem(from, to)

    /** Toglie tutto quello che viene dopo il brano attuale. */
    fun clearUpcoming() = controller?.run {
        if (shuffleModeEnabled) upcoming.sortedDescending().forEach { removeMediaItem(it) }
        else removeMediaItems(currentMediaItemIndex + 1, mediaItemCount)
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
        // Coda vuota (dopo Stop): non c'è un punto da salvare, scriverebbe capitolo 1 da capo.
        if (!isBook || c.mediaItemCount == 0) return
        val now = SystemClock.elapsedRealtime()
        // In pausa non si riscrive: il punto può essere arrivato nel frattempo dal server.
        if (!force && (now - lastSave < 4000 || !c.isPlaying)) return
        lastSave = now
        currentAlbumKey?.let { prefs.saveSpot(it, c.currentMediaItemIndex, c.currentPosition) }
        // Al server ogni 15 secondi, o subito a pausa e cambio capitolo.
        if (server.config != null && (force || now - lastSend > 15_000)) {
            lastSend = now
            scope.launch { runCatching { server.flush() } }
        }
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
        if (tracks.isEmpty()) return
        saveSpot(force = true)
        c.setMediaItems(tracks.map { it.toItem(false) }, start.coerceIn(0, tracks.lastIndex), 0L)
        c.shuffleModeEnabled = shuffled
        c.setPlaybackParameters(PlaybackParameters(1f))
        applyBoost(1f)
        c.prepare()
        c.play()
    }

    fun playBook(book: Album, chapter: Int? = null) {
        val c = controller ?: return
        // Già nel lettore: riparte da lì, a meno che il punto non sia cambiato altrove (la PWA, in modalità server).
        val moved = prefs.spot(book.key)?.let { it.chapter != c.currentMediaItemIndex || kotlin.math.abs(it.positionMs - c.currentPosition) > 10_000 } == true
        if (chapter == null && currentAlbumKey == book.key && isBook && !moved) {
            c.play()
            return
        }
        if (currentAlbumKey != book.key) saveSpot(force = true)
        val spot = prefs.spot(book.key)
        val start = chapter ?: spot?.chapter ?: 0
        val pos = if (chapter == null || chapter == spot?.chapter) spot?.positionMs ?: 0L else 0L
        c.setMediaItems(book.tracks.map { it.toItem(true) }, start.coerceIn(0, book.tracks.lastIndex), pos)
        c.shuffleModeEnabled = false
        c.repeatMode = Player.REPEAT_MODE_OFF
        c.setPlaybackParameters(PlaybackParameters(prefs.bookSpeed))
        applyBoost(prefs.bookBoost)
        c.prepare()
        c.play()
        prefs.saveSpot(book.key, start, pos)
    }

    /** Punto e avanzamento complessivo (0..1) di un libro, anche se non è quello in riproduzione. */
    fun progress(book: Album): Pair<Int, Float> {
        val spot = prefs.spot(book.key) ?: return 0 to 0f
        val live = isBook && currentAlbumKey == book.key && spot.chapter == index && kotlin.math.abs(spot.positionMs - position) <= 10_000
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

    /** Stop: salva il punto del libro, ferma tutto e toglie la coda, così spariscono lettore e notifica. */
    fun stop() {
        val c = controller ?: return
        saveSpot(force = true)
        sleepJob?.cancel()
        sleepAt = null
        playerOpen = false
        queueOpen = false
        c.stop()
        c.clearMediaItems()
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

    private fun applyBoost(gain: Float) {
        boost = gain
        controller?.sendCustomCommand(PlaybackService.BOOST, bundleOf(PlaybackService.GAIN to gain))
    }

    /** Volume degli audiolibri: 100% → 150% → 200% → 100%. */
    fun cycleBoost() {
        val next = listOf(1f, 1.5f, 2f).firstOrNull { it > boost + 0.01f } ?: 1f
        prefs.bookBoost = next
        if (isBook) applyBoost(next)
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
