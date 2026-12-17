package app.dmusic

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Il server D Music (la PWA su CasaOS) a cui è collegata l'app, con l'account entrato. */
data class ServerConfig(val url: String, val username: String, val token: String)

class ServerException(message: String, val status: Int = 0) : Exception(message) {
    /** Server non raggiungibile (niente rete, Tailscale spento, server giù): si riprova più tardi. */
    val offline: Boolean get() = status == 0 || status in 502..504
}

/** Cifra piccoli segreti con una chiave AES che non esce mai dall'Android Keystore. */
private object SecretBox {
    private const val ALIAS = "dmusic_server_secret"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return generator.generateKey()
    }

    fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val data = cipher.doFinal(plain.toByteArray())
        return b64(cipher.iv) + ":" + b64(data)
    }

    fun decrypt(value: String): String? = runCatching {
        val (iv, data) = value.split(":").map { Base64.decode(it, Base64.NO_WRAP) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(data))
    }.getOrNull()

    private fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
}

/**
 * Modalità server: la libreria arriva dal server e si ascolta in streaming; i progressi si sincronizzano
 * con la PWA (vince l'ultima modifica arrivata). Album e libri salvati offline restano sul telefono.
 * Una sola istanza per processo: la usano anche il lettore (cookie dello streaming) e le copertine.
 */
class Server private constructor(context: Context) {
    private val sp = context.getSharedPreferences("server", Context.MODE_PRIVATE)
    /** Preferenze da mandare al server: chiave → valore ("" = cancellata), in ordine di arrivo. */
    private val outbox = context.getSharedPreferences("server_outbox", Context.MODE_PRIVATE)
    private val stateFile = File(context.filesDir, "server_state.json")
    private val offlineDir = File(context.filesDir, "offline").apply { mkdirs() }
    private val mutex = Mutex()

    /** Null quando l'app usa la musica del telefono. */
    var config by mutableStateOf(load())
        private set
    /** Brani salvati sul telefono. */
    var saved by mutableStateOf(offlineDir.list().orEmpty().mapNotNull { it.toLongOrNull() }.toSet())
        private set
    /** Ultimo problema col server, mostrato in Info; null se tutto bene. */
    var problem by mutableStateOf<String?>(null)
    var folder by mutableStateOf("")
        private set

    val lastUrl: String get() = sp.getString(KEY_URL, "").orEmpty()
    val lastUsername: String get() = sp.getString(KEY_USER, "").orEmpty()

    /** Entra (o crea l'account) e ricomincia da zero con la libreria di quell'account. */
    suspend fun connect(input: String, username: String, password: String, invite: String?) {
        val url = normalizeUrl(input)
        val body = JSONObject().put("username", username.trim()).put("password", password)
        if (invite != null) body.put("invite", invite.trim())
        val token = withContext(Dispatchers.IO) {
            val c = open(url, if (invite != null) "/api/register" else "/api/login", "POST", null)
            try {
                c.setRequestProperty("Content-Type", "application/json")
                c.doOutput = true
                c.outputStream.use { it.write(body.toString().toByteArray()) }
                val code = c.responseCode
                if (code !in 200..299) throw ServerException(errorOf(c, code), code)
                c.headerFields.filterKeys { it.equals("Set-Cookie", ignoreCase = true) }.values.flatten()
                    .firstNotNullOfOrNull { Regex("$SESSION=([^;]+)").find(it)?.groupValues?.get(1) }
                    ?: throw ServerException("Il server non ha aperto la sessione: è davvero D Music?")
            } catch (e: IOException) {
                throw unreachable(e)
            } finally {
                c.disconnect()
            }
        }
        forget()
        sp.edit().putString(KEY_URL, url).putString(KEY_USER, username.trim()).putString(KEY_TOKEN, SecretBox.encrypt(token)).apply()
        config = load()
    }

    /** Torna alla musica del telefono: toglie anche i brani salvati offline, che sono di quell'account. */
    suspend fun disconnect() {
        config?.let { runCatching { request(it, "POST", "/api/logout") } }
        sp.edit().remove(KEY_TOKEN).apply()
        forget()
        config = null
    }

    private fun forget() {
        outbox.edit().clear().apply()
        stateFile.delete()
        offlineDir.listFiles()?.forEach { it.delete() }
        saved = emptySet()
        problem = null
        folder = ""
    }

    // ---------- libreria e preferenze ----------

    /** Una preferenza cambiata sul telefono, da mandare al server (null = cancellata). */
    fun queue(key: String, value: String?) = outbox.edit().putString(key, value ?: "").apply()

    /** Manda le preferenze in attesa; offline restano in coda. */
    suspend fun flush() = mutex.withLock { flushLocked() }

    private suspend fun flushLocked() {
        val c = config ?: return
        val pending = outbox.all.mapValues { it.value as String }
        if (pending.isEmpty()) return
        val body = JSONObject()
        pending.forEach { (k, v) -> body.put(k, if (v.isEmpty()) JSONObject.NULL else v) }
        request(c, "POST", "/api/prefs", body.toString().toByteArray(), "application/json")
        // Tolte solo se nel frattempo non sono cambiate di nuovo.
        val edit = outbox.edit()
        pending.forEach { (k, v) -> if (outbox.getString(k, null) == v) edit.remove(k) }
        edit.apply()
    }

    /**
     * Manda le modifiche in attesa, poi chiede al server libreria e preferenze. Le preferenze del server
     * vanno in [prefs] (tranne quelle ancora in coda). Ritorna i brani se cambiati, altrimenti null.
     */
    suspend fun pull(prefs: Prefs): JSONArray? = mutex.withLock {
        val c = config ?: return null
        flushLocked()
        val cached = cached()
        val since = cached?.optLong("revision", -1) ?: -1
        val state = JSONObject(request(c, "GET", "/api/state" + if (since >= 0) "?since=$since" else ""))
        folder = state.optString("folder")
        problem = null
        val waiting = outbox.all.keys
        val changedGroups = prefs.applyServer(state.optJSONObject("prefs") ?: JSONObject(), waiting)
        if (state.optBoolean("unchanged")) return if (changedGroups) cached?.optJSONArray("tracks") else null
        withContext(Dispatchers.IO) {
            val tmp = File(stateFile.parentFile, stateFile.name + ".part")
            tmp.writeText(JSONObject().put("revision", state.optLong("revision")).put("tracks", state.getJSONArray("tracks")).toString())
            tmp.renameTo(stateFile)
        }
        state.getJSONArray("tracks")
    }

    /** L'ultima libreria ricevuta, per partire subito e per ascoltare offline. */
    fun cached(): JSONObject? = runCatching { JSONObject(stateFile.readText()) }.getOrNull()

    fun streamUri(id: Long): Uri {
        val file = File(offlineDir, id.toString())
        return if (id in saved && file.exists()) Uri.fromFile(file) else Uri.parse("${config?.url}/api/stream/$id")
    }

    /** Il cookie per lo streaming dal server, solo verso il server. */
    fun headersFor(uri: Uri): Map<String, String> {
        val c = config ?: return emptyMap()
        return if (uri.toString().startsWith(c.url + "/")) mapOf("Cookie" to "$SESSION=${c.token}") else emptyMap()
    }

    // ---------- copertine e offline ----------

    fun cover(id: Long): Bitmap? {
        val local = File(offlineDir, "$id.jpg")
        val bytes = if (local.exists()) local.readBytes() else {
            val c = config ?: return null
            val conn = open(c.url, "/api/cover/$id", "GET", c.token)
            try {
                if (conn.responseCode != 200) return null
                conn.inputStream.use { it.readBytes() }
            } catch (e: IOException) {
                return null
            } finally {
                conn.disconnect()
            }
        }
        // Le copertine dei file possono essere enormi: ridotte a circa 600 px come le miniature del telefono.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 600) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    /**
     * Scarica i brani (e le copertine) dati; [progress] va da 0 a 1. Più brani insieme per andare veloci;
     * quelli già sul telefono si saltano, così un download interrotto riparte da dove era arrivato.
     */
    suspend fun save(tracks: List<Track>, progress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val c = config ?: return@withContext
        val todo = tracks.filter { it.id !in saved || !File(offlineDir, it.id.toString()).exists() }
        if (todo.isEmpty()) return@withContext withContext(Dispatchers.Main) { progress(1f) }
        val done = AtomicInteger(tracks.size - todo.size)
        val gate = Semaphore(PARALLEL)
        coroutineScope {
            todo.forEach { t ->
                launch {
                    gate.withPermit {
                        val file = File(offlineDir, t.id.toString())
                        if (!file.exists()) download(c, "/api/stream/${t.id}", file)
                        val cover = File(offlineDir, "${t.id}.jpg")
                        if (!cover.exists()) runCatching { download(c, "/api/cover/${t.id}", cover) }
                    }
                    val n = done.incrementAndGet()
                    withContext(Dispatchers.Main) {
                        saved = saved + t.id
                        progress(n.toFloat() / tracks.size)
                    }
                }
            }
        }
    }

    fun remove(tracks: List<Track>) {
        tracks.forEach { File(offlineDir, it.id.toString()).delete(); File(offlineDir, "${it.id}.jpg").delete() }
        saved = saved - tracks.map { it.id }.toSet()
    }

    private fun download(c: ServerConfig, path: String, target: File) {
        val conn = open(c.url, path, "GET", c.token)
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw ServerException(errorOf(conn, code), code)
            val temp = File(target.parentFile, target.name + ".part")
            conn.inputStream.use { input -> temp.outputStream().use { input.copyTo(it, 64 * 1024) } }
            temp.renameTo(target)
        } catch (e: IOException) {
            throw unreachable(e)
        } finally {
            conn.disconnect()
        }
    }

    // ---------- HTTP ----------

    private suspend fun request(c: ServerConfig, method: String, path: String, body: ByteArray? = null, type: String? = null): String =
        withContext(Dispatchers.IO) {
            val conn = open(c.url, path, method, c.token)
            try {
                if (body != null) {
                    conn.setRequestProperty("Content-Type", type)
                    conn.doOutput = true
                    conn.outputStream.use { it.write(body) }
                }
                val code = conn.responseCode
                if (code !in 200..299) throw ServerException(errorOf(conn, code), code)
                conn.inputStream.bufferedReader().use { it.readText() }
            } catch (e: IOException) {
                throw unreachable(e)
            } finally {
                conn.disconnect()
            }
        }

    private fun open(base: String, path: String, method: String, token: String?): HttpURLConnection =
        (URL(base + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 60_000
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
            if (token != null) setRequestProperty("Cookie", "$SESSION=$token")
        }

    private fun errorOf(c: HttpURLConnection, code: Int): String {
        val text = runCatching { c.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull().orEmpty()
        val message = runCatching { JSONObject(text).optString("error") }.getOrNull()?.takeIf { it.isNotBlank() }
        return when {
            code == 401 && message == "Accesso richiesto" -> "Sessione scaduta: entra di nuovo da Info → Server"
            message != null -> message
            code in 300..399 -> "Il server risponde con un reindirizzamento: controlla l'indirizzo (http o https, porta)"
            else -> "Errore del server ($code)"
        }
    }

    private fun unreachable(e: IOException) = ServerException(
        if (e is javax.net.ssl.SSLException) "Certificato HTTPS non valido: controlla l'indirizzo"
        else "Server non raggiungibile: controlla la connessione (e Tailscale)",
    )

    private fun load(): ServerConfig? {
        val url = sp.getString(KEY_URL, null)?.takeIf { it.isNotBlank() } ?: return null
        val token = sp.getString(KEY_TOKEN, null)?.let { SecretBox.decrypt(it) } ?: return null
        return ServerConfig(url, sp.getString(KEY_USER, "").orEmpty(), token)
    }

    companion object {
        private const val SESSION = "dmusic_session"
        private const val KEY_URL = "url"
        private const val KEY_USER = "username"
        private const val KEY_TOKEN = "token"
        /** Download in parallelo: abbastanza da riempire la rete di casa senza soffocare il server. */
        private const val PARALLEL = 4

        @Volatile private var instance: Server? = null
        fun get(context: Context): Server = instance ?: synchronized(this) {
            instance ?: Server(context.applicationContext).also { instance = it }
        }

        /** "casaos.tail1234.ts.net:10000" → "https://casaos.tail1234.ts.net:10000", senza la barra finale. */
        fun normalizeUrl(input: String): String {
            val trimmed = input.trim().trimEnd('/')
            return if (Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)) trimmed else "https://$trimmed"
        }
    }
}
