package app.dmusic

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.media3.common.Player
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Spazio in fondo alle liste: barra di navigazione e mini lettore ci stanno sopra. */
private val listBottom = 230.dp
private val pagePad = 20.dp

/** Pagina ↔ dettaglio: il dettaglio sale piano, la pagina torna da dietro. */
private fun <T> detailTransition(open: (T) -> Boolean): AnimatedContentTransitionScope<T>.() -> ContentTransform = {
    if (open(targetState)) (slideInVertically(tween(520, easing = Motion.Reveal)) { (it * 0.07f).toInt() } + fadeIn(tween(360))) togetherWith fadeOut(tween(200))
    else (scaleIn(tween(460, easing = Motion.Reveal), 0.97f) + fadeIn(tween(360))) togetherWith
        (slideOutVertically(tween(300, easing = Motion.Standard)) { (it * 0.07f).toInt() } + fadeOut(tween(200)))
}

// ---------- Intestazione e navigazione ----------

@Composable
private fun Header(hub: Hub) {
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = pagePad).padding(top = 14.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Logo(1f, Modifier.size(28.dp))
            Gap(w = 8.dp)
            Text("D Music", style = Type.titleL)
        }
        UpdateBanner(hub)
    }
}

/** Fascia d'oro con un riflesso che scorre: è uscita una versione nuova. */
@Composable
private fun UpdateBanner(hub: Hub) {
    val release = (hub.update as? UpdateState.Available)?.release
    AnimatedVisibility(release != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        val x by rememberInfiniteTransition(label = "sheen").animateFloat(-0.5f, 2.5f, infiniteRepeatable(tween(3600, easing = LinearEasing)), label = "x")
        Row(
            Modifier.padding(horizontal = pagePad).padding(bottom = 18.dp).fillMaxWidth()
                .bouncy(pressedScale = 0.97f) { hub.playerOpen = false; hub.infoOpen = true }
                .clip(RoundedCornerShape(22.dp)).background(DF.fill())
                .drawBehind {
                    val c = size.width * x
                    drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.45f), Color.Transparent), c - 90.dp.toPx(), c))
                }
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Download, null, tint = DF.OnPrimary)
            Gap(w = 12.dp)
            Text("È uscita la versione ${release?.version}", style = Type.titleM.copy(color = DF.OnPrimary), modifier = Modifier.weight(1f))
            Text("Aggiorna", style = Type.labelL.copy(color = DF.OnPrimary))
        }
    }
}

/** Barra flottante con l'indicatore «liquido»: il bordo verso cui va arriva prima, l'altro lo segue. */
@Composable
fun BottomNav(hub: Hub, page: Int) {
    val tabs = listOf(Icons.Rounded.GraphicEq to "Musica", Icons.Rounded.AutoStories to "Audiolibri", Icons.Rounded.Info to "Info")
    val shape = RoundedCornerShape(28.dp)
    BoxWithConstraints(
        Modifier.padding(horizontal = 20.dp, vertical = 12.dp).fillMaxWidth().height(68.dp).clip(shape)
            .background(Brush.verticalGradient(listOf(DF.SurfaceHigh, DF.BgElevated))).border(1.dp, DF.Line, shape).padding(6.dp),
    ) {
        val slot = maxWidth / tabs.size
        val last = remember { intArrayOf(page) }
        val forward = remember(page) { (page >= last[0]).also { last[0] = page } }
        val fast = tween<Dp>(260, easing = Motion.Reveal)
        val slow = tween<Dp>(620, easing = Motion.Reveal)
        val left by animateDpAsState(slot * page, if (forward) slow else fast, label = "navL")
        val right by animateDpAsState(slot * (page + 1), if (forward) fast else slow, label = "navR")
        Box(Modifier.offset(x = left).width(right - left).fillMaxHeight().clip(RoundedCornerShape(22.dp)).background(DF.fill()))
        Row(Modifier.fillMaxSize()) {
            tabs.forEachIndexed { i, (icon, label) ->
                val on = i == page
                val tint by animateColorAsState(if (on) DF.OnPrimary else DF.Muted, tween(260), label = "navTint")
                val pop = remember { Animatable(1f) }
                LaunchedEffect(on) { if (on) { pop.snapTo(0.6f); pop.animateTo(1f, spring(0.35f, 500f)) } }
                Column(
                    Modifier.weight(1f).fillMaxHeight().selectable(on, remember { MutableInteractionSource() }, null, role = Role.Tab) {
                        // Toccare la scheda già aperta riporta alla sua prima pagina.
                        when (i) {
                            0 -> { if (on) hub.openAlbum = null; hub.section = Section.Music }
                            1 -> { if (on) hub.openBook = null; hub.section = Section.Books }
                        }
                        hub.infoOpen = i == 2
                    },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Box {
                        Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value; rotationZ = (pop.value - 1f) * 35f })
                        if (i == 2 && hub.update is UpdateState.Available) Box(Modifier.align(Alignment.TopEnd).size(8.dp).clip(CircleShape).background(DF.Error))
                    }
                    Gap(h = 2.dp)
                    FitText(label, Type.labelS.copy(color = tint))
                }
            }
        }
    }
}

// ---------- Musica ----------

private val MusicTab.icon: ImageVector
    get() = when (this) {
        MusicTab.Songs -> Icons.Rounded.MusicNote
        MusicTab.Artists -> Icons.Rounded.Person
        MusicTab.Albums -> Icons.Rounded.Album
        MusicTab.Folders -> Icons.Rounded.Folder
        MusicTab.Playlists -> Icons.AutoMirrored.Rounded.QueueMusic
    }

@Composable
fun MusicScreen(hub: Hub) {
    // Fuori dalla transizione: tornando da un album si ritrovano la posizione e la ricerca.
    val list = rememberLazyListState()
    val query = rememberSaveable { mutableStateOf("") }
    AnimatedContent(hub.openAlbum, contentKey = { it?.key }, transitionSpec = detailTransition { it != null }, label = "music") { album ->
        if (album == null) MusicHome(hub, list, query) else AlbumDetail(hub, album, book = false)
    }
}

@Composable
private fun MusicHome(hub: Hub, list: LazyListState, search: MutableState<String>) {
    val lib = hub.library
    if (!hub.loaded) return Loading(hub)
    if (lib.songs.isEmpty()) return EmptyState(
        hub, Icons.Rounded.LibraryMusic,
        "Nessun brano trovato",
        "Copia la tua musica nella cartella Music del telefono: D Music la trova da sola.",
    )
    var query by search
    val q = query.trim()
    val tab = hub.musicTab
    val songs = remember(lib, q) {
        if (q.isEmpty()) lib.songs
        else lib.songs.filter { listOf(it.title, it.artist, it.album).any { s -> s.contains(q, ignoreCase = true) } }
    }
    val groups = remember(lib, hub.playlists, tab, q) {
        when (tab) {
            MusicTab.Songs -> emptyList()
            MusicTab.Artists -> lib.artists
            MusicTab.Albums -> lib.albums
            MusicTab.Folders -> lib.folders
            MusicTab.Playlists -> hub.playlists
        }.filter { q.isEmpty() || it.title.contains(q, ignoreCase = true) || it.artist.contains(q, ignoreCase = true) }
    }
    val playingId = hub.currentTrack?.id
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), list, contentPadding = PaddingValues(bottom = listBottom)) {
        item { Header(hub) }
        item {
            Column(Modifier.padding(horizontal = pagePad)) {
                AnimatedHeadline("La tua musica", "musica")
                Gap(h = 8.dp)
                Text("${lib.songs.size} brani · ${lib.artists.size} artisti · ${lib.albums.size} album", style = Type.bodyM)
                Gap(h = 18.dp)
                Field(query, "Cerca in ${tab.label.lowercase()}", icon = Icons.Rounded.Search) { query = it }
            }
        }
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = pagePad, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(MusicTab.entries) { t -> Chip(t.label, t == tab, t.icon) { hub.musicTab = t } }
            }
        }
        if (tab == MusicTab.Songs) {
            item {
                SectionHeader(
                    "Brani", "Scorri a destra per riprodurre dopo, tieni premuto per playlist e coda",
                    Modifier.padding(horizontal = pagePad).padding(top = 6.dp, bottom = 12.dp),
                ) {
                    GoldButton("Casuale", Icons.Rounded.Shuffle, dense = true) {
                        if (songs.isNotEmpty()) hub.playSongs(songs, Random.nextInt(songs.size), shuffled = true)
                    }
                }
            }
            itemsIndexed(songs, key = { _, it -> it.id }) { i, t ->
                SongRow(hub, t, i, t.id == playingId) { hub.playSongs(songs, i) }
            }
        } else {
            if (tab == MusicTab.Playlists) item { NewPlaylistRow(hub, "Nome della nuova playlist", null, Modifier.padding(horizontal = pagePad).padding(bottom = 12.dp)) {} }
            itemsIndexed(groups, key = { _, it -> it.key }) { i, g -> GroupRow(hub, g, i, tab) }
        }
        if (if (tab == MusicTab.Songs) songs.isEmpty() else groups.isEmpty() && tab != MusicTab.Playlists) item {
            Text("Niente da mostrare", style = Type.bodyM, modifier = Modifier.padding(pagePad))
        }
    }
}

/** Una riga di artista, album, cartella o playlist. */
@Composable
private fun GroupRow(hub: Hub, g: Album, index: Int, tab: MusicTab) {
    Row(
        Modifier.reveal(index).padding(horizontal = pagePad, vertical = 5.dp).fillMaxWidth()
            .bouncy(onLongPress = if (g.isAlbum) ({ hub.moveToBooks(g) }) else null, pressedScale = 0.97f) { hub.openAlbum = g }
            .card(20.dp).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (g.tracks.isEmpty()) Box(Modifier.size(56.dp).clip(RoundedCornerShape(15.dp)).background(DF.SurfaceHigher), contentAlignment = Alignment.Center) {
            Icon(tab.icon, null, tint = DF.Muted, modifier = Modifier.size(24.dp))
        } else Artwork(g.tracks.first(), g.title, Modifier.size(56.dp), if (tab == MusicTab.Artists) CircleShape else RoundedCornerShape(15.dp))
        Gap(w = 14.dp)
        Column(Modifier.weight(1f)) {
            Text(g.title, style = Type.titleM, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (tab == MusicTab.Albums) "${g.artist} · ${g.tracks.size} brani" else g.artist,
                style = Type.bodyM, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = DF.Muted)
    }
}

/** Crea una playlist, con [track] già dentro se c'è. */
@Composable
private fun NewPlaylistRow(hub: Hub, hint: String, track: Track?, modifier: Modifier = Modifier, onDone: () -> Unit) {
    var name by rememberSaveable(track?.id) { mutableStateOf("") }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Field(name, hint, Modifier.weight(1f)) { name = it }
        Gap(w = 10.dp)
        GoldButton("Crea", filled = name.isNotBlank()) { if (hub.addToPlaylist(name, track)) { name = ""; onDone() } }
    }
}

@Composable
private fun SongRow(hub: Hub, t: Track, index: Int, current: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (current) DF.Primary.copy(alpha = 0.14f) else Color.Transparent, tween(260), label = "row")
    SwipeToPlayNext({ hub.playNext(t) }, Modifier.reveal(index)) {
        Row(
            Modifier.padding(horizontal = 10.dp).fillMaxWidth()
                .bouncy(onLongPress = { hub.trackMenu = t to null }, pressedScale = 0.97f, onClick = onClick)
                .clip(RoundedCornerShape(18.dp)).background(bg).padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(t, t.album, Modifier.size(50.dp), RoundedCornerShape(14.dp))
            Gap(w = 14.dp)
            Column(Modifier.weight(1f)) {
                Text(t.title, style = Type.titleM.copy(color = if (current) DF.Primary else DF.Text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t.artist, style = Type.bodyM, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Gap(w = 10.dp)
            if (current) EqBars(hub.isPlaying, DF.Primary) else Text(formatTime(t.durationMs), style = Type.bodyS)
        }
    }
}

/** Trascinando la riga verso destra compare «Riproduci dopo»; lasciata oltre la soglia, il brano va subito dopo quello attuale. */
@Composable
private fun SwipeToPlayNext(onSwipe: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val dx = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val swipe by rememberUpdatedState(onSwipe)
    val limit = with(LocalDensity.current) { 96.dp.toPx() }
    val past = dx.value >= limit
    LaunchedEffect(past) { if (past) haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
    Box(
        modifier.pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragEnd = {
                    if (dx.value >= limit) swipe()
                    scope.launch { dx.animateTo(0f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium)) }
                },
                onDragCancel = { scope.launch { dx.animateTo(0f) } },
            ) { change, delta ->
                change.consume()
                // Oltre la soglia la riga frena, come un elastico.
                val next = dx.value + if (dx.value > limit) delta * 0.3f else delta
                scope.launch { dx.snapTo(next.coerceIn(0f, limit * 1.6f)) }
            }
        },
    ) {
        val p = (dx.value / limit).coerceIn(0f, 1f)
        Row(
            Modifier.matchParentSize().padding(horizontal = 10.dp).clip(RoundedCornerShape(18.dp))
                .background(DF.Primary.copy(alpha = 0.22f * p)).padding(start = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.QueuePlayNext, "Riproduci dopo", tint = DF.Primary,
                modifier = Modifier.size(24.dp).graphicsLayer { alpha = p; scaleX = 0.6f + 0.4f * p + if (past) 0.15f else 0f; scaleY = scaleX },
            )
            Gap(w = 10.dp)
            Text("Riproduci dopo", style = Type.titleM.copy(color = DF.Primary), modifier = Modifier.graphicsLayer { alpha = p })
        }
        Box(Modifier.graphicsLayer { translationX = dx.value }) { content() }
    }
}

// ---------- Dettaglio album e libro ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlbumDetail(hub: Hub, album: Album, book: Boolean) {
    val accent = rememberAccent(album.cover)
    val playingId = hub.currentTrack?.id
    val playlist = album.key.takeIf { it.startsWith("pl:") }
    val (chapter, done) = if (book) hub.progress(album) else 0 to 0f
    val pop = remember { Animatable(0f) }
    LaunchedEffect(album.key) { pop.animateTo(1f, tween(620, easing = Motion.Letter)) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = listBottom)) {
        item {
            Box {
                HeroBackdrop(album.cover, album.title, accent, Modifier.matchParentSize())
                Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = pagePad), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        BackButton { if (book) hub.openBook = null else hub.openAlbum = null }
                    }
                    Artwork(
                        album.cover, album.title,
                        Modifier.graphicsLayer { alpha = pop.value; scaleX = 0.86f + 0.14f * pop.value; scaleY = scaleX }
                            .then(if (book) Modifier.size(190.dp, 244.dp) else Modifier.size(230.dp)),
                        RoundedCornerShape(26.dp),
                    )
                    Gap(h = 22.dp)
                    Text(album.title, style = Type.displayS.copy(textAlign = TextAlign.Center), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Gap(h = 6.dp)
                    // Artisti e playlist hanno come sottotitolo il numero di brani, già scritto sotto.
                    if (album.isAlbum || album.key.startsWith("folder:")) {
                        Text(album.artist, style = Type.titleM.copy(color = accent, textAlign = TextAlign.Center))
                        Gap(h = 4.dp)
                    }
                    Text(
                        "${album.tracks.size} ${if (book) "capitoli" else if (album.tracks.size == 1) "brano" else "brani"} · ${formatLong(album.durationMs)}",
                        style = Type.bodyM,
                    )
                    if (book && done > 0f) {
                        Gap(h = 16.dp)
                        ProgressLine(done, accent = accent)
                        Gap(h = 6.dp)
                        Text("${(done * 100).roundToInt()}% ascoltato", style = Type.bodyS)
                    }
                    Gap(h = 20.dp)
                    if (album.tracks.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GoldButton(
                            when {
                                !book -> "Riproduci"
                                done > 0f -> "Riprendi dal capitolo ${chapter + 1}"
                                else -> "Inizia ad ascoltare"
                            },
                            Icons.Rounded.PlayArrow, Modifier.weight(1f), accent = accent,
                        ) { if (book) hub.playBook(album) else hub.playSongs(album.tracks, 0) }
                        if (!book) GoldButton("Casuale", Icons.Rounded.Shuffle, Modifier.weight(1f), filled = false) {
                            hub.playSongs(album.tracks, Random.nextInt(album.tracks.size), shuffled = true)
                        }
                    }
                    Gap(h = 12.dp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (album.isAlbum) {
                            OfflineChip(hub, album, accent)
                            Chip(if (book) "Sposta nella musica" else "È un audiolibro", false, if (book) Icons.Rounded.MusicNote else Icons.Rounded.AutoStories) {
                                if (book) hub.moveToMusic(album) else hub.moveToBooks(album)
                            }
                        } else if (playlist != null) {
                            var sure by remember(album.key) { mutableStateOf(false) }
                            Chip(if (sure) "Tocca di nuovo per eliminare" else "Elimina playlist", sure, Icons.Rounded.Delete, DF.Error) {
                                if (sure) hub.deletePlaylist(album) else sure = true
                            }
                        }
                    }
                    if (playlist != null && album.tracks.isEmpty()) {
                        Gap(h = 18.dp)
                        Text("Playlist vuota. Tieni premuto un brano e scegli «${album.title}» per aggiungerlo.", style = Type.bodyM.copy(textAlign = TextAlign.Center))
                    }
                    Gap(h = 22.dp)
                }
            }
        }
        // In una playlist lo stesso brano può esserci due volte: la chiave è la posizione.
        itemsIndexed(album.tracks, key = { i, it -> if (playlist != null) "$i" else it.id }) { i, t ->
            if (book) TrackLine(hub, album, i, t, t.id == playingId, true, chapter, done, accent, Modifier.reveal(i))
            else SwipeToPlayNext({ hub.playNext(t) }, Modifier.reveal(i)) {
                TrackLine(hub, album, i, t, t.id == playingId, false, chapter, done, accent, Modifier, onLongPress = { hub.trackMenu = t to playlist })
            }
        }
    }
}

/** La copertina sfocata, con un alone dell'accento, che sfuma nel fondo. */
@Composable
private fun HeroBackdrop(track: Track?, seed: String, accent: Color, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(RectangleShape).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
            drawContent()
            drawRect(Brush.verticalGradient(0.6f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
        },
    ) {
        if (track != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Artwork(track, seed, Modifier.fillMaxSize().graphicsLayer { alpha = 0.55f }.blur(60.dp), RectangleShape)
        }
        Box(
            Modifier.fillMaxSize().drawBehind {
                drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.22f), Color.Transparent), Offset(size.width / 2, size.height * 0.3f), size.width * 0.9f), size.width * 0.9f, Offset(size.width / 2, size.height * 0.3f))
                drawRect(Brush.verticalGradient(0f to DF.Bg.copy(alpha = 0.35f), 1f to DF.Bg.copy(alpha = 0.8f)))
            },
        )
    }
}

@Composable
private fun BackButton(onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).bouncy(pressedScale = 0.92f, onClick = onClick).clip(CircleShape).background(DF.Surface.copy(alpha = 0.8f)).border(1.dp, DF.Line, CircleShape),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Indietro", tint = DF.Text) }
}

@Composable
private fun TrackLine(
    hub: Hub, album: Album, i: Int, t: Track, current: Boolean, book: Boolean, chapter: Int, done: Float, accent: Color,
    modifier: Modifier, onLongPress: (() -> Unit)? = null,
) {
    Row(
        modifier.padding(horizontal = 10.dp).fillMaxWidth()
            .bouncy(onLongPress, 0.97f) { if (book) hub.playBook(album, i) else hub.playSongs(album.tracks, i) }
            .clip(RoundedCornerShape(18.dp)).background(if (current) accent.copy(alpha = 0.14f) else Color.Transparent)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(34.dp), contentAlignment = Alignment.CenterStart) {
            when {
                current -> EqBars(hub.isPlaying, accent)
                book && done > 0f && i < chapter -> Icon(Icons.Rounded.Check, "Ascoltato", tint = accent, modifier = Modifier.size(18.dp))
                else -> Text("${i + 1}", style = Type.bodyM)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(t.title, style = Type.titleM.copy(color = if (current) accent else DF.Text), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!book && t.artist != album.artist) Text(t.artist, style = Type.bodyS, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Gap(w = 10.dp)
        Text(formatTime(t.durationMs), style = Type.bodyS)
    }
}

// ---------- Audiolibri ----------

@Composable
fun BooksScreen(hub: Hub) {
    val grid = rememberLazyGridState()
    AnimatedContent(hub.openBook, contentKey = { it?.key }, transitionSpec = detailTransition { it != null }, label = "books") { book ->
        if (book == null) BooksHome(hub, grid) else AlbumDetail(hub, book, book = true)
    }
}

@Composable
private fun BooksHome(hub: Hub, grid: LazyGridState) {
    val books = hub.library.books
    if (!hub.loaded) return Loading(hub)
    if (books.isEmpty()) return EmptyState(
        hub, Icons.Rounded.AutoStories,
        "Nessun audiolibro, per ora",
        "Metti i libri nella cartella Audiobooks o Audiolibri del telefono. Oppure apri un album nella sezione Musica e tocca «È un audiolibro».",
    )
    val last = books.firstOrNull { it.key == hub.prefs.lastBook }
    LazyVerticalGrid(
        GridCells.Fixed(2), Modifier.fillMaxSize().statusBarsPadding(), grid,
        contentPadding = PaddingValues(bottom = listBottom),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(span = { GridItemSpan(2) }) {
            Column {
                Header(hub)
                Column(Modifier.padding(horizontal = pagePad)) {
                    AnimatedHeadline("I tuoi audiolibri", "audiolibri")
                    Gap(h = 8.dp)
                    Text("${books.size} ${if (books.size == 1) "libro" else "libri"} · ${formatLong(books.sumOf { it.durationMs })} di ascolto", style = Type.bodyM)
                }
            }
        }
        if (last != null) item(span = { GridItemSpan(2) }) { ContinueCard(hub, last, Modifier.padding(horizontal = pagePad)) }
        item(span = { GridItemSpan(2) }) { SectionHeader("Libreria", "Tieni premuto un libro per spostarlo nella musica", Modifier.padding(horizontal = pagePad).padding(top = 8.dp)) }
        itemsIndexed(books, key = { _, it -> it.key }) { i, book ->
            val (_, done) = hub.progress(book)
            Column(
                Modifier.padding(start = if (i % 2 == 0) pagePad else 7.dp, end = if (i % 2 == 0) 7.dp else pagePad).reveal(i)
                    .bouncy(onLongPress = { hub.moveToMusic(book) }, pressedScale = 0.95f) { hub.openBook = book }
                    .card(20.dp).padding(10.dp),
            ) {
                Artwork(book.cover, book.title, Modifier.fillMaxWidth().aspectRatio(0.82f), RoundedCornerShape(14.dp))
                Gap(h = 10.dp)
                // Altezza da due righe di titolo e autore: le card della stessa riga restano alte uguali.
                Column(Modifier.height(with(LocalDensity.current) { (Type.titleM.lineHeight * 2).toDp() + Type.bodyS.lineHeight.toDp() } + 2.dp)) {
                    Text(book.title, style = Type.titleM, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(book.artist, style = Type.bodyS, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Gap(h = 8.dp)
                Box(Modifier.height(16.dp), contentAlignment = Alignment.CenterStart) {
                    if (done > 0f) ProgressLine(done) else Text(formatLong(book.durationMs), style = Type.bodyS)
                }
            }
        }
    }
}

@Composable
private fun ContinueCard(hub: Hub, book: Album, modifier: Modifier) {
    val (chapter, done) = hub.progress(book)
    val live = hub.isBook && hub.isPlaying && hub.currentTrack?.albumId?.toString() == book.key
    Row(
        modifier.fillMaxWidth().bouncy(pressedScale = 0.97f) { hub.openBook = book }.card().padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(book.cover, book.title, Modifier.size(92.dp, 116.dp), RoundedCornerShape(16.dp))
        Gap(w = 16.dp)
        Column(Modifier.weight(1f)) {
            Pill("Continua ad ascoltare")
            Gap(h = 8.dp)
            Text(book.title, style = Type.titleL, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("Capitolo ${chapter + 1} di ${book.tracks.size}", style = Type.bodyM)
            Gap(h = 10.dp)
            ProgressLine(done)
        }
        Gap(w = 14.dp)
        PlayButton(live, DF.Primary, 52.dp) { if (live) hub.toggle() else hub.playBook(book) }
    }
}

@Composable
private fun Loading(hub: Hub) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Header(hub)
        Column(Modifier.padding(horizontal = pagePad), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.fillMaxWidth(0.7f).height(40.dp).clip(RoundedCornerShape(14.dp)).shimmer())
            Box(Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(16.dp)).shimmer())
            repeat(6) { Box(Modifier.fillMaxWidth().height(66.dp).clip(RoundedCornerShape(20.dp)).shimmer()) }
        }
    }
}

@Composable
private fun EmptyState(hub: Hub, icon: ImageVector, title: String, text: String) {
    val y by rememberInfiniteTransition(label = "float").animateFloat(-4f, 4f, infiniteRepeatable(tween(3200, easing = Motion.Standard), RepeatMode.Reverse), label = "floatY")
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Header(hub)
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 36.dp).padding(bottom = 110.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.graphicsLayer { translationY = y.dp.toPx() }.size(96.dp).card(), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = DF.Primary, modifier = Modifier.size(44.dp))
            }
            Gap(h = 22.dp)
            Text(title, style = Type.headlineS, textAlign = TextAlign.Center)
            Gap(h = 8.dp)
            Text(text, style = Type.bodyM.copy(textAlign = TextAlign.Center))
        }
    }
}

// ---------- Mini lettore ----------

@Composable
fun MiniPlayer(hub: Hub) {
    val t = hub.currentTrack ?: return
    val frac = if (hub.duration > 0) hub.position.toFloat() / hub.duration else 0f
    Box(
        Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(70.dp)
            .bouncy(pressedScale = 0.97f) { hub.playerOpen = true }.card(22.dp)
            .pointerInput(Unit) { detectVerticalDragGestures { _, dy -> if (dy < -12) hub.playerOpen = true } },
    ) {
        Row(Modifier.fillMaxSize().padding(start = 10.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(t, t.album, Modifier.size(48.dp), RoundedCornerShape(14.dp))
            Gap(w = 12.dp)
            AnimatedContent(
                t.id, Modifier.weight(1f), label = "miniTitle",
                transitionSpec = { (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut()) },
            ) { id ->
                val shown = hub.library.byId[id] ?: t
                Column {
                    Text(shown.title, style = Type.titleM, maxLines = 1, modifier = Modifier.basicMarquee())
                    Text(if (hub.isBook) shown.album else shown.artist, style = Type.bodyS, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (hub.isBook) IconBtn(Icons.Rounded.Replay30, "Indietro 30 secondi", size = 42.dp) { hub.skip(-30_000) } else Gap(w = 10.dp)
            PlayButton(hub.isPlaying, DF.Primary, 44.dp) { hub.toggle() }
            if (hub.isBook) IconBtn(Icons.Rounded.Forward30, "Avanti 30 secondi", size = 42.dp) { hub.skip(30_000) }
            else IconBtn(Icons.Rounded.SkipNext, "Successivo") { hub.next() }
        }
        Box(Modifier.align(Alignment.BottomStart).padding(horizontal = 22.dp).fillMaxWidth(frac.coerceIn(0f, 1f)).height(2.dp).clip(CircleShape).background(DF.Primary))
    }
}

// ---------- Lettore a schermo intero ----------

@Composable
fun FullPlayer(hub: Hub) {
    val t = hub.currentTrack
    val seed = t?.album ?: "D Music"
    val accent = rememberAccent(t)
    val book = hub.isBook
    var drag by remember { mutableFloatStateOf(0f) }
    val dragAnim by animateFloatAsState(drag, spring(stiffness = Spring.StiffnessMediumLow), label = "drag")
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { translationY = dragAnim; alpha = 1f - (dragAnim / 2400f).coerceIn(0f, 0.4f) }
            .background(DF.Bg)
            // Ferma i tocchi: sotto c'è la pagina.
            .pointerInput(Unit) { detectTapGestures { } }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = { if (drag > 260f) hub.playerOpen = false; drag = 0f },
                    onDragCancel = { drag = 0f },
                ) { _, dy -> drag = (drag + dy).coerceAtLeast(0f) }
            },
    ) {
        HeroBackdrop(t, seed, accent, Modifier.fillMaxSize())
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = pagePad),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn(Icons.Rounded.KeyboardArrowDown, "Chiudi", size = 48.dp) { hub.playerOpen = false }
                // Tanti tasti a destra quanti a sinistra: il titolo resta al centro.
                if (!book) Gap(w = 44.dp)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Pill(if (book) "Audiolibro" else "In riproduzione", accent)
                    Gap(h = 4.dp)
                    Text(t?.album ?: "", style = Type.bodyS.copy(color = DF.Text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!book) IconBtn(Icons.AutoMirrored.Rounded.QueueMusic, "Coda") { hub.queueOpen = true }
                IconBtn(Icons.Rounded.Stop, if (book) "Ferma l'audiolibro" else "Ferma la musica", size = 48.dp) { hub.stop() }
            }
            // La copertina prende lo spazio che resta, così i comandi stanno sempre interi anche su schermi bassi.
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
                if (book) {
                    val h = minOf(maxHeight, maxWidth / 0.82f, 400.dp)
                    BookCover(t, seed, hub.isPlaying, accent, Modifier.size(h * 0.82f, h))
                } else Vinyl(t, seed, hub.isPlaying, accent, Modifier.size(minOf(maxWidth, maxHeight, 360.dp)))
            }
            AnimatedContent(
                t?.id,
                transitionSpec = { (slideInHorizontally(tween(460, easing = Motion.Reveal)) { it / 4 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 4 } + fadeOut()) },
                label = "title",
            ) { id ->
                val shown = id?.let { hub.library.byId[it] } ?: t
                Column(Modifier.fillMaxWidth()) {
                    Text(shown?.title ?: "", style = Type.headlineM, maxLines = 1, modifier = Modifier.basicMarquee())
                    Gap(h = 2.dp)
                    Text(
                        if (book) "${shown?.artist} · capitolo ${hub.index + 1} di ${hub.count}" else shown?.artist ?: "",
                        style = Type.bodyL, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Gap(h = 14.dp)
            WaveSeek(hub.position, hub.duration, t?.id?.toString() ?: seed, hub.isPlaying, accent) { hub.seekTo((it * hub.duration).toLong()) }
            Row(Modifier.fillMaxWidth()) {
                Text(formatTime(hub.position), style = Type.bodyS)
                Spacer(Modifier.weight(1f))
                Text("-" + formatTime(hub.duration - hub.position), style = Type.bodyS)
            }
            Gap(h = 14.dp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                if (book) {
                    IconBtn(Icons.Rounded.Replay30, "Indietro 30 secondi", size = 52.dp) { hub.skip(-30_000) }
                    IconBtn(Icons.Rounded.SkipPrevious, "Capitolo precedente", size = 52.dp) { hub.previous() }
                    PlayButton(hub.isPlaying, accent, 80.dp) { hub.toggle() }
                    IconBtn(Icons.Rounded.SkipNext, "Capitolo successivo", size = 52.dp) { hub.next() }
                    IconBtn(Icons.Rounded.Forward30, "Avanti 30 secondi", size = 52.dp) { hub.skip(30_000) }
                } else {
                    IconBtn(Icons.Rounded.Shuffle, "Casuale", if (hub.shuffle) accent else DF.Muted, 48.dp) { hub.toggleShuffle() }
                    IconBtn(Icons.Rounded.SkipPrevious, "Precedente", size = 58.dp) { hub.previous() }
                    PlayButton(hub.isPlaying, accent, 80.dp) { hub.toggle() }
                    IconBtn(Icons.Rounded.SkipNext, "Successivo", size = 58.dp) { hub.next() }
                    IconBtn(
                        if (hub.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Ripeti",
                        if (hub.repeat != Player.REPEAT_MODE_OFF) accent else DF.Muted, 48.dp,
                    ) { hub.cycleRepeat() }
                }
            }
            Gap(h = 20.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (book || hub.speed != 1f) Chip("%.2f".format(hub.speed).trimEnd('0').trimEnd(',', '.').replace(".", ",") + "×", hub.speed != 1f, Icons.Rounded.Speed, accent) { hub.cycleSpeed() }
                if (book) Chip("${(hub.boost * 100).roundToInt()}%", hub.boost > 1f, Icons.AutoMirrored.Rounded.VolumeUp, accent) { hub.cycleBoost() }
                SleepChip(hub, accent)
            }
            Gap(h = 18.dp)
        }
    }
}

@Composable
private fun SleepChip(hub: Hub, accent: Color) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(hub.sleepAt) {
        while (hub.sleepAt != null) {
            now = SystemClock.elapsedRealtime()
            delay(1000)
        }
    }
    val left = hub.sleepAt?.let { ((it - now) / 60000).toInt() + 1 }
    Chip(if (left == null) "Timer" else "$left min", left != null, Icons.Rounded.Bedtime, accent) { hub.cycleSleep() }
}

/** Il disco: copertina al centro che gira mentre suona, solchi e un riflesso fermo. */
@Composable
private fun Vinyl(t: Track?, seed: String, playing: Boolean, accent: Color, modifier: Modifier) {
    var angle by remember { mutableFloatStateOf(0f) }
    val still = animationsOff()
    LaunchedEffect(playing) {
        if (!playing || still) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { n ->
                angle = (angle + (n - last) / 1e9f * 30f) % 360f
                last = n
            }
        }
    }
    val scale by animateFloatAsState(if (playing) 1f else 0.9f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow), label = "vinyl")
    Box(modifier.graphicsLayer { scaleX = scale; scaleY = scale }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.30f), Color.Transparent), radius = r * 1.15f), r * 1.15f)
            drawCircle(DF.BgElevated, r * 0.98f)
            for (i in 0..26) drawCircle(DF.Secondary.copy(alpha = if (i % 4 == 0) 0.09f else 0.04f), r * (0.46f + i * 0.019f), style = Stroke(1.2f))
            // Riflessi fermi della luce sul vinile: due spicchi sfumati.
            // Tre spicchi sovrapposti sempre più stretti: il bordo del riflesso risulta sfumato.
            for (center in listOf(-45f, 135f)) for (sweep in listOf(40f, 26f, 12f)) {
                drawArc(
                    Brush.radialGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.035f), Color.Transparent), radius = r),
                    center - sweep / 2, sweep, true,
                )
            }
            drawCircle(DF.LineStrong, r * 0.98f, style = Stroke(1.dp.toPx()))
        }
        Artwork(t, seed, Modifier.fillMaxSize(0.42f).graphicsLayer { rotationZ = angle }, CircleShape)
        Box(Modifier.size(12.dp).clip(CircleShape).background(DF.Bg).border(2.dp, accent, CircleShape))
    }
}

/** Il libro: copertina con dorso e un leggero respiro mentre legge. */
@Composable
private fun BookCover(t: Track?, seed: String, playing: Boolean, accent: Color, modifier: Modifier) {
    val tr = rememberInfiniteTransition(label = "breath")
    val breath by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(2600), RepeatMode.Reverse), label = "breathP")
    val on by animateFloatAsState(if (playing) 1f else 0f, tween(500), label = "on")
    Box(
        modifier.graphicsLayer {
            val s = 0.94f + 0.04f * on + 0.02f * breath * on
            scaleX = s; scaleY = s
            rotationY = -6f * on
            cameraDistance = 30f * density
        }.drawBehind {
            drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.22f + 0.12f * breath * on), Color.Transparent)), size.maxDimension * 0.75f)
        },
    ) {
        Artwork(t, seed, Modifier.fillMaxSize(), RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp, topEnd = 26.dp, bottomEnd = 26.dp))
        Box(
            Modifier.matchParentSize().clip(RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp, topEnd = 26.dp, bottomEnd = 26.dp))
                .background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.4f), 0.05f to Color.White.copy(alpha = 0.15f), 0.1f to Color.Transparent, 0.9f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.2f))),
        )
    }
}

/** Barra di avanzamento a onda: si tocca o si trascina, le barre ondeggiano mentre suona. */
@Composable
private fun WaveSeek(position: Long, duration: Long, seed: String, playing: Boolean, accent: Color, onSeek: (Float) -> Unit) {
    val bars = remember(seed) { val r = Random(seed.hashCode()); List(46) { 0.22f + r.nextFloat() * 0.78f } }
    var dragFrac by remember { mutableStateOf<Float?>(null) }
    val frac = dragFrac ?: if (duration > 0) position.toFloat() / duration else 0f
    val t = rememberInfiniteTransition(label = "wave")
    val wob by t.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "wob")
    val live by animateFloatAsState(if (playing) 1f else 0f, tween(500), label = "live")
    val seek by rememberUpdatedState(onSeek)
    Canvas(
        Modifier.fillMaxWidth().height(64.dp)
            .semantics {
                contentDescription = "Avanzamento"
                progressBarRangeInfo = ProgressBarRangeInfo(frac.coerceIn(0f, 1f), 0f..1f)
                setProgress { seek(it.coerceIn(0f, 1f)); true }
            }
            .pointerInput(Unit) { detectTapGestures { seek((it.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { dragFrac = (it.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = { dragFrac?.let { seek(it) }; dragFrac = null },
                    onDragCancel = { dragFrac = null },
                ) { change, _ -> dragFrac = (change.position.x / size.width).coerceIn(0f, 1f) }
            },
    ) {
        val n = bars.size
        val gap = size.width / n
        val w = gap * 0.52f
        val mid = size.height / 2
        val brush = Brush.horizontalGradient(listOf(accent, lerp(accent, DF.PrimaryStrong, 0.35f)), 0f, size.width)
        bars.forEachIndexed { i, h ->
            val x = gap * (i + 0.5f)
            val wave = 1f + 0.22f * live * sin(wob + i * 0.5f)
            val bh = (size.height * 0.8f * h * wave).coerceIn(w, size.height)
            val played = (i + 0.5f) / n <= frac
            if (played) drawLine(brush, Offset(x, mid - bh / 2), Offset(x, mid + bh / 2), w, StrokeCap.Round)
            else drawLine(DF.Secondary.copy(alpha = 0.18f), Offset(x, mid - bh / 2), Offset(x, mid + bh / 2), w, StrokeCap.Round)
        }
        dragFrac?.let { drawCircle(DF.Text, w * 1.4f, Offset(size.width * it, mid)) }
    }
}

// ---------- Foglio dal basso: menu del brano e coda ----------

private val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

@Composable
private fun Sheet(onDismiss: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).pointerInput(Unit) { detectTapGestures { onDismiss() } }) {
        Column(
            modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .clip(sheetShape).background(DF.BgElevated).border(1.dp, DF.Line, sheetShape)
                .pointerInput(Unit) { detectTapGestures { } }
                .imePadding().navigationBarsPadding().padding(top = 12.dp),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 4.dp).clip(CircleShape).background(DF.LineStrong))
            content()
        }
    }
}

@Composable
private fun MenuLine(icon: ImageVector, text: String, tint: Color = DF.Text, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().bouncy(pressedScale = 0.97f, onClick = onClick).padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        Gap(w = 16.dp)
        Text(text, style = Type.titleM.copy(color = tint))
    }
}

/** Tenendo premuto un brano: coda, playlist, album e artista. */
@Composable
fun TrackMenu(hub: Hub) {
    val (t, fromPlaylist) = hub.trackMenu ?: return
    fun done() { hub.trackMenu = null }
    Sheet(::done) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 16.dp)) {
            Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(t, t.album, Modifier.size(54.dp), RoundedCornerShape(14.dp))
                Gap(w = 14.dp)
                Column(Modifier.weight(1f)) {
                    Text(t.title, style = Type.titleM, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(t.artist, style = Type.bodyM, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Gap(h = 10.dp)
            MenuLine(Icons.Rounded.QueuePlayNext, "Riproduci dopo", DF.Primary) { hub.playNext(t); done() }
            MenuLine(Icons.Rounded.AddToQueue, "Aggiungi in coda") { hub.addToQueue(t); done() }
            hub.group(t.albumId.toString())?.let { album ->
                MenuLine(Icons.Rounded.Album, "Vai all'album") { hub.section = Section.Music; hub.openAlbum = album; hub.playerOpen = false; done() }
            }
            hub.group("artist:${t.artist}")?.let { artist ->
                MenuLine(Icons.Rounded.Person, "Vai all'artista") { hub.section = Section.Music; hub.openAlbum = artist; hub.playerOpen = false; done() }
            }
            if (fromPlaylist != null) {
                MenuLine(Icons.Rounded.RemoveCircleOutline, "Togli dalla playlist", DF.Error) { hub.removeFromPlaylist(fromPlaylist, t); done() }
            }
            Text("Aggiungi a una playlist", style = Type.titleL, modifier = Modifier.padding(start = 14.dp, top = 14.dp, bottom = 10.dp))
            if (hub.playlists.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 8.dp)) {
                    items(hub.playlists, key = { it.key }) { p -> Chip(p.title, false, Icons.AutoMirrored.Rounded.QueueMusic) { hub.addToPlaylist(p.title, t); done() } }
                }
                Gap(h = 10.dp)
            }
            NewPlaylistRow(hub, "Nuova playlist", t, Modifier.padding(horizontal = 8.dp), ::done)
        }
    }
}

/** La coda: brano attuale e quelli che seguono, da toccare, togliere e riordinare. */
@Composable
fun QueueSheet(hub: Hub) {
    val now = hub.queue.getOrNull(hub.index)?.let { hub.trackOf(it) }
    val rowH = 66.dp
    val rowPx = with(LocalDensity.current) { rowH.toPx() }
    // Il riordino segue la coda com'è messa: con il casuale l'ordine di ascolto è un altro, quindi niente maniglie.
    val canMove = !hub.shuffle
    var dragFrom by remember { mutableStateOf<Int?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val up = hub.upcoming
    val dragTo = dragFrom?.let { from -> (from + (dragY / rowPx).roundToInt()).coerceIn(0, up.lastIndex) }
    Sheet({ hub.queueOpen = false }, Modifier.fillMaxHeight(0.86f)) {
        Row(Modifier.padding(start = 24.dp, end = 16.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Coda", style = Type.headlineM)
                Text(
                    "${up.size} ${if (up.size == 1) "brano" else "brani"} a seguire · ${formatLong(up.sumOf { hub.trackOf(hub.queue[it])?.durationMs ?: 0L })}",
                    style = Type.bodyM,
                )
            }
            if (up.isNotEmpty()) Chip("Svuota", false, Icons.Rounded.ClearAll) { hub.clearUpcoming() }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = 24.dp)) {
            if (now != null) item {
                Text("In riproduzione", style = Type.titleL, modifier = Modifier.padding(start = 14.dp, top = 10.dp, bottom = 6.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(DF.Primary.copy(alpha = 0.14f)).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(now, now.album, Modifier.size(46.dp), RoundedCornerShape(14.dp))
                    Gap(w = 14.dp)
                    Column(Modifier.weight(1f)) {
                        Text(now.title, style = Type.titleM.copy(color = DF.Primary), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(now.artist, style = Type.bodyS, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    EqBars(hub.isPlaying, DF.Primary)
                }
            }
            item {
                Row(Modifier.padding(start = 14.dp, end = 6.dp, top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("A seguire", style = Type.titleL, modifier = Modifier.weight(1f))
                    if (!canMove && up.size > 1) Text("Togli il casuale per riordinare", style = Type.bodyS)
                }
                if (up.isEmpty()) Text(
                    "Niente in coda. Scorri un brano a destra per farlo partire dopo questo.",
                    style = Type.bodyM, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
            itemsIndexed(up) { pos, qi ->
                val t = hub.queue.getOrNull(qi)?.let { hub.trackOf(it) } ?: return@itemsIndexed
                val from = dragFrom
                val shift = when {
                    from == null || dragTo == null || pos == from -> 0f
                    pos in (from + 1)..dragTo -> -rowPx
                    pos in dragTo until from -> rowPx
                    else -> 0f
                }
                val shiftAnim by animateFloatAsState(shift, spring(stiffness = Spring.StiffnessMediumLow), label = "shift")
                val dragging = pos == from
                Row(
                    Modifier.height(rowH).fillMaxWidth()
                        .zIndex(if (dragging) 1f else 0f)
                        .graphicsLayer { translationY = if (dragging) dragY else shiftAnim; scaleX = if (dragging) 1.03f else 1f; scaleY = scaleX }
                        .bouncy(pressedScale = 0.97f) { hub.playAt(qi) }
                        .clip(RoundedCornerShape(18.dp)).background(if (dragging) DF.SurfaceHigher else Color.Transparent).padding(start = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(t, t.album, Modifier.size(46.dp), RoundedCornerShape(14.dp))
                    Gap(w = 14.dp)
                    Column(Modifier.weight(1f)) {
                        Text(t.title, style = Type.titleM, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(t.artist, style = Type.bodyS, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconBtn(Icons.Rounded.Close, "Togli dalla coda", DF.Muted, 40.dp) { hub.removeAt(qi) }
                    if (canMove) {
                        val position by rememberUpdatedState(pos)
                        Box(
                            Modifier.size(44.dp).pointerInput(Unit) {
                                detectVerticalDragGestures(
                                    onDragStart = { dragFrom = position; dragY = 0f },
                                    onDragEnd = {
                                        val f = dragFrom
                                        val to = f?.let { (it + (dragY / rowPx).roundToInt()).coerceIn(0, hub.upcoming.lastIndex) }
                                        if (f != null && to != null && to != f) hub.move(hub.upcoming[f], hub.upcoming[to])
                                        dragFrom = null; dragY = 0f
                                    },
                                    onDragCancel = { dragFrom = null; dragY = 0f },
                                ) { change, dy -> change.consume(); dragY += dy }
                            },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Rounded.DragHandle, "Trascina per spostare", tint = DF.Muted) }
                    }
                }
            }
        }
    }
}

// ---------- Info, aggiornamenti e server ----------

@Composable
fun InfoScreen(hub: Hub) {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxSize().statusBarsPadding().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = pagePad).padding(top = 18.dp, bottom = listBottom),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val draw = remember { Animatable(0f) }
        LaunchedEffect(Unit) { draw.animateTo(1f, tween(1100)) }
        Column(Modifier.reveal(0).fillMaxWidth().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Logo(draw.value, Modifier.size(84.dp))
            Gap(h = 12.dp)
            Text("D Music", style = Type.displayS)
            Gap(h = 6.dp)
            Pill("Versione ${Updater.currentVersion(context)}")
            Gap(h = 12.dp)
            Text(
                "Musica e audiolibri dal tuo telefono, in due mondi separati. Gli audiolibri ricordano dove eri rimasto.",
                style = Type.bodyM.copy(textAlign = TextAlign.Center),
            )
        }
        Column(Modifier.reveal(1).fillMaxWidth().card().padding(18.dp)) {
            SectionHeader("Aggiornamenti", "D Music si aggiorna da qui")
            Gap(h = 14.dp)
            val state = hub.update
            val (label, action) = when (state) {
                is UpdateState.Available -> "Aggiorna alla ${state.release.version}" to { hub.downloadUpdate() }
                is UpdateState.Downloading -> "Download ${(state.progress * 100).roundToInt()}%" to {}
                is UpdateState.Ready -> "Installa" to { Updater.install(context, state.file) }
                UpdateState.Checking -> "Controllo…" to {}
                UpdateState.UpToDate -> "Sei all'ultima versione" to { hub.checkUpdate(silent = false) }
                UpdateState.Idle -> "Controlla aggiornamenti" to { hub.checkUpdate(silent = false) }
            }
            val hot = state is UpdateState.Available || state is UpdateState.Ready
            GoldButton(
                label, if (state == UpdateState.UpToDate) Icons.Rounded.Check else if (hot || state is UpdateState.Downloading) Icons.Rounded.Download else Icons.Rounded.Refresh,
                Modifier.fillMaxWidth(), filled = hot, onClick = action,
            )
            if (state is UpdateState.Downloading) {
                Gap(h = 12.dp)
                ProgressLine(state.progress)
            }
            (state as? UpdateState.Available)?.release?.notes?.takeIf { it.isNotBlank() }?.let {
                Gap(h = 14.dp)
                Text(it.replace("#", "").replace("**", "").trim(), style = Type.bodyM)
            }
        }
        ServerSection(hub, Modifier.reveal(2).fillMaxWidth().card().padding(18.dp))
        VoiceSection(Modifier.reveal(3).fillMaxWidth().card().padding(18.dp))
        GoldButton("Codice su GitHub", Icons.Rounded.Code, Modifier.reveal(4).fillMaxWidth(), filled = false) {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/carellice/d-music")))
        }
    }
}

/** Info → Comandi vocali: cosa dire all'assistente e cosa aspettarsi. */
@Composable
private fun VoiceSection(modifier: Modifier) {
    Column(modifier) {
        SectionHeader("Comandi vocali", "Musica e audiolibri con Gemini o l'Assistente Google")
        Gap(h = 14.dp)
        Text("Di' «Hey Google», poi per esempio:", style = Type.bodyM)
        listOf(
            "«Metti Thriller su D Music»" to "Un brano, un artista, un album o una tua playlist",
            "«Metti l'audiolibro Dune su D Music»" to "Riparte da dove eri rimasto",
            "«Riprendi l'audiolibro su D Music»" to "L'ultimo che stavi ascoltando",
            "«Metti la musica su D Music»" to "Tutti i tuoi brani, in ordine casuale",
            "«Pausa», «Continua», «Prossimo brano»" to "Mentre D Music sta suonando",
        ).forEach { (say, does) ->
            Gap(h = 12.dp)
            Text(say, style = Type.labelL)
            Text(does, style = Type.bodyM)
        }
        Gap(h = 16.dp)
        Text(
            "L'assistente passa a D Music le parole che hai detto; D Music cerca il titolo più simile nella tua libreria e lo fa partire, anche ad app chiusa. " +
                "Di' sempre «su D Music», altrimenti può rispondere un'altra app. Se più cose hanno lo stesso nome, aggiungi «album», «playlist» o «audiolibro».",
            style = Type.bodyM,
        )
        Gap(h = 10.dp)
        Text(
            "Sul telefono è Gemini a decidere se passare la richiesta a D Music: se risponde che non può farlo, dipende da Google. " +
                "In auto passa da Android Auto: nelle sue impostazioni sviluppatore attiva «Origini sconosciute», così D Music compare.",
            style = Type.bodyM,
        )
    }
}

@Composable
fun Toast(text: String?, modifier: Modifier = Modifier) {
    AnimatedVisibility(text != null, modifier, enter = slideInVertically(spring(0.42f, 380f)) { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
        var last by remember { mutableStateOf("") }
        if (text != null) last = text
        val shape = RoundedCornerShape(18.dp)
        Text(
            last, style = Type.labelL.copy(textAlign = TextAlign.Center),
            modifier = Modifier.padding(horizontal = pagePad, vertical = 10.dp).clip(shape).background(DF.SurfaceHigher)
                .border(1.dp, DF.LineStrong, shape).padding(horizontal = 18.dp, vertical = 12.dp),
        )
    }
}
