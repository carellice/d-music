package app.dmusic

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.animation.scaleOut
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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.zIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private val listBottom = 150.dp

@Composable
fun IconBtn(icon: ImageVector, desc: String, tint: Color = Palette.text, size: Dp = 44.dp, onClick: () -> Unit) {
    Box(Modifier.size(size).clip(CircleShape).bouncy(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = tint, modifier = Modifier.size(size * 0.56f))
    }
}

/** Ingresso a cascata delle righe: le prime arrivano una dopo l'altra, dal basso. */
@Composable
fun Modifier.appear(index: Int): Modifier {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (index < 14) delay(index * 35L)
        anim.animateTo(1f, spring(Spring.DampingRatioLowBouncy, Spring.StiffnessLow))
    }
    return graphicsLayer {
        alpha = anim.value.coerceIn(0f, 1f)
        translationY = (1f - anim.value) * 60f
    }
}

// ---------- Barra in alto e selettore di sezione ----------

@Composable
fun Header(hub: Hub) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Logo(1f, Modifier.size(30.dp))
        Gap(w = 10.dp)
        Text("D Music", style = Type.title)
        Spacer(Modifier.weight(1f))
        Box {
            IconBtn(Icons.Rounded.Tune, "Info e aggiornamenti") { hub.infoOpen = true }
            if (hub.update is UpdateState.Available) {
                Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(9.dp).clip(CircleShape).background(Palette.amber))
            }
        }
    }
}

@Composable
fun SectionSwitch(hub: Hub, a: Color, b: Color) {
    BoxWithConstraints(
        Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(54.dp)
            .clip(CircleShape).background(Palette.panel.copy(alpha = 0.75f)).border(1.dp, Palette.line, CircleShape).padding(5.dp),
    ) {
        val half = maxWidth / 2
        val x by animateDpAsState(if (hub.section == Section.Music) 0.dp else half, spring(0.72f, 380f), label = "pill")
        Box(
            Modifier.offset(x = x).width(half).fillMaxHeight().clip(CircleShape)
                .background(Brush.horizontalGradient(listOf(a, b))),
        )
        Row(Modifier.fillMaxSize()) {
            listOf(Section.Music to (Icons.Rounded.GraphicEq to "Musica"), Section.Books to (Icons.Rounded.AutoStories to "Audiolibri")).forEach { (s, v) ->
                val on = hub.section == s
                val tint by androidx.compose.animation.animateColorAsState(if (on) Color.White else Palette.muted, label = "tab")
                Row(
                    Modifier.weight(1f).fillMaxHeight().clip(CircleShape).bouncy { hub.section = s },
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(v.first, null, tint = tint, modifier = Modifier.size(20.dp))
                    Gap(w = 8.dp)
                    Text(v.second, style = Type.name.copy(color = tint, fontWeight = FontWeight.Bold))
                }
            }
        }
    }
}

@Composable
fun UpdateBanner(hub: Hub) {
    val release = (hub.update as? UpdateState.Available)?.release
    AnimatedVisibility(release != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Row(
            Modifier.padding(horizontal = 20.dp).padding(bottom = 12.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(Brush.horizontalGradient(listOf(Palette.amber.copy(alpha = 0.25f), Palette.coral.copy(alpha = 0.2f))))
                .bouncy { hub.infoOpen = true }.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Download, null, tint = Palette.amber)
            Gap(w = 12.dp)
            Text("È uscita la versione ${release?.version}", style = Type.name, modifier = Modifier.weight(1f))
            Text("AGGIORNA", style = Type.label.copy(color = Palette.amber))
        }
    }
}

// ---------- Musica ----------

@Composable
fun MusicScreen(hub: Hub) {
    AnimatedContent(
        hub.openAlbum,
        contentKey = { it?.key },
        transitionSpec = {
            if (targetState != null) (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (scaleOut(targetScale = 0.94f) + fadeOut())
            else (scaleIn(initialScale = 0.94f) + fadeIn()) togetherWith (slideOutHorizontally { it / 3 } + fadeOut())
        },
        label = "music",
    ) { album ->
        if (album == null) MusicHome(hub) else AlbumDetail(hub, album, book = false)
    }
}

@Composable
private fun MusicHome(hub: Hub) {
    val (a, _) = Palette.accents(Section.Music)
    val lib = hub.library
    if (!hub.loaded) return Loading()
    if (lib.songs.isEmpty()) return EmptyState(
        Icons.Rounded.LibraryMusic,
        "Nessun brano trovato",
        "Copia la tua musica nella cartella Music del telefono: D Music la trova da sola.",
    )
    var query by rememberSaveable { mutableStateOf("") }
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
    LazyColumn(contentPadding = PaddingValues(bottom = listBottom)) {
        item {
            Column(Modifier.padding(horizontal = 20.dp).padding(top = 22.dp)) {
                Text("La tua musica", style = Type.hero)
                Text("${lib.songs.size} brani · ${lib.artists.size} artisti · ${lib.albums.size} album", style = Type.body)
                Gap(h = 16.dp)
                SearchField(query, "Cerca in ${tab.label.lowercase()}") { query = it }
            }
        }
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(MusicTab.entries) { t -> Chip(t.label, t == tab, a) { hub.musicTab = t } }
            }
        }
        if (tab == MusicTab.Songs) {
            item {
                Row(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("BRANI", style = Type.label)
                        Text("Scorri a destra: riproduci dopo · Tieni premuto: playlist e coda", style = Type.small)
                    }
                    Gap(w = 10.dp)
                    Chip("Casuale", true, a) { if (songs.isNotEmpty()) hub.playSongs(songs, Random.nextInt(songs.size), shuffled = true) }
                }
            }
            itemsIndexed(songs, key = { _, it -> it.id }) { i, t ->
                SongRow(hub, t, i, t.id == playingId, a) { hub.playSongs(songs, i) }
            }
        } else {
            if (tab == MusicTab.Playlists) item { NewPlaylistRow(hub, a) }
            itemsIndexed(groups, key = { _, it -> it.key }) { i, g -> GroupRow(hub, g, i, tab) }
            if (groups.isEmpty() && tab != MusicTab.Playlists) item {
                Text("Niente da mostrare", style = Type.body, modifier = Modifier.padding(20.dp))
            }
        }
    }
}

/** Una riga di artista, album, cartella o playlist. */
@Composable
private fun GroupRow(hub: Hub, g: Album, index: Int, tab: MusicTab) {
    val icon = when (tab) {
        MusicTab.Artists -> Icons.Rounded.Person
        MusicTab.Folders -> Icons.Rounded.Folder
        MusicTab.Playlists -> Icons.AutoMirrored.Rounded.QueueMusic
        else -> null
    }
    Row(
        Modifier.appear(index).padding(horizontal = 10.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .bouncy(onLongPress = if (g.isAlbum) ({ hub.moveToBooks(g) }) else null) { hub.openAlbum = g }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Artwork(g.tracks.firstOrNull(), g.title, Modifier.size(56.dp), if (tab == MusicTab.Artists) CircleShape else RoundedCornerShape(14.dp))
            if (icon != null && g.tracks.isEmpty()) Icon(icon, null, tint = Color.White, modifier = Modifier.size(24.dp))
        }
        Gap(w = 14.dp)
        Column(Modifier.weight(1f)) {
            Text(g.title, style = Type.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (tab == MusicTab.Albums) "${g.artist} · ${g.tracks.size} brani" else g.artist,
                style = Type.body, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (icon != null) Icon(icon, null, tint = Palette.muted, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun NewPlaylistRow(hub: Hub, accent: Color) {
    var name by rememberSaveable { mutableStateOf("") }
    Row(Modifier.padding(horizontal = 20.dp).padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { NameField(name, "Nome della nuova playlist") { name = it } }
        Gap(w = 10.dp)
        Chip("Crea", name.isNotBlank(), accent) { if (hub.addToPlaylist(name, null)) name = "" }
    }
}

@Composable
private fun NameField(value: String, hint: String, onChange: (String) -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(14.dp)).background(Palette.panel.copy(alpha = 0.8f))
            .border(1.dp, Palette.line, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) Text(hint, style = Type.body)
        BasicTextField(
            value, onChange, singleLine = true,
            textStyle = Type.name.copy(fontWeight = FontWeight.Normal),
            cursorBrush = SolidColor(Palette.coral),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun SearchField(value: String, hint: String, onChange: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(16.dp)).background(Palette.panel.copy(alpha = 0.8f))
            .border(1.dp, Palette.line, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = Palette.muted)
        Gap(w = 10.dp)
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(hint, style = Type.body)
            BasicTextField(
                value, onChange, singleLine = true,
                textStyle = Type.name.copy(fontWeight = FontWeight.Normal),
                cursorBrush = SolidColor(Palette.coral),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        AnimatedVisibility(value.isNotEmpty(), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
            IconBtn(Icons.Rounded.Close, "Cancella", Palette.muted, 34.dp) { onChange("") }
        }
    }
}

@Composable
private fun SongRow(hub: Hub, t: Track, index: Int, current: Boolean, accent: Color, playlist: String? = null, onClick: () -> Unit) {
    val bg by androidx.compose.animation.animateColorAsState(if (current) accent.copy(alpha = 0.13f) else Color.Transparent, label = "row")
    SwipeToPlayNext(accent, { hub.playNext(t) }, Modifier.appear(index)) {
        Row(
            Modifier.padding(horizontal = 10.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(bg)
                .bouncy(onLongPress = { hub.trackMenu = t to playlist }, onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(t, t.album, Modifier.size(50.dp), RoundedCornerShape(12.dp))
            Gap(w = 14.dp)
            Column(Modifier.weight(1f)) {
                Text(t.title, style = Type.name.copy(color = if (current) accent else Palette.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t.artist, style = Type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Gap(w = 10.dp)
            if (current) EqBars(hub.isPlaying, accent) else Text(formatTime(t.durationMs), style = Type.small)
        }
    }
}

/** Trascinando la riga verso destra compare «Riproduci dopo»; lasciata oltre la soglia, il brano va subito dopo quello attuale. */
@Composable
private fun SwipeToPlayNext(accent: Color, onSwipe: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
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
            Modifier.matchParentSize().padding(horizontal = 10.dp).clip(RoundedCornerShape(16.dp))
                .background(accent.copy(alpha = 0.22f * p)).padding(start = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.QueuePlayNext, "Riproduci dopo", tint = accent,
                modifier = Modifier.size(24.dp).graphicsLayer { alpha = p; scaleX = 0.6f + 0.4f * p + if (past) 0.15f else 0f; scaleY = scaleX },
            )
            Gap(w = 10.dp)
            Text("Riproduci dopo", style = Type.name.copy(color = accent), modifier = Modifier.graphicsLayer { alpha = p })
        }
        Box(Modifier.graphicsLayer { translationX = dx.value }) { content() }
    }
}

// ---------- Dettaglio album e libro ----------

@Composable
fun AlbumDetail(hub: Hub, album: Album, book: Boolean) {
    val (a, b) = Palette.accents(if (book) Section.Books else Section.Music)
    val (sa, _) = remember(album.title) { seedColors(album.title) }
    val playingId = hub.currentTrack?.id
    val playlist = album.key.takeIf { it.startsWith("pl:") }
    val (chapter, done) = if (book) hub.progress(album) else 0 to 0f
    val pop = remember { Animatable(0.7f) }
    LaunchedEffect(album.key) { pop.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow)) }
    LazyColumn(contentPadding = PaddingValues(bottom = listBottom)) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn(Icons.Rounded.ArrowBack, "Indietro") { if (book) hub.openBook = null else hub.openAlbum = null }
                Spacer(Modifier.weight(1f))
                if (album.isAlbum) {
                    OfflineChip(hub, album, a)
                    Gap(w = 8.dp)
                    Chip(if (book) "Sposta nella musica" else "È un audiolibro", false, a) {
                        if (book) hub.moveToMusic(album) else hub.moveToBooks(album)
                    }
                } else if (playlist != null) {
                    var sure by remember(album.key) { mutableStateOf(false) }
                    Chip(if (sure) "Tocca di nuovo per eliminare" else "Elimina playlist", sure, Palette.coral) {
                        if (sure) hub.deletePlaylist(album) else sure = true
                    }
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.padding(top = 8.dp).size(230.dp)
                        .graphicsLayer { scaleX = pop.value; scaleY = pop.value; alpha = ((pop.value - 0.7f) / 0.3f).coerceIn(0f, 1f) }
                        .drawBehind {
                            drawCircle(Brush.radialGradient(listOf(sa.copy(alpha = 0.55f), Color.Transparent)), size.minDimension * 0.9f)
                        },
                ) {
                    Artwork(album.cover, album.title, Modifier.fillMaxSize(), RoundedCornerShape(if (book) 18.dp else 30.dp))
                }
                Gap(h = 22.dp)
                Text(album.title, style = Type.hero.copy(fontSize = 28.sp, textAlign = TextAlign.Center), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Gap(h = 4.dp)
                // Artisti e playlist hanno come sottotitolo il numero di brani, già scritto sotto.
                if (album.isAlbum || album.key.startsWith("folder:")) {
                    Text(album.artist, style = Type.name.copy(color = a))
                    Gap(h = 4.dp)
                }
                Text(
                    "${album.tracks.size} ${if (book) "capitoli" else if (album.tracks.size == 1) "brano" else "brani"} · ${formatLong(album.durationMs)}",
                    style = Type.body,
                )
                if (book && done > 0f) {
                    Gap(h = 16.dp)
                    ProgressLine(done, a, b)
                    Gap(h = 6.dp)
                    Text("${(done * 100).roundToInt()}% ascoltato", style = Type.small)
                }
                Gap(h = 18.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.clip(CircleShape).background(Brush.horizontalGradient(listOf(a, b)))
                            .bouncy { if (book) hub.playBook(album) else hub.playSongs(album.tracks, 0) }
                            .padding(horizontal = 26.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, tint = Color.White)
                        Gap(w = 6.dp)
                        Text(
                            when {
                                !book -> "Riproduci"
                                done > 0f -> "Riprendi · cap. ${chapter + 1}"
                                else -> "Inizia ad ascoltare"
                            },
                            style = Type.name.copy(color = Color.White, fontWeight = FontWeight.Bold),
                        )
                    }
                    if (!book && album.tracks.isNotEmpty()) Chip("Casuale", false, a) { hub.playSongs(album.tracks, Random.nextInt(album.tracks.size), shuffled = true) }
                }
                Gap(h = 18.dp)
                if (playlist != null && album.tracks.isEmpty()) {
                    Text("Playlist vuota. Tieni premuto un brano e scegli «${album.title}» per aggiungerlo.", style = Type.body.copy(textAlign = TextAlign.Center))
                }
            }
        }
        // In una playlist lo stesso brano può esserci due volte: la chiave è la posizione.
        itemsIndexed(album.tracks, key = { i, it -> if (playlist != null) "$i" else it.id }) { i, t ->
            if (book) TrackLine(hub, album, i, t, t.id == playingId, true, chapter, done, a, Modifier.appear(i))
            else SwipeToPlayNext(a, { hub.playNext(t) }, Modifier.appear(i)) {
                TrackLine(hub, album, i, t, t.id == playingId, false, chapter, done, a, Modifier, onLongPress = { hub.trackMenu = t to playlist })
            }
        }
    }
}

@Composable
private fun TrackLine(
    hub: Hub, album: Album, i: Int, t: Track, current: Boolean, book: Boolean, chapter: Int, done: Float, a: Color,
    modifier: Modifier, onLongPress: (() -> Unit)? = null,
) {
            Row(
                modifier.padding(horizontal = 10.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(if (current) a.copy(alpha = 0.13f) else Color.Transparent)
                    .bouncy(onLongPress = onLongPress) { if (book) hub.playBook(album, i) else hub.playSongs(album.tracks, i) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(30.dp), contentAlignment = Alignment.CenterStart) {
                    when {
                        current -> EqBars(hub.isPlaying, a)
                        book && done > 0f && i < chapter -> Icon(Icons.Rounded.Check, "Ascoltato", tint = a, modifier = Modifier.size(18.dp))
                        else -> Text("${i + 1}", style = Type.small)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(t.title, style = Type.name.copy(color = if (current) a else Palette.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (!book && t.artist != album.artist) Text(t.artist, style = Type.small, maxLines = 1)
                }
                Text(formatTime(t.durationMs), style = Type.small)
            }
}

// ---------- Audiolibri ----------

@Composable
fun BooksScreen(hub: Hub) {
    AnimatedContent(
        hub.openBook,
        contentKey = { it?.key },
        transitionSpec = {
            if (targetState != null) (slideInVertically { it / 4 } + fadeIn()) togetherWith (scaleOut(targetScale = 0.94f) + fadeOut())
            else (scaleIn(initialScale = 0.94f) + fadeIn()) togetherWith (slideOutVertically { it / 4 } + fadeOut())
        },
        label = "books",
    ) { book ->
        if (book == null) BooksHome(hub) else AlbumDetail(hub, book, book = true)
    }
}

@Composable
private fun BooksHome(hub: Hub) {
    val (a, b) = Palette.accents(Section.Books)
    val books = hub.library.books
    if (!hub.loaded) return Loading()
    if (books.isEmpty()) return EmptyState(
        Icons.Rounded.AutoStories,
        "Nessun audiolibro, per ora",
        "Metti i libri nella cartella Audiobooks o Audiolibri del telefono. Oppure apri un album nella sezione Musica e tocca «È un audiolibro».",
    )
    val last = books.firstOrNull { it.key == hub.prefs.lastBook }
    LazyVerticalGrid(
        GridCells.Fixed(2),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = listBottom),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(span = { GridItemSpan(2) }) {
            Column(Modifier.padding(top = 22.dp)) {
                Text("I tuoi audiolibri", style = Type.hero)
                Text("${books.size} ${if (books.size == 1) "libro" else "libri"} · ${formatLong(books.sumOf { it.durationMs })} di ascolto", style = Type.body)
            }
        }
        if (last != null) item(span = { GridItemSpan(2) }) { ContinueCard(hub, last, a, b) }
        item(span = { GridItemSpan(2) }) { Text("LIBRERIA", style = Type.label) }
        itemsIndexed(books, key = { _, it -> it.key }) { i, book ->
            val (_, done) = hub.progress(book)
            Column(Modifier.appear(i).bouncy(onLongPress = { hub.moveToMusic(book) }) { hub.openBook = book }) {
                Box {
                    Artwork(book.cover, book.title, Modifier.fillMaxWidth().aspectRatio(0.78f), RoundedCornerShape(18.dp))
                    // Dorso del libro: una piega di luce sul lato sinistro.
                    Box(
                        Modifier.matchParentSize().clip(RoundedCornerShape(18.dp))
                            .background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.35f), 0.06f to Color.White.copy(alpha = 0.12f), 0.12f to Color.Transparent)),
                    )
                }
                Gap(h = 10.dp)
                Text(book.title, style = Type.name.copy(fontSize = 15.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(book.artist, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Gap(h = 8.dp)
                if (done > 0f) ProgressLine(done, a, b) else Text(formatLong(book.durationMs), style = Type.small.copy(color = b))
            }
        }
    }
}

@Composable
private fun ContinueCard(hub: Hub, book: Album, a: Color, b: Color) {
    val (chapter, done) = hub.progress(book)
    val live = hub.isBook && hub.isPlaying && hub.currentTrack?.albumId?.toString() == book.key
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
            .background(Brush.linearGradient(listOf(a.copy(alpha = 0.22f), b.copy(alpha = 0.12f))))
            .border(1.dp, Palette.line, RoundedCornerShape(26.dp))
            .bouncy { hub.openBook = book }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(book.cover, book.title, Modifier.size(96.dp, 120.dp), RoundedCornerShape(14.dp))
        Gap(w = 16.dp)
        Column(Modifier.weight(1f)) {
            Text("CONTINUA AD ASCOLTARE", style = Type.label.copy(color = a))
            Gap(h = 6.dp)
            Text(book.title, style = Type.name.copy(fontSize = 18.sp, fontWeight = FontWeight.ExtraBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("Capitolo ${chapter + 1} di ${book.tracks.size}", style = Type.body)
            Gap(h = 10.dp)
            ProgressLine(done, a, b)
        }
        Gap(w = 12.dp)
        PlayButton(live, a, b, 52.dp) { if (live) hub.toggle() else hub.playBook(book) }
    }
}

@Composable
private fun Loading() {
    val t = rememberInfiniteTransition(label = "load")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "loadP")
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Logo(p, Modifier.size(70.dp)) }
}

@Composable
private fun EmptyState(icon: ImageVector, title: String, text: String) {
    val t = rememberInfiniteTransition(label = "float")
    val y by t.animateFloat(-8f, 8f, infiniteRepeatable(tween(2200), RepeatMode.Reverse), label = "floatY")
    Column(Modifier.fillMaxSize().padding(36.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(
            Modifier.graphicsLayer { translationY = y }.size(96.dp).clip(RoundedCornerShape(30.dp)).background(Palette.panel)
                .border(1.dp, Palette.line, RoundedCornerShape(30.dp)),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = Palette.muted, modifier = Modifier.size(44.dp)) }
        Gap(h = 22.dp)
        Text(title, style = Type.title, textAlign = TextAlign.Center)
        Gap(h = 8.dp)
        Text(text, style = Type.body.copy(textAlign = TextAlign.Center))
    }
}

// ---------- Mini lettore ----------

@Composable
fun MiniPlayer(hub: Hub, modifier: Modifier = Modifier) {
    val t = hub.currentTrack ?: return
    val (a, b) = Palette.accents(if (hub.isBook) Section.Books else Section.Music)
    val frac = if (hub.duration > 0) hub.position.toFloat() / hub.duration else 0f
    Box(
        modifier.navigationBarsPadding().padding(12.dp).fillMaxWidth().height(70.dp)
            .clip(RoundedCornerShape(24.dp)).background(Palette.panel)
            .border(1.dp, Palette.line, RoundedCornerShape(24.dp))
            .bouncy { hub.playerOpen = true }
            .pointerInput(Unit) { detectVerticalDragGestures { _, dy -> if (dy < -12) hub.playerOpen = true } },
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(t, t.album, Modifier.size(50.dp), RoundedCornerShape(14.dp))
            Gap(w = 12.dp)
            Column(Modifier.weight(1f)) {
                AnimatedContent(t.id, transitionSpec = { (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut()) }, label = "miniTitle") {
                    Column {
                        Text(t.title, style = Type.name, maxLines = 1, modifier = Modifier.basicMarquee())
                        Text(if (hub.isBook) t.album else t.artist, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (hub.isBook) IconBtn(Icons.Rounded.Replay30, "Indietro 30 secondi", size = 40.dp) { hub.skip(-30_000) }
            PlayButton(hub.isPlaying, a, b, 44.dp) { hub.toggle() }
            if (hub.isBook) IconBtn(Icons.Rounded.Forward30, "Avanti 30 secondi", size = 40.dp) { hub.skip(30_000) }
            else IconBtn(Icons.Rounded.SkipNext, "Successivo", size = 44.dp) { hub.next() }
        }
        Box(
            Modifier.align(Alignment.BottomStart).padding(horizontal = 22.dp).fillMaxWidth(frac.coerceIn(0f, 1f)).height(2.dp)
                .background(Brush.horizontalGradient(listOf(a, b))),
        )
    }
}

// ---------- Lettore a schermo intero ----------

@Composable
fun FullPlayer(hub: Hub) {
    val t = hub.currentTrack
    val seed = t?.album ?: "D Music"
    val (sa, sb) = remember(seed) { seedColors(seed) }
    val book = hub.isBook
    val (a, b) = Palette.accents(if (book) Section.Books else Section.Music)
    var drag by remember { mutableFloatStateOf(0f) }
    val dragAnim by animateFloatAsState(drag, spring(stiffness = Spring.StiffnessMediumLow), label = "drag")
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { translationY = dragAnim; alpha = 1f - (dragAnim / 2400f).coerceIn(0f, 0.4f) }
            .background(Palette.ink)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = { if (drag > 260f) hub.playerOpen = false; drag = 0f },
                    onDragCancel = { drag = 0f },
                ) { _, dy -> drag = (drag + dy).coerceAtLeast(0f) }
            },
    ) {
        Aurora(sa, sb)
        if (t != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Artwork(t, seed, Modifier.fillMaxSize().graphicsLayer { alpha = 0.32f }.blur(70.dp), RectangleShape)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Palette.ink.copy(alpha = 0.85f)))))
        }
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn(Icons.Rounded.KeyboardArrowDown, "Chiudi") { hub.playerOpen = false }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (book) "AUDIOLIBRO" else "IN RIPRODUZIONE", style = Type.label.copy(color = a))
                    Text(t?.album ?: "", style = Type.small.copy(color = Palette.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!book) IconBtn(Icons.AutoMirrored.Rounded.QueueMusic, "Coda") { hub.queueOpen = true }
                IconBtn(Icons.Rounded.Stop, if (book) "Ferma l'audiolibro" else "Ferma la musica") { hub.stop() }
            }
            // La copertina prende lo spazio che resta, così i comandi stanno sempre interi anche su schermi bassi.
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                if (book) {
                    val h = minOf(maxHeight, maxWidth / 0.82f, 400.dp)
                    BookCover(t, seed, hub.isPlaying, Modifier.size(h * 0.82f, h))
                } else Vinyl(t, seed, hub.isPlaying, Modifier.size(minOf(maxWidth, maxHeight, 360.dp)))
            }
            AnimatedContent(
                t?.id,
                transitionSpec = { (slideInHorizontally { it / 2 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 2 } + fadeOut()) },
                label = "title",
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Text(t?.title ?: "", style = Type.hero.copy(fontSize = 26.sp), maxLines = 1, modifier = Modifier.basicMarquee())
                    Text(if (book) "${t?.artist} · capitolo ${hub.index + 1} di ${hub.count}" else t?.artist ?: "", style = Type.name.copy(color = Palette.muted, fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Gap(h = 18.dp)
            WaveSeek(hub.position, hub.duration, t?.id?.toString() ?: seed, hub.isPlaying, a, b) { hub.seekTo((it * hub.duration).toLong()) }
            Row(Modifier.fillMaxWidth()) {
                Text(formatTime(hub.position), style = Type.small)
                Spacer(Modifier.weight(1f))
                Text("-" + formatTime(hub.duration - hub.position), style = Type.small)
            }
            Gap(h = 14.dp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                if (book) {
                    IconBtn(Icons.Rounded.Replay30, "Indietro 30 secondi", size = 52.dp) { hub.skip(-30_000) }
                    IconBtn(Icons.Rounded.SkipPrevious, "Capitolo precedente", size = 52.dp) { hub.previous() }
                    PlayButton(hub.isPlaying, a, b, 80.dp) { hub.toggle() }
                    IconBtn(Icons.Rounded.SkipNext, "Capitolo successivo", size = 52.dp) { hub.next() }
                    IconBtn(Icons.Rounded.Forward30, "Avanti 30 secondi", size = 52.dp) { hub.skip(30_000) }
                } else {
                    IconBtn(Icons.Rounded.Shuffle, "Casuale", if (hub.shuffle) a else Palette.muted) { hub.toggleShuffle() }
                    IconBtn(Icons.Rounded.SkipPrevious, "Precedente", size = 58.dp) { hub.previous() }
                    PlayButton(hub.isPlaying, a, b, 80.dp) { hub.toggle() }
                    IconBtn(Icons.Rounded.SkipNext, "Successivo", size = 58.dp) { hub.next() }
                    IconBtn(
                        if (hub.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Ripeti",
                        if (hub.repeat != Player.REPEAT_MODE_OFF) a else Palette.muted,
                    ) { hub.cycleRepeat() }
                }
            }
            Gap(h = 20.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (book || hub.speed != 1f) Chip("%.2f".format(hub.speed).trimEnd('0').trimEnd(',', '.').replace(".", ",") + "×", hub.speed != 1f, a) { hub.cycleSpeed() }
                if (book) Chip("Volume ${(hub.boost * 100).roundToInt()}%", hub.boost > 1f, a) { hub.cycleBoost() }
                SleepChip(hub, a)
            }
            Gap(h = 18.dp)
        }
    }
}

@Composable
private fun SleepChip(hub: Hub, color: Color) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(hub.sleepAt) {
        while (hub.sleepAt != null) {
            now = SystemClock.elapsedRealtime()
            delay(1000)
        }
    }
    val left = hub.sleepAt?.let { ((it - now) / 60000).toInt() + 1 }
    Chip(if (left == null) "☾  Timer" else "☾  $left min", left != null, color) { hub.cycleSleep() }
}

/** Il disco: copertina al centro che gira mentre suona, solchi e un riflesso fermo. */
@Composable
private fun Vinyl(t: Track?, seed: String, playing: Boolean, modifier: Modifier) {
    var angle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { n ->
                angle = (angle + (n - last) / 1e9f * 30f) % 360f
                last = n
            }
        }
    }
    val scale by animateFloatAsState(if (playing) 1f else 0.9f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow), label = "vinyl")
    val (sa, _) = remember(seed) { seedColors(seed) }
    Box(modifier.graphicsLayer { scaleX = scale; scaleY = scale }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            drawCircle(Brush.radialGradient(listOf(sa.copy(alpha = 0.45f), Color.Transparent), radius = r * 1.15f), r * 1.15f)
            drawCircle(Color(0xFF0D0C14), r * 0.98f)
            for (i in 0..26) drawCircle(Color.White.copy(alpha = if (i % 4 == 0) 0.07f else 0.035f), r * (0.46f + i * 0.019f), style = Stroke(1.2f))
            // Riflessi fermi della luce sul vinile: due spicchi sfumati.
            // Tre spicchi sovrapposti sempre più stretti: il bordo del riflesso risulta sfumato.
            for (center in listOf(-45f, 135f)) for (sweep in listOf(40f, 26f, 12f)) {
                drawArc(
                    Brush.radialGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.035f), Color.Transparent), radius = r),
                    center - sweep / 2, sweep, true,
                )
            }
            drawCircle(Color.White.copy(alpha = 0.08f), r * 0.98f, style = Stroke(2f))
        }
        Artwork(t, seed, Modifier.fillMaxSize(0.42f).graphicsLayer { rotationZ = angle }, CircleShape)
        Box(Modifier.size(12.dp).clip(CircleShape).background(Palette.ink).border(2.dp, Color.White.copy(alpha = 0.3f), CircleShape))
    }
}

/** Il libro: copertina con dorso e un leggero respiro mentre legge. */
@Composable
private fun BookCover(t: Track?, seed: String, playing: Boolean, modifier: Modifier) {
    val tr = rememberInfiniteTransition(label = "breath")
    val breath by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(2600), RepeatMode.Reverse), label = "breathP")
    val on by animateFloatAsState(if (playing) 1f else 0f, tween(500), label = "on")
    val (sa, _) = remember(seed) { seedColors(seed) }
    Box(
        modifier.graphicsLayer {
            val s = 0.94f + 0.04f * on + 0.02f * breath * on
            scaleX = s; scaleY = s
            rotationY = -6f * on
            cameraDistance = 30f * density
        }.drawBehind {
            drawCircle(Brush.radialGradient(listOf(sa.copy(alpha = 0.35f + 0.2f * breath * on), Color.Transparent)), size.maxDimension * 0.75f)
        },
    ) {
        Artwork(t, seed, Modifier.fillMaxSize(), RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 22.dp, bottomEnd = 22.dp))
        Box(
            Modifier.matchParentSize().clip(RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 22.dp, bottomEnd = 22.dp))
                .background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.4f), 0.05f to Color.White.copy(alpha = 0.15f), 0.1f to Color.Transparent, 0.9f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.2f))),
        )
    }
}

/** Barra di avanzamento a onda: si tocca o si trascina, le barre ondeggiano mentre suona. */
@Composable
private fun WaveSeek(position: Long, duration: Long, seed: String, playing: Boolean, a: Color, b: Color, onSeek: (Float) -> Unit) {
    val bars = remember(seed) { val r = Random(seed.hashCode()); List(46) { 0.22f + r.nextFloat() * 0.78f } }
    var dragFrac by remember { mutableStateOf<Float?>(null) }
    val frac = dragFrac ?: if (duration > 0) position.toFloat() / duration else 0f
    val t = rememberInfiniteTransition(label = "wave")
    val wob by t.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "wob")
    val live by animateFloatAsState(if (playing) 1f else 0f, tween(500), label = "live")
    val seek by rememberUpdatedState(onSeek)
    Canvas(
        Modifier.fillMaxWidth().height(64.dp)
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
        val brush = Brush.horizontalGradient(listOf(a, b), 0f, size.width)
        bars.forEachIndexed { i, h ->
            val x = gap * (i + 0.5f)
            val wave = 1f + 0.22f * live * sin(wob + i * 0.5f)
            val bh = (size.height * 0.8f * h * wave).coerceIn(w, size.height)
            val played = (i + 0.5f) / n <= frac
            if (played) drawLine(brush, Offset(x, mid - bh / 2), Offset(x, mid + bh / 2), w, StrokeCap.Round)
            else drawLine(Color.White.copy(alpha = 0.16f), Offset(x, mid - bh / 2), Offset(x, mid + bh / 2), w, StrokeCap.Round)
        }
        dragFrac?.let { drawCircle(Color.White, w * 1.4f, Offset(size.width * it, mid)) }
    }
}

// ---------- Foglio dal basso: menu del brano e coda ----------

@Composable
private fun Sheet(onDismiss: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).pointerInput(Unit) { detectTapGestures { onDismiss() } }) {
        Column(
            modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(Palette.panel)
                .pointerInput(Unit) { detectTapGestures { } }
                .navigationBarsPadding().padding(top = 12.dp),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 4.dp).clip(CircleShape).background(Palette.line))
            content()
        }
    }
}

@Composable
private fun MenuLine(icon: ImageVector, text: String, tint: Color = Palette.text, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).bouncy(onClick = onClick).padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        Gap(w = 16.dp)
        Text(text, style = Type.name.copy(color = tint))
    }
}

/** Tenendo premuto un brano: coda, playlist, album e artista. */
@Composable
fun TrackMenu(hub: Hub) {
    val (t, fromPlaylist) = hub.trackMenu ?: return
    val (a, _) = Palette.accents(Section.Music)
    fun done() { hub.trackMenu = null }
    var name by remember(t.id) { mutableStateOf("") }
    Sheet(::done) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 16.dp)) {
            Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(t, t.album, Modifier.size(54.dp), RoundedCornerShape(14.dp))
                Gap(w = 14.dp)
                Column(Modifier.weight(1f)) {
                    Text(t.title, style = Type.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(t.artist, style = Type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Gap(h = 10.dp)
            MenuLine(Icons.Rounded.QueuePlayNext, "Riproduci dopo", a) { hub.playNext(t); done() }
            MenuLine(Icons.Rounded.AddToQueue, "Aggiungi in coda") { hub.addToQueue(t); done() }
            hub.group(t.albumId.toString())?.let { album ->
                MenuLine(Icons.Rounded.Album, "Vai all'album") { hub.section = Section.Music; hub.openAlbum = album; hub.playerOpen = false; done() }
            }
            hub.group("artist:${t.artist}")?.let { artist ->
                MenuLine(Icons.Rounded.Person, "Vai all'artista") { hub.section = Section.Music; hub.openAlbum = artist; hub.playerOpen = false; done() }
            }
            if (fromPlaylist != null) {
                MenuLine(Icons.Rounded.RemoveCircleOutline, "Togli dalla playlist", Palette.coral) { hub.removeFromPlaylist(fromPlaylist, t); done() }
            }
            Text("AGGIUNGI A UNA PLAYLIST", style = Type.label, modifier = Modifier.padding(start = 14.dp, top = 14.dp, bottom = 10.dp))
            if (hub.playlists.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 8.dp)) {
                    items(hub.playlists, key = { it.key }) { p -> Chip(p.title, false, a) { hub.addToPlaylist(p.title, t); done() } }
                }
                Gap(h = 10.dp)
            }
            Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { NameField(name, "Nuova playlist") { name = it } }
                Gap(w = 10.dp)
                Chip("Crea", name.isNotBlank(), a) { if (hub.addToPlaylist(name, t)) done() }
            }
        }
    }
}

/** La coda: brano attuale e quelli che seguono, da toccare, togliere e riordinare. */
@Composable
fun QueueSheet(hub: Hub) {
    val (a, b) = Palette.accents(Section.Music)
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
                Text("Coda", style = Type.hero.copy(fontSize = 26.sp))
                Text(
                    "${up.size} ${if (up.size == 1) "brano" else "brani"} a seguire · ${formatLong(up.sumOf { hub.trackOf(hub.queue[it])?.durationMs ?: 0L })}",
                    style = Type.body,
                )
            }
            if (up.isNotEmpty()) Chip("Svuota", false, Palette.coral) { hub.clearUpcoming() }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = 24.dp)) {
            if (now != null) item {
                Text("IN RIPRODUZIONE", style = Type.label.copy(color = a), modifier = Modifier.padding(start = 14.dp, top = 10.dp, bottom = 6.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(a.copy(alpha = 0.13f)).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(now, now.album, Modifier.size(46.dp), RoundedCornerShape(12.dp))
                    Gap(w = 14.dp)
                    Column(Modifier.weight(1f)) {
                        Text(now.title, style = Type.name.copy(color = a), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(now.artist, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    EqBars(hub.isPlaying, a)
                }
            }
            item {
                Row(Modifier.padding(start = 14.dp, end = 6.dp, top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("A SEGUIRE", style = Type.label, modifier = Modifier.weight(1f))
                    if (!canMove && up.size > 1) Text("Togli il casuale per riordinare", style = Type.small)
                }
                if (up.isEmpty()) Text(
                    "Niente in coda. Scorri un brano a destra per farlo partire dopo questo.",
                    style = Type.body, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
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
                        .clip(RoundedCornerShape(16.dp)).background(if (dragging) Palette.line else Color.Transparent)
                        .bouncy { hub.playAt(qi) }.padding(start = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(t, t.album, Modifier.size(46.dp), RoundedCornerShape(12.dp))
                    Gap(w = 14.dp)
                    Column(Modifier.weight(1f)) {
                        Text(t.title, style = Type.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(t.artist, style = Type.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconBtn(Icons.Rounded.Close, "Togli dalla coda", Palette.muted, 40.dp) { hub.removeAt(qi) }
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
                        ) { Icon(Icons.Rounded.DragHandle, "Trascina per spostare", tint = Palette.muted) }
                    }
                }
            }
        }
    }
}

// ---------- Info e aggiornamenti ----------

@Composable
fun InfoSheet(hub: Hub) {
    val context = LocalContext.current
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).pointerInput(Unit) { detectTapGestures { hub.infoOpen = false } }) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(Palette.panel)
                .pointerInput(Unit) { detectTapGestures { } }
                .navigationBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(40.dp, 4.dp).clip(CircleShape).background(Palette.line))
            Gap(h = 20.dp)
            val draw = remember { Animatable(0f) }
            LaunchedEffect(Unit) { draw.animateTo(1f, tween(1100)) }
            Logo(draw.value, Modifier.size(72.dp))
            Gap(h = 12.dp)
            Text("D Music", style = Type.hero)
            Text("Versione ${Updater.currentVersion(context)}", style = Type.body)
            Gap(h = 12.dp)
            Text(
                "Musica e audiolibri dal tuo telefono, in due mondi separati. Gli audiolibri ricordano dove eri rimasto.",
                style = Type.body.copy(textAlign = TextAlign.Center),
            )
            Gap(h = 22.dp)
            val state = hub.update
            val (label, action) = when (state) {
                is UpdateState.Available -> "Aggiorna alla ${state.release.version}" to { hub.downloadUpdate() }
                is UpdateState.Downloading -> "Download ${(state.progress * 100).roundToInt()}%" to {}
                is UpdateState.Ready -> "Installa" to { Updater.install(context, state.file) }
                UpdateState.Checking -> "Controllo…" to {}
                UpdateState.UpToDate -> "Sei all'ultima versione ✓" to { hub.checkUpdate(silent = false) }
                UpdateState.Idle -> "Controlla aggiornamenti" to { hub.checkUpdate(silent = false) }
            }
            val hot = state is UpdateState.Available || state is UpdateState.Ready || state is UpdateState.Downloading
            Box(
                Modifier.fillMaxWidth().height(56.dp).clip(CircleShape)
                    .background(if (hot) Brush.horizontalGradient(listOf(Palette.amber, Palette.coral)) else SolidColor(Palette.line))
                    .bouncy(onClick = action),
                contentAlignment = Alignment.Center,
            ) {
                if (state is UpdateState.Downloading) {
                    Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(state.progress).background(Color.White.copy(alpha = 0.25f)))
                }
                Text(label, style = Type.name.copy(color = if (hot) Color.White else Palette.text, fontWeight = FontWeight.Bold))
            }
            (state as? UpdateState.Available)?.release?.notes?.takeIf { it.isNotBlank() }?.let {
                Gap(h = 14.dp)
                Text(it.replace("#", "").replace("**", "").trim(), style = Type.small, modifier = Modifier.fillMaxWidth())
            }
            Gap(h = 24.dp)
            ServerSection(hub)
            Gap(h = 12.dp)
            Text(
                "Codice su GitHub",
                style = Type.name.copy(color = Palette.muted),
                modifier = Modifier.clip(CircleShape).bouncy {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/carellice/d-music")))
                }.padding(12.dp),
            )
        }
    }
}

@Composable
fun Toast(text: String?, modifier: Modifier = Modifier) {
    AnimatedVisibility(text != null, modifier, enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
        var last by remember { mutableStateOf("") }
        if (text != null) last = text
        Text(
            last,
            style = Type.name.copy(fontSize = 14.sp),
            modifier = Modifier.statusBarsPadding().padding(top = 10.dp).clip(CircleShape).background(Palette.panel)
                .border(1.dp, Palette.line, CircleShape).padding(horizontal = 18.dp, vertical = 10.dp),
        )
    }
}
