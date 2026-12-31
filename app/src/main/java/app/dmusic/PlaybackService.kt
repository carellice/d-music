package app.dmusic

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaStyleNotificationHelper
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.log10
import kotlin.math.roundToInt

/** L'id dice al lettore cos'è: «b» un libro o «m» musica, poi brano e album. */
internal fun Track.toItem(book: Boolean): MediaItem = MediaItem.Builder()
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

internal val MediaItem.isBook: Boolean get() = mediaId.startsWith("b|")
internal val MediaItem.albumKey: String? get() = mediaId.split('|').getOrNull(2)

/**
 * Il lettore vive qui: continua a suonare con lo schermo spento, con notifica e comandi delle cuffie.
 * Risponde anche all'assistente vocale e ad Android Auto, pure ad app chiusa.
 */
class PlaybackService : MediaLibraryService() {
    private var session: MediaLibrarySession? = null
    private var bookFocus: BookFocus? = null
    private var bookProgress: BookProgress? = null
    private val scope = MainScope()
    // ExoPlayer also pauses on unplug. Cancel any pending narration restart
    // when the player was already paused for a navigation prompt.
    private val unplug = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context, intent: Intent) {
            if (intent.action == android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY) bookFocus?.cancelResume()
        }
    }
    /** Audio boost degli audiolibri: alza il volume oltre il 100% sulla sessione audio del lettore. */
    private var enhancer: LoudnessEnhancer? = null

    @androidx.annotation.OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        // In modalità server i brani arrivano dal server D Music, con il cookie dell'account.
        val server = Server.get(this)
        val http = ResolvingDataSource.Factory(DefaultHttpDataSource.Factory()) { spec ->
            spec.withAdditionalHeaders(server.headersFor(spec.uri))
        }
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(this, http)))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        val audioSession = Util.generateAudioSessionIdV21(this)
        player.audioSessionId = audioSession
        enhancer = runCatching { LoudnessEnhancer(audioSession) }.getOrNull()
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val focus = BookFocus(this, player)
        bookFocus = focus
        player.addListener(focus)
        val progress = BookProgress(this, player, scope)
        bookProgress = progress
        player.addListener(progress)
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) =
                boost(if (mediaItem?.isBook == true) Prefs.of(this@PlaybackService).bookBoost else 1f)
        })
        ContextCompat.registerReceiver(
            this, unplug, android.content.IntentFilter(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        session = MediaLibrarySession.Builder(this, QueuePlayer(player, focus, ::startForegroundNow), object : MediaLibrarySession.Callback {
                override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo) =
                    MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailableSessionCommands(
                            MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon().add(BOOST).add(VOICE).build(),
                        )
                        .build()

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle,
                ): ListenableFuture<SessionResult> = when (customCommand.customAction) {
                    BOOST.customAction -> {
                        boost(args.getFloat(GAIN, 1f).coerceIn(1f, 2f))
                        Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    VOICE.customAction -> Futures.transform(search(args.getString(QUERY).orEmpty()), {
                        session.player.run {
                            if (it.startIndex == C.INDEX_UNSET) setMediaItems(it.mediaItems, true) else setMediaItems(it.mediaItems, it.startIndex, it.startPositionMs)
                            prepare()
                            play()
                        }
                        SessionResult(SessionResult.RESULT_SUCCESS)
                    }, MoreExecutors.directExecutor())
                    else -> super.onCustomCommand(session, controller, customCommand, args)
                }

                // L'app manda brani con il loro indirizzo; l'assistente manda le parole dette, Android Auto la voce scelta nell'elenco.
                override fun onSetMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>,
                    startIndex: Int,
                    startPositionMs: Long,
                ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                    val item = mediaItems.singleOrNull()?.takeIf { it.requestMetadata.mediaUri == null }
                        ?: return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
                    if (item.mediaId.isEmpty()) return search(item.requestMetadata.searchQuery.orEmpty())
                    return pick { library, playlists, _ ->
                        val kind = Voice.Kind.entries.firstOrNull { it.name == item.mediaId.substringBefore('/') } ?: return@pick null
                        Voice.groups(kind, library, playlists).firstOrNull { it.key == item.mediaId.substringAfter('/') }?.let { Voice.open(kind, it) }
                    }
                }

                // «Play» con la coda vuota.
                override fun onPlaybackResumption(mediaSession: MediaSession, controller: MediaSession.ControllerInfo) = search("")

                override fun onGetLibraryRoot(
                    session: MediaLibrarySession,
                    browser: MediaSession.ControllerInfo,
                    params: LibraryParams?,
                ): ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(LibraryResult.ofItem(entry(ROOT, "D Music", folder = true), params))

                override fun onGetChildren(
                    session: MediaLibrarySession,
                    browser: MediaSession.ControllerInfo,
                    parentId: String,
                    page: Int,
                    pageSize: Int,
                    params: LibraryParams?,
                ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
                    // I titoli della libreria solo al sistema e alle app di Google, non a qualunque app installata.
                    if (!browser.isTrusted && !browser.packageName.startsWith("com.google.android.")) {
                        return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED))
                    }
                    return future {
                        val (library, playlists) = library()
                        val items = if (parentId == ROOT) {
                            Voice.Kind.entries.filter { Voice.groups(it, library, playlists).isNotEmpty() }.map { entry(it.name, it.label, folder = true) }
                        } else {
                            val kind = Voice.Kind.valueOf(parentId)
                            Voice.groups(kind, library, playlists).map { entry("${kind.name}/${it.key}", it.title, it.artist, folder = false) }
                        }
                        LibraryResult.ofItemList(items.drop(page * pageSize).take(pageSize), params)
                    }
                }

                // L'indirizzo del file non attraversa il controller: viaggia in requestMetadata e si rimette qui.
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>,
                ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(withUri(mediaItems).toMutableList())
            })
            .setSessionActivity(open)
            .build()
    }

    private fun withUri(items: List<MediaItem>) = items.map { it.buildUpon().setUri(it.requestMetadata.mediaUri).build() }

    /**
     * Android 17 nega l'audio a un'app non visibile senza servizio in primo piano, e Media3 ce lo porta solo dopo il play:
     * chiesto dall'assistente, il brano resterebbe in pausa. Stessa notifica di Media3, che poi la aggiorna.
     */
    private fun startForegroundNow() {
        val id = DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID
        val channel = DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID
        val manager = getSystemService(NotificationManager::class.java)
        val notification = manager.activeNotifications.firstOrNull { it.id == id }?.notification ?: run {
            manager.createNotificationChannel(
                NotificationChannel(channel, getString(DefaultMediaNotificationProvider.DEFAULT_CHANNEL_NAME_RESOURCE_ID), NotificationManager.IMPORTANCE_LOW),
            )
            NotificationCompat.Builder(this, channel)
                .setSmallIcon(androidx.media3.session.R.drawable.media3_notification_small_icon)
                .setStyle(MediaStyleNotificationHelper.MediaStyle(session ?: return))
                .build()
        }
        try {
            ContextCompat.startForegroundService(this, Intent(this, PlaybackService::class.java))
            ServiceCompat.startForeground(this, id, notification, if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0)
        } catch (e: IllegalStateException) {
            // Da Android 12 può essere vietato in background: si prova lo stesso a suonare, come fa Media3.
            Log.w("PlaybackService", "Primo piano non consentito", e)
        }
    }

    private fun boost(gain: Float) {
        enhancer?.run {
            setTargetGain((2000 * log10(gain)).roundToInt()) // millibel: 150% ≈ +3,5 dB, 200% ≈ +6 dB
            enabled = gain > 1f
        }
    }

    // ---------- Assistente vocale e Android Auto ----------

    private fun entry(id: String, title: String, subtitle: String? = null, folder: Boolean) = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setSubtitle(subtitle).setIsBrowsable(folder).setIsPlayable(!folder).build())
        .build()

    private fun <T> future(work: suspend () -> T): ListenableFuture<T> {
        val result = SettableFuture.create<T>()
        scope.launch {
            try {
                result.set(work())
            } catch (e: Exception) {
                result.setException(e)
            }
        }
        return result
    }

    /** Libreria e playlist di adesso, anche se la schermata non c'è. */
    private suspend fun library(): Pair<Library, List<Album>> {
        val server = Server.get(this)
        val prefs = Prefs.of(this)
        val library = if (server.config == null) LibraryLoader.load(this, prefs) else {
            // Prima il punto dei libri dalla PWA; se il server è lento si parte con l'ultima copia.
            val pull = scope.launch { runCatching { server.pull(prefs) } }
            withTimeoutOrNull(4000) { pull.join() }
            withContext(Dispatchers.IO) { server.cached()?.optJSONArray("tracks")?.let { LibraryLoader.fromServer(it, prefs, server) } } ?: Library.Empty
        }
        return library to library.playlists(prefs)
    }

    private fun search(query: String) = pick(query) { library, playlists, lastBook -> Voice.find(query, library, playlists, lastBook) }

    /** Prepara il lettore per quello che sceglie [choose]; se non trova niente quello che suona non cambia. */
    private fun pick(query: String = "", choose: (Library, List<Album>, String?) -> VoicePick?): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = future {
        val prefs = Prefs.of(this)
        val (library, playlists) = library()
        val pick = withContext(Dispatchers.Default) { choose(library, playlists, prefs.lastBook) }
        val session = checkNotNull(session)
        if (pick == null) {
            val message = if (query.isBlank()) "Niente da ascoltare su D Music" else "Non trovo «$query» su D Music"
            session.sendError(SessionError(SessionError.ERROR_BAD_VALUE, message))
            throw NoSuchElementException(message)
        }
        val book = pick.book
        session.player.run {
            shuffleModeEnabled = pick.shuffled
            if (book != null) repeatMode = Player.REPEAT_MODE_OFF
            setPlaybackParameters(PlaybackParameters(if (book != null) prefs.bookSpeed else 1f))
        }
        val items = withUri(pick.tracks.map { it.toItem(book != null) })
        // Un libro finito ricomincia da capo.
        val spot = book?.let { prefs.spot(it.key) }?.takeIf { it.chapter < items.lastIndex || it.positionMs < pick.tracks.last().durationMs - 2000 }
        when {
            pick.shuffled -> MediaSession.MediaItemsWithStartPosition(items, C.INDEX_UNSET, C.TIME_UNSET)
            else -> MediaSession.MediaItemsWithStartPosition(items, (spot?.chapter ?: pick.start).coerceIn(0, items.lastIndex), spot?.positionMs ?: 0L)
        }
    }

    /**
     * Con il casuale attivo ExoPlayer mette i brani aggiunti in un punto a caso del giro.
     * Qui invece «Riproduci dopo» (subito dopo il brano attuale) suona davvero dopo, e «Aggiungi in coda» alla fine.
     */
    @androidx.annotation.OptIn(UnstableApi::class)
    private class QueuePlayer(private val exo: ExoPlayer, private val focus: BookFocus, private val beforePlay: () -> Unit) : ForwardingPlayer(exo) {
        override fun play() = setPlayWhenReady(true)
        override fun pause() { focus.cancel(); super.pause() }
        override fun setPlayWhenReady(playWhenReady: Boolean) {
            if (!playWhenReady) focus.cancel()
            else if (!exo.playWhenReady && exo.mediaItemCount > 0) beforePlay()
            super.setPlayWhenReady(playWhenReady)
        }
        override fun stop() { focus.cancel(); super.stop() }
        override fun release() { focus.cancel(); super.release() }

        override fun addMediaItem(index: Int, mediaItem: MediaItem) = addMediaItems(index, listOf(mediaItem))

        override fun addMediaItems(index: Int, mediaItems: List<MediaItem>) {
            val current = exo.currentMediaItemIndex
            val next = index == current + 1
            super.addMediaItems(index, mediaItems)
            if (!exo.shuffleModeEnabled || exo.mediaItemCount == mediaItems.size) return
            val t = exo.currentTimeline
            val order = mutableListOf<Int>()
            var i = t.getFirstWindowIndex(true)
            while (i != C.INDEX_UNSET) {
                order += i
                i = t.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true)
            }
            val added = (index until index + mediaItems.size).toList()
            order.removeAll(added)
            val playing = exo.currentMediaItemIndex
            order.addAll(if (next) order.indexOf(playing) + 1 else order.size, added)
            exo.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order.toIntArray(), System.nanoTime()))
        }
    }

    companion object {
        /** Comando dell'app: argomento [GAIN] da 1 (100%) a 2 (200%). */
        val BOOST = SessionCommand("app.dmusic.BOOST", Bundle.EMPTY)
        const val GAIN = "gain"
        /** Richiesta a voce arrivata aprendo l'app: argomento [QUERY], le parole dette. */
        val VOICE = SessionCommand("app.dmusic.VOICE", Bundle.EMPTY)
        const val QUERY = "query"
        private const val ROOT = "root"
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        unregisterReceiver(unplug)
        bookFocus = null
        bookProgress?.close()
        bookProgress = null
        scope.cancel()
        enhancer?.release()
        enhancer = null
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}
