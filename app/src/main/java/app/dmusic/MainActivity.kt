package app.dmusic

import android.Manifest
import android.app.SearchManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlin.math.hypot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var hub: Hub
    private var granted by mutableStateOf(false)

    private val audioPermission =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        hub = Hub(applicationContext, lifecycleScope)
        hub.connect()
        hub.checkUpdate(silent = true)
        if (savedInstanceState == null) voice(intent)
        setContent { Root(hub) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        voice(intent)
    }

    /** L'assistente può aprire l'app con la richiesta; riaprendola dai recenti Android la ripete, e lì non deve suonare di nuovo. */
    private fun voice(intent: Intent) {
        if (intent.action != MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        hub.voice(intent.getStringExtra(SearchManager.QUERY).orEmpty())
    }

    override fun onStart() {
        super.onStart()
        granted = ContextCompat.checkSelfPermission(this, audioPermission) == PackageManager.PERMISSION_GRANTED
        if (granted || hub.server.config != null) hub.reload()
    }

    override fun onDestroy() {
        hub.release()
        super.onDestroy()
    }

    @Composable
    private fun Root(hub: Hub) {
        // Chi usa solo il server non deve dare il permesso di leggere i file del telefono.
        var serverOnly by remember { mutableStateOf(false) }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            granted = result[audioPermission] == true
            if (granted) hub.reload()
            // Negato per sempre: Android non mostra più la richiesta, si passa dalle impostazioni dell'app.
            else if (!shouldShowRequestPermissionRationale(audioPermission)) startActivity(
                android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName")),
            )
        }
        Box(Modifier.fillMaxSize().background(DF.Bg)) {
            if (granted || serverOnly || hub.server.config != null) App(hub) else Welcome(onServer = { serverOnly = true; hub.infoOpen = true }) {
                val perms = buildList {
                    add(audioPermission)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
                }
                ask.launch(perms.toTypedArray())
            }
            if (!splashDone) Splash()
        }
    }
}

@Composable
private fun App(hub: Hub) {
    LaunchedEffect(Unit) {
        while (true) {
            hub.tick()
            delay(200)
        }
    }
    LaunchedEffect(hub.server.config) {
        while (hub.server.config != null) {
            delay(30_000)
            hub.refresh()
        }
    }
    LaunchedEffect(hub.playerOpen) { if (!hub.playerOpen) hub.queueOpen = false }
    LaunchedEffect(hub.toast) {
        if (hub.toast != null) {
            delay(2200)
            hub.toast = null
        }
    }
    BackHandler(hub.playerOpen || hub.infoOpen || hub.openAlbum != null || hub.openBook != null || hub.trackMenu != null || hub.queueOpen) {
        when {
            hub.trackMenu != null -> hub.trackMenu = null
            hub.queueOpen -> hub.queueOpen = false
            hub.playerOpen -> hub.playerOpen = false
            hub.infoOpen -> hub.infoOpen = false
            hub.section == Section.Music && hub.openAlbum != null -> hub.openAlbum = null
            hub.section == Section.Books && hub.openBook != null -> hub.openBook = null
            else -> { hub.openAlbum = null; hub.openBook = null }
        }
    }
    // Info è la terza scheda della barra: sta sopra la sezione, che resta quella da cui si è partiti.
    val page = if (hub.infoOpen) 2 else hub.section.ordinal
    Box(Modifier.fillMaxSize()) {
        Aurora()
        AnimatedContent(
            page,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally(tween(460, easing = Motion.Reveal)) { (it * dir * 0.08f).toInt() } + fadeIn(tween(300))) togetherWith fadeOut(tween(160))
            },
            label = "page",
        ) { p ->
            when (p) {
                0 -> MusicScreen(hub)
                1 -> BooksScreen(hub)
                else -> InfoScreen(hub)
            }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, DF.Bg.copy(alpha = 0.9f), DF.Bg)))
                .padding(top = 24.dp).navigationBarsPadding(),
        ) {
            AnimatedVisibility(
                hub.current != null && !hub.playerOpen,
                enter = slideInVertically(spring(0.7f, Spring.StiffnessLow)) { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) { MiniPlayer(hub) }
            BottomNav(hub, page)
        }
        AnimatedVisibility(
            hub.playerOpen,
            enter = slideInVertically(tween(520, easing = Motion.Reveal)) { it } + fadeIn(),
            exit = slideOutVertically(tween(320, easing = Motion.Standard)) { it } + fadeOut(tween(320)),
        ) { FullPlayer(hub) }
        AnimatedVisibility(hub.queueOpen && hub.playerOpen, enter = fadeIn() + slideInVertically { it / 3 }, exit = fadeOut() + slideOutVertically { it / 3 }) { QueueSheet(hub) }
        AnimatedVisibility(hub.trackMenu != null, enter = fadeIn() + slideInVertically { it / 3 }, exit = fadeOut() + slideOutVertically { it / 3 }) { TrackMenu(hub) }
        // Sopra la barra e il mini lettore; nel lettore aperto, sopra i comandi in fondo.
        Toast(hub.toast, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (hub.current != null || hub.playerOpen) 170.dp else 96.dp))
    }
}

/** Apertura: la D si disegna onda dopo onda, sale il nome, poi un foro tondo si allarga e scopre l'app. */
@Composable
private fun Splash() {
    val draw = remember { Animatable(0f) }
    val letters = remember { List(6) { Animatable(0f) } }
    val hole = remember { Animatable(0f) }
    val still = animationsOff()
    LaunchedEffect(Unit) {
        if (still) {
            draw.snapTo(1f)
            letters.forEach { it.snapTo(1f) }
            delay(500)
        } else {
            // The first frames of a cold start are slow: starting there would skip the animation.
            repeat(3) { withFrameNanos { } }
            launch { draw.animateTo(1f, tween(900, easing = Motion.Standard)) }
            letters.forEachIndexed { i, l -> launch { delay(420L + i * 45L); l.animateTo(1f, spring(0.45f, 900f)) } }
            delay(1250)
            hole.animateTo(1f, tween(420, easing = Motion.Reveal))
        }
        splashDone = true
    }
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawRect(DF.Bg)
                val glow = size.minDimension * 0.7f
                drawCircle(Brush.radialGradient(listOf(DF.PrimaryStrong.copy(alpha = 0.28f * draw.value), Color.Transparent), center, glow), glow)
                drawContent()
                if (hole.value > 0f) {
                    val r = hole.value * hypot(size.width, size.height) / 2f * 1.08f
                    drawCircle(Color.Black, r, blendMode = BlendMode.Clear)
                    drawCircle(DF.Primary.copy(alpha = (1f - hole.value) * 0.9f), r, style = Stroke(3.dp.toPx()))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.graphicsLayer { alpha = 1f - (hole.value * 3f).coerceAtMost(1f) }.clearAndSetSemantics { contentDescription = "D Music" },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Logo(draw.value, Modifier.size(124.dp))
            Gap(h = 14.dp)
            Row {
                "D Music".filter { it != ' ' }.forEachIndexed { i, ch ->
                    if (i == 1) Gap(w = 12.dp)
                    Text(
                        ch.toString(), style = Type.displayM.copy(fontSize = 44.sp, lineHeight = 50.sp, color = if (i == 0) DF.Text else DF.Primary),
                        modifier = Modifier.graphicsLayer {
                            val v = letters[i].value
                            alpha = v.coerceIn(0f, 1f)
                            translationY = (1f - v) * 30.dp.toPx()
                            rotationZ = 5f * (1f - v)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun Welcome(onServer: () -> Unit, onAsk: () -> Unit) {
    val draw = remember { Animatable(0f) }
    LaunchedEffect(splashDone) { if (splashDone) draw.animateTo(1f, tween(1100)) }
    Box(Modifier.fillMaxSize()) {
        Aurora()
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp, vertical = 24.dp)) {
            Spacer(Modifier.weight(1f))
            Logo(draw.value, Modifier.size(110.dp))
            Gap(h = 24.dp)
            AnimatedHeadline("Benvenuto in", "")
            AnimatedHeadline("D Music", "Music")
            Gap(h = 18.dp)
            Text(
                "La tua musica da una parte, i tuoi audiolibri dall'altra. Per trovarli serve il permesso di leggere i file audio del telefono.",
                style = Type.bodyL,
            )
            Spacer(Modifier.weight(1f))
            GoldButton("Consenti l'accesso", Icons.Rounded.LibraryMusic, Modifier.fillMaxWidth(), onClick = onAsk)
            Gap(h = 10.dp)
            GoldButton("Collegati al tuo server D Music", Icons.Rounded.Dns, Modifier.fillMaxWidth(), filled = false, onClick = onServer)
        }
    }
}
