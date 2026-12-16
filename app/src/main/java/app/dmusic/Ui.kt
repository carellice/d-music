package app.dmusic

import android.content.ContentUris
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

object Palette {
    val ink = Color(0xFF0B0918)
    val panel = Color(0xFF17132B)
    val line = Color(0x1FFFFFFF)
    val text = Color(0xFFF5F2FF)
    val muted = Color(0xFF9D97BA)
    val coral = Color(0xFFFF5E7E)
    val magenta = Color(0xFFC850FF)
    val amber = Color(0xFFFFB347)
    val teal = Color(0xFF3FD8C2)

    fun accents(section: Section): Pair<Color, Color> =
        if (section == Section.Music) coral to magenta else amber to teal
}

object Type {
    val hero = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Black, letterSpacing = (-1).sp, color = Palette.text)
    val title = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp, color = Palette.text)
    val name = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Palette.text)
    val body = TextStyle(fontSize = 14.sp, color = Palette.muted)
    val small = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Palette.muted, letterSpacing = 0.3.sp)
    val label = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Palette.muted, letterSpacing = 1.6.sp)
}

/** Due colori stabili per ogni album, ricavati dal nome: la copertina di riserva e i riflessi del lettore. */
fun seedColors(seed: String): Pair<Color, Color> {
    val h = abs(seed.hashCode())
    val hue = (h % 360).toFloat()
    val a = Color.hsv(hue, 0.62f, 0.95f)
    val b = Color.hsv((hue + 40 + (h / 360) % 80) % 360, 0.72f, 0.55f)
    return a to b
}

/** Sfondo vivo: tre nebulose che si muovono piano e cambiano colore con la sezione. */
@Composable
fun Aurora(a: Color, b: Color, modifier: Modifier = Modifier) {
    val ca by animateColorAsState(a, tween(900), label = "auroraA")
    val cb by animateColorAsState(b, tween(900), label = "auroraB")
    val t = rememberInfiniteTransition(label = "aurora")
    val phase by t.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(22000, easing = LinearEasing)), label = "phase")
    Canvas(modifier.fillMaxSize()) {
        drawRect(Palette.ink)
        fun blob(color: Color, cx: Float, cy: Float, r: Float) = drawCircle(
            Brush.radialGradient(listOf(color.copy(alpha = 0.38f), color.copy(alpha = 0f)), Offset(cx, cy), r),
            r, Offset(cx, cy),
        )
        val w = size.width
        val hgt = size.height
        blob(ca, w * (0.2f + 0.15f * sin(phase)), hgt * (0.12f + 0.06f * cos(phase * 2)), w * 0.85f)
        blob(cb, w * (0.9f + 0.1f * cos(phase)), hgt * (0.38f + 0.08f * sin(phase)), w * 0.75f)
        blob(ca.copy(alpha = 0.6f), w * (0.4f + 0.2f * cos(phase + 1)), hgt * (0.95f + 0.04f * sin(phase * 2)), w * 0.9f)
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Palette.ink.copy(alpha = 0.55f), Palette.ink)))
    }
}

/** Pressione a molla: si rimpicciolisce sotto il dito e torna su con un rimbalzo. */
@Composable
fun Modifier.bouncy(onLongPress: (() -> Unit)? = null, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "press")
    val click by androidx.compose.runtime.rememberUpdatedState(onClick)
    val long by androidx.compose.runtime.rememberUpdatedState(onLongPress)
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .pointerInput(onLongPress != null) {
            detectTapGestures(
                onPress = {
                    val press = androidx.compose.foundation.interaction.PressInteraction.Press(it)
                    source.emit(press)
                    val released = tryAwaitRelease()
                    source.emit(
                        if (released) androidx.compose.foundation.interaction.PressInteraction.Release(press)
                        else androidx.compose.foundation.interaction.PressInteraction.Cancel(press),
                    )
                },
                onLongPress = if (onLongPress != null) { _: Offset -> long?.invoke() } else null,
                onTap = { click() },
            )
        }
}

private object ArtCache {
    val cache = LruCache<Long, ImageBitmap>(120)
    val missing = HashSet<Long>()

    @Suppress("DEPRECATION")
    fun load(context: Context, track: Track): ImageBitmap? {
        cache.get(track.id)?.let { return it }
        if (track.id in missing) return null
        val bmp = runCatching {
            if (track.uri.scheme != "content") Server.get(context).cover(track.id)
            else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context.contentResolver.loadThumbnail(track.uri, Size(600, 600), null)
            } else {
                val art = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), track.albumId)
                context.contentResolver.openInputStream(art)?.use { BitmapFactory.decodeStream(it) }
            }
        }.getOrNull()?.asImageBitmap()
        if (bmp == null) missing += track.id else cache.put(track.id, bmp)
        return bmp
    }
}

/** Copertina del brano, oppure una copertina disegnata con i colori dell'album. */
@Composable
fun Artwork(track: Track?, seed: String, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(14.dp)) {
    val context = LocalContext.current
    val image by produceState<ImageBitmap?>(null, track?.id) {
        value = track?.let { withContext(Dispatchers.IO) { ArtCache.load(context, it) } }
    }
    Box(modifier.clip(shape)) {
        GeneratedArt(seed)
        AnimatedContent(image, transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(200)) }, label = "art") { img ->
            if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
private fun BoxScope.GeneratedArt(seed: String) {
    val (a, b) = remember(seed) { seedColors(seed) }
    val letter = remember(seed) {
        val articles = setOf("il", "lo", "la", "i", "gli", "le", "un", "una", "uno", "the", "a", "an")
        val words = seed.split(' ', '\'', '’').filter { w -> w.any { it.isLetterOrDigit() } }
        val word = words.firstOrNull { it.lowercase() !in articles } ?: words.firstOrNull()
        word?.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "♪"
    }
    Canvas(Modifier.matchParentSize()) {
        drawRect(Brush.linearGradient(listOf(a, b), Offset.Zero, Offset(size.width, size.height)))
        val c = Offset(size.width * 0.82f, size.height * 0.85f)
        for (i in 1..5) {
            drawCircle(Color.White.copy(alpha = 0.10f), size.minDimension * 0.18f * i, c, style = Stroke(size.minDimension * 0.025f))
        }
    }
    Text(
        letter,
        Modifier.align(Alignment.TopStart).padding(start = 10.dp, top = 4.dp),
        style = TextStyle(color = Color.White.copy(alpha = 0.92f), fontWeight = FontWeight.Black, fontSize = 30.sp),
    )
}

/** Barrette che ballano accanto al brano in riproduzione. */
@Composable
fun EqBars(playing: Boolean, color: Color, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "eq")
    val speeds = listOf(420, 560, 380)
    val levels = speeds.map { d ->
        t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(d, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bar$d")
    }
    val calm by animateFloatAsState(if (playing) 1f else 0f, tween(300), label = "calm")
    Canvas(modifier.size(18.dp, 16.dp)) {
        val w = size.width / 5
        levels.forEachIndexed { i, l ->
            val h = size.height * (0.3f + (l.value - 0.3f) * calm)
            drawLine(color, Offset(w * (i * 2 + 0.5f), size.height), Offset(w * (i * 2 + 0.5f), size.height - h), w, StrokeCap.Round)
        }
    }
}

/** Pulsante play/pausa rotondo col gradiente della sezione e alone che respira. */
@Composable
fun PlayButton(playing: Boolean, a: Color, b: Color, size: Dp, onClick: () -> Unit) {
    val t = rememberInfiniteTransition(label = "glow")
    val glow by t.animateFloat(0.35f, 0.7f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "glowA")
    Box(
        Modifier
            .size(size)
            .drawBehind {
                drawCircle(
                    Brush.radialGradient(listOf(a.copy(alpha = if (playing) glow else 0.3f), Color.Transparent)),
                    radius = this.size.minDimension * 0.95f,
                )
            }
            .bouncy(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.fillMaxSize().clip(CircleShape).background(Brush.linearGradient(listOf(a, b))))
        AnimatedContent(
            playing,
            transitionSpec = {
                (scaleIn(spring(Spring.DampingRatioMediumBouncy), 0.4f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.4f) + fadeOut())
            },
            label = "playIcon",
        ) { p ->
            Icon(if (p) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (p) "Pausa" else "Riproduci", tint = Color.White, modifier = Modifier.size(size * 0.48f))
        }
    }
}

/** Il marchio: una D fatta di onde che si disegna da sola. */
@Composable
fun Logo(progress: Float, modifier: Modifier = Modifier, a: Color = Palette.coral, b: Color = Palette.magenta) {
    Canvas(modifier) {
        val s = size.minDimension
        val stroke = s * 0.085f
        val brush = Brush.linearGradient(listOf(a, b, Palette.amber), Offset.Zero, Offset(s, s))
        val left = s * 0.22f
        val top = s * 0.14f
        val bottom = s * 0.86f
        val stem = (progress * 3f).coerceIn(0f, 1f)
        drawLine(brush, Offset(left, bottom), Offset(left, bottom - (bottom - top) * stem), stroke, StrokeCap.Round)
        for (i in 0..2) {
            val p = (progress * 3f - 0.5f - i * 0.5f).coerceIn(0f, 1f)
            if (p <= 0f) continue
            // Metà destra di un'ellisse centrata sull'asta: le onde partono e tornano all'asta, come nell'icona.
            val inset = i * s * 0.14f
            val h = (bottom - top) - inset * 2
            val rx = s * 0.56f - inset * 1.1f
            drawArc(
                brush, -90f, 180f * p, false,
                Offset(left - rx, top + inset), androidx.compose.ui.geometry.Size(rx * 2, h),
                style = Stroke(stroke * (1f - i * 0.22f), cap = StrokeCap.Round),
            )
        }
    }
}

@Composable
fun ProgressLine(value: Float, a: Color, b: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Palette.line)) {
        Box(Modifier.fillMaxWidth(value.coerceIn(0f, 1f)).height(4.dp).clip(CircleShape).background(Brush.horizontalGradient(listOf(a, b))))
    }
}

@Composable
fun Chip(text: String, active: Boolean, color: Color, onClick: () -> Unit) {
    val bg by animateColorAsState(if (active) color.copy(alpha = 0.22f) else Palette.line, label = "chip")
    Row(
        Modifier.clip(CircleShape).background(bg).bouncy(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = Type.small.copy(color = if (active) color else Palette.text, fontWeight = FontWeight.Bold))
    }
}

@Composable
fun Gap(h: Dp = 0.dp, w: Dp = 0.dp) = androidx.compose.foundation.layout.Spacer(Modifier.height(h).width(w))
