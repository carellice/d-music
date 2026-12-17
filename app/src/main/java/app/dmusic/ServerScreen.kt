package app.dmusic

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Info → Server: collega l'app all'account sul server D Music (CasaOS) o torna alla musica del telefono. */
@Composable
fun ServerSection(hub: Hub) {
    val server = hub.server
    val config = server.config
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth()) {
        Text("SERVER", style = Type.label)
        Gap(h = 8.dp)
        if (config != null) {
            Text("Collegata a ${config.url} come ${config.username}", style = Type.name)
            Gap(h = 4.dp)
            Text(
                server.problem?.let { "$it. Intanto usi la copia sul telefono e i brani salvati offline." }
                    ?: "Musica e audiolibri arrivano dal server. «Scarica tutto» li porta sul telefono per ascoltarli senza rete; in un album o libro, «Salva offline» scarica solo quello.",
                style = Type.small.copy(color = if (server.problem != null) Palette.amber else Palette.muted),
            )
            Gap(h = 12.dp)
            DownloadAll(hub)
            Gap(h = 8.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Aggiorna ora", false, Palette.teal) { scope.launch { hub.refresh(force = true) } }
                Chip("Usa la musica del telefono", false, Palette.coral) { hub.disconnectServer() }
            }
            return@Column
        }
        var open by remember { mutableStateOf(false) }
        Text(
            "Ascolta la musica e gli audiolibri del tuo server D Music, con gli stessi progressi della versione web.",
            style = Type.small,
        )
        Gap(h = 12.dp)
        AnimatedVisibility(!open) { Chip("Collega un server", false, Palette.magenta) { open = true } }
        AnimatedVisibility(open) {
            var url by remember { mutableStateOf(server.lastUrl) }
            var user by remember { mutableStateOf(server.lastUsername) }
            var password by remember { mutableStateOf("") }
            var invite by remember { mutableStateOf("") }
            var create by remember { mutableStateOf(false) }
            var busy by remember { mutableStateOf(false) }
            var error by remember { mutableStateOf<String?>(null) }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Ho già un account", !create, Palette.magenta) { create = false }
                    Chip("Creane uno", create, Palette.magenta) { create = true }
                }
                Field(url, "Indirizzo (es. casaos.tuonome.ts.net)", KeyboardType.Uri) { url = it }
                if (url.trim().startsWith("http://", ignoreCase = true)) {
                    Text("Senza HTTPS password e ascolti passano in chiaro: usalo solo in casa.", style = Type.small.copy(color = Palette.amber))
                }
                Field(user, "Nome utente") { user = it }
                Field(password, "Password", KeyboardType.Password, secret = true) { password = it }
                if (create) Field(invite, "Codice di invito") { invite = it }
                error?.let { Text(it, style = Type.small.copy(color = Palette.coral)) }
                val ready = url.isNotBlank() && user.isNotBlank() && password.isNotEmpty() && (!create || invite.isNotBlank()) && !busy
                Box(
                    Modifier.fillMaxWidth().height(52.dp).clip(CircleShape)
                        .background(if (ready) Brush.horizontalGradient(listOf(Palette.coral, Palette.magenta)) else SolidColor(Palette.line))
                        .bouncy {
                            if (!ready) return@bouncy
                            busy = true
                            error = null
                            scope.launch {
                                try {
                                    hub.connectServer(url, user, password, if (create) invite else null)
                                    hub.infoOpen = false
                                    hub.toast = "Collegata al server"
                                } catch (e: ServerException) {
                                    error = e.message
                                } catch (e: IllegalArgumentException) {
                                    error = "Indirizzo non valido"
                                }
                                busy = false
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (busy) "Collego…" else if (create) "Crea account e collega" else "Entra e collega",
                        style = Type.name.copy(color = if (ready) Color.White else Palette.muted, fontWeight = FontWeight.Bold),
                    )
                }
            }
        }
    }
}

@Composable
private fun Field(value: String, hint: String, type: KeyboardType = KeyboardType.Text, secret: Boolean = false, onChange: (String) -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(16.dp)).background(Palette.ink.copy(alpha = 0.6f))
            .border(1.dp, Palette.line, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) Text(hint, style = Type.body)
        BasicTextField(
            value, onChange, singleLine = true,
            textStyle = Type.name.copy(fontWeight = FontWeight.Normal),
            cursorBrush = SolidColor(Palette.coral),
            keyboardOptions = KeyboardOptions(keyboardType = type, autoCorrectEnabled = false),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** «Scarica tutto»: musica e audiolibri del server sul telefono, per ascoltarli senza rete. */
@Composable
private fun DownloadAll(hub: Hub) {
    val tracks = hub.allTracks
    if (tracks.isEmpty()) return
    val progress = hub.saving[ALL]
    val missing = tracks.count { it.id !in hub.server.saved }
    val text = when {
        progress != null -> "Scarico tutto… ${(progress * 100).toInt()}%"
        missing == 0 -> "Tutto offline ✓"
        missing == tracks.size -> "Scarica tutto (${tracks.size} brani)"
        else -> "Scarica il resto ($missing brani)"
    }
    Chip(text, missing == 0 || progress != null, Palette.magenta) { if (progress == null && missing > 0) hub.saveAll() }
}

/** Nel dettaglio di album e libro, in modalità server: salva sul telefono o toglie. */
@Composable
fun OfflineChip(hub: Hub, album: Album, color: Color) {
    if (hub.server.config == null) return
    val progress = hub.saving[album.key]
    val saved = album.tracks.all { it.id in hub.server.saved }
    val text = when {
        progress != null -> "Salvo… ${(progress * 100).toInt()}%"
        saved -> "Offline ✓"
        else -> "Salva offline"
    }
    Chip(text, saved || progress != null, color) {
        when {
            progress != null -> Unit
            saved -> hub.removeOffline(album)
            else -> hub.saveOffline(album)
        }
    }
}
