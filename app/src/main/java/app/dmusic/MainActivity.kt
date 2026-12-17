package app.dmusic

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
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
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay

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
        setContent { Root(hub) }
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
        var intro by remember { mutableStateOf(true) }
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
        LaunchedEffect(Unit) {
            delay(1500)
            intro = false
        }
        Box(Modifier.fillMaxSize().background(Palette.ink)) {
            if (granted || serverOnly || hub.server.config != null) App(hub) else Welcome(onServer = { serverOnly = true; hub.infoOpen = true }) {
                val perms = buildList {
                    add(audioPermission)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
                }
                ask.launch(perms.toTypedArray())
            }
            AnimatedVisibility(intro, enter = fadeIn(), exit = fadeOut(tween(500)) + scaleOut(targetScale = 1.15f)) { Intro() }
        }
    }
}

@Composable
private fun App(hub: Hub) {
    val (a, b) = Palette.accents(hub.section)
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
            hub.infoOpen -> hub.infoOpen = false
            hub.playerOpen -> hub.playerOpen = false
            hub.section == Section.Music && hub.openAlbum != null -> hub.openAlbum = null
            hub.section == Section.Books && hub.openBook != null -> hub.openBook = null
            else -> { hub.openAlbum = null; hub.openBook = null }
        }
    }
    Box(Modifier.fillMaxSize()) {
        Aurora(a, b)
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Header(hub)
            UpdateBanner(hub)
            SectionSwitch(hub, a, b)
            AnimatedContent(
                hub.section,
                transitionSpec = {
                    val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (slideInHorizontally(spring(0.85f, Spring.StiffnessLow)) { it * dir / 2 } + fadeIn(tween(350))) togetherWith
                        (slideOutHorizontally(tween(300)) { -it * dir / 3 } + fadeOut(tween(200)))
                },
                label = "section",
                modifier = Modifier.weight(1f),
            ) { s ->
                if (s == Section.Music) MusicScreen(hub) else BooksScreen(hub)
            }
        }
        AnimatedVisibility(
            hub.current != null && !hub.playerOpen,
            Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(spring(0.7f, Spring.StiffnessLow)) { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) { MiniPlayer(hub) }
        AnimatedVisibility(
            hub.playerOpen,
            enter = slideInVertically(spring(0.82f, Spring.StiffnessLow)) { it } + fadeIn(),
            exit = slideOutVertically(tween(320)) { it } + fadeOut(tween(320)),
        ) { FullPlayer(hub) }
        AnimatedVisibility(hub.queueOpen && hub.playerOpen, enter = fadeIn() + slideInVertically { it / 3 }, exit = fadeOut() + slideOutVertically { it / 3 }) { QueueSheet(hub) }
        AnimatedVisibility(hub.trackMenu != null, enter = fadeIn() + slideInVertically { it / 3 }, exit = fadeOut() + slideOutVertically { it / 3 }) { TrackMenu(hub) }
        AnimatedVisibility(hub.infoOpen, enter = fadeIn() + slideInVertically { it / 3 }, exit = fadeOut() + slideOutVertically { it / 3 }) { InfoSheet(hub) }
        Toast(hub.toast, Modifier.align(Alignment.TopCenter))
    }
}

/** Apertura: la D si disegna onda dopo onda, poi il nome. */
@Composable
private fun Intro() {
    val draw = remember { Animatable(0f) }
    val word = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        draw.animateTo(1f, tween(950))
        word.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow))
    }
    Box(Modifier.fillMaxSize().background(Palette.ink), contentAlignment = Alignment.Center) {
        Aurora(Palette.coral, Palette.magenta)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Logo(draw.value, Modifier.size(120.dp))
            Gap(h = 18.dp)
            Text(
                "D Music",
                style = Type.hero.copy(fontSize = 40.sp),
                modifier = Modifier.graphicsLayer { alpha = word.value.coerceIn(0f, 1f); translationY = (1 - word.value) * 40f },
            )
        }
    }
}

@Composable
private fun Welcome(onServer: () -> Unit, onAsk: () -> Unit) {
    val draw = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(1400); draw.animateTo(1f, tween(1200)) }
    Box(Modifier.fillMaxSize()) {
        Aurora(Palette.amber, Palette.magenta)
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Logo(draw.value, Modifier.size(110.dp))
            Gap(h = 28.dp)
            Text("Benvenuto in D Music", style = Type.hero.copy(textAlign = TextAlign.Center))
            Gap(h = 12.dp)
            Text(
                "La tua musica da una parte, i tuoi audiolibri dall'altra. Per trovarli serve il permesso di leggere i file audio del telefono.",
                style = Type.body.copy(fontSize = 16.sp, textAlign = TextAlign.Center),
            )
            Gap(h = 36.dp)
            Box(
                Modifier.fillMaxWidth().height(58.dp).clip(CircleShape)
                    .background(Brush.horizontalGradient(listOf(Palette.coral, Palette.magenta)))
                    .bouncy(onClick = onAsk),
                contentAlignment = Alignment.Center,
            ) { Text("Consenti l'accesso", style = Type.name.copy(color = Color.White, fontWeight = FontWeight.Bold)) }
            Gap(h = 8.dp)
            Text(
                "Oppure collegati al tuo server D Music",
                style = Type.name.copy(color = Palette.muted),
                modifier = Modifier.clip(CircleShape).bouncy(onClick = onServer).padding(12.dp),
            )
        }
    }
}
