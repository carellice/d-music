package app.dmusic

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Info → Server: collega l'app all'account sul server D Music (CasaOS) o torna alla musica del telefono. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ServerSection(hub: Hub, modifier: Modifier = Modifier) {
    val server = hub.server
    val config = server.config
    val scope = rememberCoroutineScope()
    Column(modifier) {
        if (config != null) {
            SectionHeader("Server", "${config.username} su ${config.url}") {
                if (server.problem != null) Pill("Offline", DF.Error) else Pill("Collegata", DF.Success)
            }
            Gap(h = 10.dp)
            Text(
                server.problem?.let { "$it. Intanto usi la copia sul telefono e i brani salvati offline." }
                    ?: "Musica e audiolibri arrivano dal server. «Scarica tutto» li porta sul telefono per ascoltarli senza rete; in un album o libro, «Salva offline» scarica solo quello.",
                style = Type.bodyM.copy(color = if (server.problem != null) DF.Error else DF.Muted),
            )
            Gap(h = 14.dp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DownloadAll(hub)
                Chip("Aggiorna ora", false, Icons.Rounded.Refresh) { scope.launch { hub.refresh(force = true) } }
                Chip("Usa la musica del telefono", false, Icons.Rounded.PhoneAndroid) { hub.disconnectServer() }
            }
            return@Column
        }
        var open by remember { mutableStateOf(false) }
        SectionHeader("Server", "Ascolta la musica e gli audiolibri del tuo server D Music, con gli stessi progressi della versione web.")
        Gap(h = 14.dp)
        AnimatedVisibility(!open) { GoldButton("Collega un server", Icons.Rounded.Dns, Modifier.fillMaxWidth(), filled = false) { open = true } }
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
                    Chip("Ho già un account", !create) { create = false }
                    Chip("Creane uno", create) { create = true }
                }
                Field(url, "Indirizzo (es. casaos.tuonome.ts.net)", type = KeyboardType.Uri) { url = it }
                if (url.trim().startsWith("http://", ignoreCase = true)) {
                    Text("Senza HTTPS password e ascolti passano in chiaro: usalo solo in casa.", style = Type.bodyS.copy(color = DF.Primary))
                }
                Field(user, "Nome utente", type = KeyboardType.Ascii) { user = it }
                Field(password, "Password", type = KeyboardType.Password, secret = true) { password = it }
                if (create) Field(invite, "Codice di invito", type = KeyboardType.Ascii) { invite = it }
                error?.let { Text(it, style = Type.bodyM.copy(color = DF.Error)) }
                val ready = url.isNotBlank() && user.isNotBlank() && password.isNotEmpty() && (!create || invite.isNotBlank()) && !busy
                GoldButton(
                    if (busy) "Collego…" else if (create) "Crea account e collega" else "Entra e collega",
                    modifier = Modifier.fillMaxWidth(), filled = ready,
                ) {
                    if (!ready) return@GoldButton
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
                }
            }
        }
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
        missing == 0 -> "Tutto offline"
        missing == tracks.size -> "Scarica tutto (${tracks.size} brani)"
        else -> "Scarica il resto ($missing brani)"
    }
    Chip(text, missing == 0 || progress != null, if (missing == 0) Icons.Rounded.CloudDone else Icons.Rounded.CloudDownload) { if (progress == null && missing > 0) hub.saveAll() }
}

/** Nel dettaglio di album e libro, in modalità server: salva sul telefono o toglie. */
@Composable
fun OfflineChip(hub: Hub, album: Album, accent: Color) {
    if (hub.server.config == null) return
    val progress = hub.saving[album.key]
    val saved = album.tracks.all { it.id in hub.server.saved }
    val text = when {
        progress != null -> "Salvo… ${(progress * 100).toInt()}%"
        saved -> "Offline"
        else -> "Salva offline"
    }
    Chip(text, saved || progress != null, if (saved) Icons.Rounded.CloudDone else Icons.Rounded.CloudDownload, accent) {
        when {
            progress != null -> Unit
            saved -> hub.removeOffline(album)
            else -> hub.saveOffline(album)
        }
    }
}
