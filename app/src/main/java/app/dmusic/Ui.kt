package app.dmusic

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.LruCache
import android.util.Size
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

// ---------- Token del design system Dueffe (DS.md di dueffe-home) ----------

/** Fondo quasi nero, superfici calde, testo avorio, accento oro. */
object DF {
    val Bg = Color(0xFF050505)
    val BgElevated = Color(0xFF0B0A08)
    val Surface = Color(0xFF11100D)
    val SurfaceHigh = Color(0xFF1A1711)
    val SurfaceHigher = Color(0xFF242016)
    val Text = Color(0xFFFFFAF0)
    val Muted = Color(0xFFB8AA8D)
    val Line = Color(0x29FFDC80)
    val LineStrong = Color(0x57FFD84D)
    val Primary = Color(0xFFFFD84D)
    val PrimaryStrong = Color(0xFFFFB800)
    val Secondary = Color(0xFFFFF0AD)
    val OnPrimary = Color(0xFF161006)
    val Success = Color(0xFFA8F0B0)
    val Error = Color(0xFFFF9B85)

    /** Il gradiente dei tasti pieni: dall'accento verso l'oro forte. */
    fun fill(accent: Color = Primary) = Brush.linearGradient(listOf(accent, lerp(accent, PrimaryStrong, 0.35f)))
}

object Motion {
    val Reveal = CubicBezierEasing(.22f, .78f, .16f, 1f)
    val Letter = CubicBezierEasing(.16f, .86f, .24f, 1f)
    val Standard = CubicBezierEasing(.4f, 0f, .2f, 1f)
}

@OptIn(ExperimentalTextApi::class)
private fun variable(res: Int, vararg weights: Int) = FontFamily(
    weights.map { Font(res, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) },
)

private val Display = variable(R.font.bricolage, 600, 700, 800)
private val Body = variable(R.font.inter, 400, 500, 600)

object Type {
    val displayM = TextStyle(fontFamily = Display, fontWeight = FontWeight.ExtraBold, fontSize = 38.sp, lineHeight = 40.sp, letterSpacing = (-0.03).em, color = DF.Text)
    val displayS = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 34.sp, letterSpacing = (-0.02).em, color = DF.Text)
    val headlineM = displayS.copy(fontSize = 26.sp, lineHeight = 30.sp)
    val headlineS = displayS.copy(fontSize = 22.sp, lineHeight = 26.sp, letterSpacing = (-0.01).em)
    val titleL = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 24.sp, color = DF.Text)
    val titleM = titleL.copy(fontSize = 16.sp, lineHeight = 20.sp)
    val bodyL = TextStyle(fontFamily = Body, fontSize = 16.sp, lineHeight = 24.sp, color = DF.Muted)
    val bodyM = bodyL.copy(fontSize = 14.sp, lineHeight = 20.sp)
    val bodyS = bodyL.copy(fontSize = 12.sp, lineHeight = 16.sp)
    val labelL = TextStyle(fontFamily = Body, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp, color = DF.Text)
    val labelS = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.04.em, color = DF.Text)
}

// ---------- Movimento ----------

/** Vero se nelle impostazioni di Android le animazioni sono spente: vale per ciò che non passa dalle animazioni di Compose. */
@Composable
fun animationsOff(): Boolean {
    val context = LocalContext.current
    return remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}

/** Pressione a molla: si comprime sotto il dito e rimbalza al rilascio. Va messa prima di clip e sfondo. */
@Composable
fun Modifier.bouncy(onLongPress: (() -> Unit)? = null, pressedScale: Float = 0.94f, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) pressedScale else 1f,
        spring(if (pressed) 1f else 0.42f, if (pressed) 900f else 380f), label = "press",
    )
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .combinedClickable(source, indication = null, role = Role.Button, onLongClick = onLongPress, onClick = onClick)
}

/** Entrata a cascata: dissolvenza, salita e leggero zoom. Una volta sola per elemento, e solo per i primi. */
@Composable
fun Modifier.reveal(index: Int): Modifier {
    var shown by rememberSaveable { mutableStateOf(index > 14) }
    val p = remember { Animatable(if (shown) 1f else 0f) }
    val still = animationsOff()
    LaunchedEffect(Unit) {
        if (shown) return@LaunchedEffect
        if (!still) delay(index.coerceAtMost(10) * 55L)
        p.animateTo(1f, tween(620, easing = Motion.Letter))
        shown = true
    }
    return graphicsLayer {
        alpha = p.value
        translationY = (1f - p.value) * 42.dp.toPx()
        scaleX = 0.94f + 0.06f * p.value
        scaleY = scaleX
    }
}

/** Riflesso che scorre, segnaposto di caricamento. */
@Composable
fun Modifier.shimmer(): Modifier {
    val x by rememberInfiniteTransition(label = "shimmer")
        .animateFloat(-1f, 2f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "x")
    return drawBehind {
        val w = size.width
        drawRect(Brush.linearGradient(listOf(DF.SurfaceHigh, DF.SurfaceHigher, DF.SurfaceHigh), Offset(w * x - w, 0f), Offset(w * x, size.height)))
    }
}

/** Diventa vero quando l'apertura finisce: i titoli animati partono da lì. */
var splashDone by mutableStateOf(false)
private val headlinesSeen = mutableSetOf<String>()

/** Titolo di pagina: le parole salgono una alla volta, poi quella d'oro riceve la sottolineatura disegnata. */
@Composable
fun AnimatedHeadline(text: String, gold: String, modifier: Modifier = Modifier) {
    val words = text.split(' ')
    val seen = remember { text in headlinesSeen }
    val anims = remember { words.map { Animatable(if (seen) 1f else 0f) } }
    val underline = remember { Animatable(if (seen) 1f else 0f) }
    LaunchedEffect(splashDone) {
        if (!splashDone || seen) return@LaunchedEffect
        headlinesSeen += text
        anims.forEachIndexed { i, a -> launch { delay(i * 70L); a.animateTo(1f, spring(0.62f, 260f)) } }
        delay(words.size * 70L + 250)
        underline.animateTo(1f, tween(700, easing = Motion.Reveal))
    }
    Row(modifier.clearAndSetSemantics { contentDescription = text }) {
        words.forEachIndexed { i, word ->
            val on = word == gold
            Text(
                word + if (i < words.lastIndex) " " else "",
                style = Type.displayM.copy(color = if (on) DF.Primary else DF.Text), maxLines = 1, softWrap = false,
                modifier = Modifier
                    .graphicsLayer {
                        val v = anims[i].value
                        alpha = v.coerceIn(0f, 1f)
                        translationY = (1f - v) * 28.dp.toPx()
                        rotationX = (1f - v) * -50f
                    }
                    .drawWithContent {
                        drawContent()
                        val p = underline.value
                        if (!on || p <= 0f) return@drawWithContent
                        val y = size.height * 0.97f
                        val path = Path().apply {
                            moveTo(0f, y)
                            for (s in 1..24) {
                                val f = s / 24f
                                if (f > p) break
                                lineTo(size.width * 0.96f * f, y + sin(f * PI.toFloat() * 2.2f) * 3.dp.toPx() - f * 4.dp.toPx())
                            }
                        }
                        drawPath(path, DF.PrimaryStrong, style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round))
                    },
            )
        }
    }
}

// ---------- Sfondi ----------

private class Dust(val x: Float, val y: Float, val speed: Float, val r: Float)

private fun noise(i: Int): Float {
    val v = sin(i * 12.9898f) * 43758.547f
    return v - floor(v)
}

private fun DrawScope.blob(color: Color, x: Float, y: Float, r: Float) =
    drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), Offset(x, y), r), r, Offset(x, y))

/** Fondale vivo: tre nebulose d'oro che derivano piano e pulviscolo che sale. */
@Composable
fun Aurora(modifier: Modifier = Modifier) {
    val a by rememberInfiniteTransition(label = "aurora")
        .animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(32_000, easing = LinearEasing)), label = "phase")
    val dust = remember { List(34) { i -> Dust(noise(i * 3 + 1), noise(i * 7 + 2), 1f + floor(noise(i * 11 + 3) * 2), 0.6f + noise(i * 5 + 4) * 1.8f) } }
    Canvas(modifier.fillMaxSize()) {
        drawRect(DF.Bg)
        val w = size.width
        val h = size.height
        blob(Color(0x38FFB800), w * (0.18f + 0.14f * cos(a)), h * 0.06f + 50f * sin(a * 2), w * 0.95f)
        blob(Color(0x24FFD84D), w * (0.95f + 0.08f * sin(a)), h * (0.38f + 0.05f * cos(a)), w * 0.75f)
        blob(Color(0x1F8A5A00), w * (0.35f + 0.2f * sin(a + 1.3f)), h * (0.92f + 0.04f * sin(a * 3)), w * 1.05f)
        val phase = a / (2 * PI).toFloat()
        dust.forEach { d ->
            val y = (d.y - phase * d.speed + 2f) % 1f
            val twinkle = 0.5f + 0.5f * sin(a * 6 * d.speed + d.x * 20)
            drawCircle(DF.Secondary.copy(alpha = 0.08f + 0.28f * twinkle * (1f - y * 0.6f)), d.r * density, Offset(w * d.x + 14f * sin(a * 2 + d.y * 9), h * y))
        }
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

/** L'accento della copertina: vale solo dentro il lettore e il dettaglio; senza copertina resta l'oro. */
@Composable
fun rememberAccent(track: Track?): Color {
    val context = LocalContext.current
    val color by produceState(DF.Primary, track?.id) {
        value = withContext(Dispatchers.IO) { track?.let { ArtCache.load(context, it) }?.let(::dominantColor) } ?: DF.Primary
    }
    return animateColorAsState(color, tween(700), label = "accent").value
}

private fun dominantColor(image: ImageBitmap): Color? {
    val soft = image.asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false) ?: return null
    val small = Bitmap.createScaledBitmap(soft, 32, 32, true)
    val hsv = FloatArray(3)
    var r = 0f; var g = 0f; var b = 0f; var weight = 0f
    for (y in 0 until 32) for (x in 0 until 32) {
        val px = small.getPixel(x, y)
        android.graphics.Color.colorToHSV(px, hsv)
        if (hsv[1] < 0.25f || hsv[2] < 0.3f) continue
        val w = hsv[1] * hsv[2]
        r += android.graphics.Color.red(px) * w; g += android.graphics.Color.green(px) * w; b += android.graphics.Color.blue(px) * w; weight += w
    }
    if (weight < 6f) return null
    android.graphics.Color.RGBToHSV((r / weight).toInt(), (g / weight).toInt(), (b / weight).toInt(), hsv)
    val c = Color.hsv(hsv[0], hsv[1].coerceIn(0.35f, 0.8f), hsv[2].coerceAtLeast(0.88f))
    // Schiarito finché si legge sul nero e regge il testo scuro sopra: blu e viola pieni sono troppo cupi.
    val l = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue
    return if (l >= 0.5f) c else lerp(c, Color.White, (0.5f - l) / (1f - l))
}

/** Copertina del brano, oppure un monogramma su un gradiente ricavato dal nome. */
@Composable
fun Artwork(track: Track?, seed: String, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(14.dp)) {
    val context = LocalContext.current
    val image by produceState<ImageBitmap?>(null, track?.id) {
        value = track?.let { withContext(Dispatchers.IO) { ArtCache.load(context, it) } }
    }
    Box(modifier.clip(shape)) {
        Monogram(seed)
        AnimatedContent(image, transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(200)) }, label = "art") { img ->
            if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Box(Modifier.matchParentSize().border(1.dp, DF.Line, shape))
    }
}

@Composable
private fun BoxScope.Monogram(seed: String) {
    val hue = remember(seed) { (abs(seed.hashCode()) % 360).toFloat() }
    val letter = remember(seed) {
        val articles = setOf("il", "lo", "la", "i", "gli", "le", "un", "una", "uno", "the", "a", "an")
        val words = seed.split(' ', '\'', '’').filter { w -> w.any { it.isLetterOrDigit() } }
        val word = words.firstOrNull { it.lowercase() !in articles } ?: words.firstOrNull()
        word?.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "♪"
    }
    BoxWithConstraints(
        Modifier.matchParentSize().background(Brush.linearGradient(listOf(Color.hsv(hue, 0.55f, 0.55f), Color.hsv((hue + 40f) % 360f, 0.7f, 0.22f))))
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        val size = with(androidx.compose.ui.platform.LocalDensity.current) { (minOf(maxWidth, maxHeight) * 0.46f).toSp() }
        Text(letter, style = Type.displayM.copy(fontSize = size, lineHeight = size))
    }
}

// ---------- Componenti ----------

/** Barrette che ballano accanto al brano in riproduzione. */
@Composable
fun EqBars(playing: Boolean, color: Color, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "eq")
    val levels = listOf(420, 560, 380).map { d ->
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

/** Play/pausa tondo, pieno d'accento, con un anello che respira mentre suona. */
@Composable
fun PlayButton(playing: Boolean, accent: Color, size: Dp, onClick: () -> Unit) {
    val breath by rememberInfiniteTransition(label = "breath")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(3200, easing = Motion.Standard), RepeatMode.Reverse), label = "b")
    Box(
        Modifier.size(size).bouncy(pressedScale = 0.92f, onClick = onClick)
            .drawBehind {
                if (playing) drawCircle(accent.copy(alpha = 0.10f + 0.14f * breath), this.size.minDimension * (0.55f + 0.05f * breath))
            }
            .clip(CircleShape).background(DF.fill(accent)),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            playing,
            transitionSpec = { (scaleIn(spring(0.42f, 380f), 0.4f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.4f) + fadeOut()) },
            label = "playIcon",
        ) { p ->
            Icon(if (p) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (p) "Pausa" else "Riproduci", tint = DF.OnPrimary, modifier = Modifier.size(size * 0.5f))
        }
    }
}

/** Il marchio di D Music: una D fatta di onde d'oro che si disegna da sola. */
@Composable
fun Logo(progress: Float, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val s = size.minDimension
        val stroke = s * 0.085f
        val brush = Brush.linearGradient(listOf(DF.Secondary, DF.Primary, DF.PrimaryStrong), Offset.Zero, Offset(s, s))
        val left = s * 0.22f
        val top = s * 0.14f
        val bottom = s * 0.86f
        val stem = (progress * 3f).coerceIn(0f, 1f)
        if (stem > 0f) drawLine(brush, Offset(left, bottom), Offset(left, bottom - (bottom - top) * stem), stroke, StrokeCap.Round)
        for (i in 0..2) {
            val p = (progress * 3f - 0.5f - i * 0.5f).coerceIn(0f, 1f)
            if (p <= 0f) continue
            // Metà destra di un'ellisse centrata sull'asta: le onde partono e tornano all'asta.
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
fun ProgressLine(value: Float, modifier: Modifier = Modifier, accent: Color = DF.Primary) {
    Box(modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(DF.SurfaceHigher)) {
        Box(Modifier.fillMaxWidth(value.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(accent))
    }
}

/** Una riga che si rimpicciolisce finché entra, invece di essere tagliata. */
@Composable
fun FitText(text: String, style: TextStyle, modifier: Modifier = Modifier) = Text(
    text, modifier, style = style, maxLines = 1, softWrap = false,
    autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp),
)

@Composable
fun Chip(text: String, active: Boolean, icon: ImageVector? = null, accent: Color = DF.Primary, onClick: () -> Unit) {
    val bg by animateColorAsState(if (active) accent else DF.Surface, tween(260), label = "chipBg")
    val fg by animateColorAsState(if (active) DF.OnPrimary else DF.Text, tween(260), label = "chipFg")
    val line by animateColorAsState(if (active) accent else DF.Line, tween(260), label = "chipLine")
    Row(
        Modifier.bouncy(pressedScale = 0.92f, onClick = onClick).heightIn(min = 40.dp).clip(CircleShape).background(bg)
            .border(1.dp, line, CircleShape).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(16.dp))
        Text(text, style = Type.labelL.copy(color = fg), maxLines = 1)
    }
}

@Composable
fun GoldButton(
    text: String, icon: ImageVector? = null, modifier: Modifier = Modifier,
    filled: Boolean = true, dense: Boolean = false, accent: Color = DF.Primary, onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(if (dense) 14.dp else 18.dp)
    val fg = if (filled) DF.OnPrimary else DF.Text
    Row(
        modifier.bouncy(pressedScale = 0.95f, onClick = onClick).clip(shape)
            .then(if (filled) Modifier.background(DF.fill(accent)) else Modifier.background(DF.Surface).border(1.dp, DF.LineStrong, shape))
            .padding(horizontal = if (dense) 12.dp else 18.dp, vertical = if (dense) 10.dp else 15.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
            Gap(w = 8.dp)
        }
        FitText(text, Type.labelL.copy(fontSize = if (dense) 13.sp else 15.sp, color = fg))
    }
}

@Composable
fun Pill(text: String, color: Color = DF.Primary) = Text(
    text, style = Type.labelS.copy(color = color), maxLines = 1,
    modifier = Modifier.clip(CircleShape).background(color.copy(alpha = 0.14f)).border(1.dp, color.copy(alpha = 0.32f), CircleShape)
        .padding(horizontal = 9.dp, vertical = 3.dp),
)

/** La superficie delle card: gradiente verticale caldo e bordo sottile. */
fun Modifier.card(radius: Dp = 26.dp): Modifier {
    val shape = RoundedCornerShape(radius)
    return clip(shape).background(Brush.verticalGradient(listOf(DF.SurfaceHigh, DF.Surface))).border(1.dp, DF.Line, shape)
}

/** Titolo di sezione, con un sottotitolo e, a destra, un'azione. */
@Composable
fun SectionHeader(title: String, subtitle: String? = null, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.headlineS)
            if (subtitle != null) Text(subtitle, style = Type.bodyM)
        }
        Gap(w = 12.dp)
        action()
    }
}

@Composable
fun IconBtn(icon: ImageVector, desc: String, tint: Color = DF.Text, size: Dp = 44.dp, onClick: () -> Unit) {
    Box(Modifier.size(size).bouncy(pressedScale = 0.92f, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = tint, modifier = Modifier.size(size * 0.56f))
    }
}

/** Campo di testo: bordo d'oro a fuoco; con [icon] è un campo di ricerca e si svuota con la X. */
@Composable
fun Field(
    value: String, hint: String, modifier: Modifier = Modifier, icon: ImageVector? = null,
    type: KeyboardType = KeyboardType.Text, secret: Boolean = false, onChange: (String) -> Unit,
) {
    var focus by remember { mutableStateOf(false) }
    val line by animateColorAsState(if (focus) DF.Primary else DF.LineStrong, tween(260), label = "field")
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.fillMaxWidth().height(52.dp).clip(shape).background(DF.Bg.copy(alpha = 0.7f)).border(1.dp, line, shape).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = if (focus) DF.Primary else DF.Muted, modifier = Modifier.size(22.dp))
            Gap(w = 10.dp)
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Text(hint, style = Type.bodyM, maxLines = 1, modifier = Modifier.clearAndSetSemantics { })
            BasicTextField(
                value, onChange, singleLine = true,
                textStyle = Type.bodyL.copy(color = DF.Text),
                cursorBrush = SolidColor(DF.Primary),
                keyboardOptions = KeyboardOptions(keyboardType = type, autoCorrectEnabled = if (type == KeyboardType.Text && !secret) null else false),
                visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                modifier = Modifier.fillMaxWidth().onFocusChanged { focus = it.isFocused }.semantics { contentDescription = hint },
            )
        }
        if (icon != null) AnimatedVisibility(value.isNotEmpty(), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
            IconBtn(Icons.Rounded.Close, "Cancella", DF.Muted, 40.dp) { onChange("") }
        }
    }
}

@Composable
fun Gap(h: Dp = 0.dp, w: Dp = 0.dp) = Spacer(Modifier.height(h).width(w))
