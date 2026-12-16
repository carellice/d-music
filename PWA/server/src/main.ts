import { createServer as createHttp, type IncomingMessage, type ServerResponse } from 'node:http'
import { createServer as createHttps } from 'node:https'
import { createReadStream, createWriteStream, existsSync, mkdirSync, readFileSync, renameSync, rmSync, statSync } from 'node:fs'
import { pipeline } from 'node:stream/promises'
import { randomBytes } from 'node:crypto'
import { basename, extname, join, normalize } from 'node:path'
import * as data from './db.ts'
import * as accounts from './accounts.ts'
import { audioTypes, cover, freshen, scan, scanning, trackFile } from './scan.ts'

const PORT = Number(process.env.PORT ?? 8080)
const HTTPS_PORT = Number(process.env.HTTPS_PORT ?? 8443)
const publicDir = process.env.PUBLIC_DIR ?? join(import.meta.dirname, '..', 'public')
const certDir = join(data.dataDir, 'certs')
// The version the updater compares with GitHub: bump it in package.json to release.
const VERSION = JSON.parse(readFileSync(join(import.meta.dirname, '..', 'package.json'), 'utf8')).version as string

// Node runs this file with type stripping: no enums, namespaces or parameter properties.
class HttpError extends Error {
  status: number
  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

// --- helpers ---------------------------------------------------------------------------------

function json(res: ServerResponse, status: number, body: unknown) {
  const text = JSON.stringify(body)
  res.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' })
  res.end(text)
}

async function readBody(req: IncomingMessage, limit = 25 * 1024 * 1024): Promise<Buffer> {
  const chunks: Buffer[] = []
  let size = 0
  for await (const chunk of req) {
    size += (chunk as Buffer).length
    if (size > limit) throw new HttpError(413, 'File troppo grande')
    chunks.push(chunk as Buffer)
  }
  return Buffer.concat(chunks)
}

async function readJson<T>(req: IncomingMessage): Promise<T> {
  const body = await readBody(req)
  try {
    return JSON.parse(body.toString('utf8')) as T
  } catch {
    throw new HttpError(400, 'Richiesta non valida')
  }
}

function cookies(req: IncomingMessage): Record<string, string> {
  const out: Record<string, string> = {}
  for (const part of (req.headers.cookie ?? '').split(';')) {
    const [k, ...v] = part.trim().split('=')
    if (k) out[k] = decodeURIComponent(v.join('='))
  }
  return out
}

const secure = (req: IncomingMessage) =>
  (req.socket as { encrypted?: boolean }).encrypted === true || req.headers['x-forwarded-proto'] === 'https'

// --- auth: one account per person, each with its own data -----------------------------------

const SESSION = 'dmusic_session'

const sessionUser = (req: IncomingMessage) => accounts.sessionUser(cookies(req)[SESSION])

function startSession(req: IncomingMessage, res: ServerResponse, userId: number) {
  const token = accounts.startSession(userId)
  const flags = `Path=/; HttpOnly; SameSite=Lax; Max-Age=${60 * 60 * 24 * 400}${secure(req) ? '; Secure' : ''}`
  res.setHeader('Set-Cookie', `${SESSION}=${token}; ${flags}`)
}

function clearSession(res: ServerResponse) {
  res.setHeader('Set-Cookie', `${SESSION}=; Path=/; HttpOnly; SameSite=Lax; Max-Age=0`)
}

/** Account mistakes (name taken, short password...) reach the user as they are. */
function accountCall(work: () => void) {
  try {
    work()
  } catch (e) {
    if (e instanceof accounts.AccountError) throw new HttpError(400, e.message)
    throw e
  }
}

// --- static files ----------------------------------------------------------------------------

const types: Record<string, string> = {
  '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8',
  '.json': 'application/json', '.webmanifest': 'application/manifest+json', '.png': 'image/png', '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg', '.webp': 'image/webp', '.svg': 'image/svg+xml', '.ttf': 'font/ttf', '.woff2': 'font/woff2',
  '.ico': 'image/x-icon', '.crt': 'application/x-x509-ca-cert', '.txt': 'text/plain; charset=utf-8',
}

/** Sends a file, with HTTP ranges ("bytes=start-end") so audio can be sought and Safari can play it. */
function sendFile(req: IncomingMessage, res: ServerResponse, file: string, cache: string, type?: string) {
  const stat = statSync(file)
  const etag = `"${stat.size.toString(16)}-${stat.mtimeMs.toString(16)}"`
  const headers = {
    'Content-Type': type ?? types[extname(file).toLowerCase()] ?? 'application/octet-stream',
    'Cache-Control': cache,
    'Accept-Ranges': 'bytes',
    ETag: etag,
  }
  const range = /^bytes=(\d*)-(\d*)$/.exec(req.headers.range ?? '')
  if (range && (range[1] || range[2])) {
    let start = range[1] ? Number(range[1]) : stat.size - Number(range[2])
    let end = range[1] && range[2] ? Number(range[2]) : stat.size - 1
    start = Math.max(0, start)
    end = Math.min(end, stat.size - 1)
    if (start > end) {
      res.writeHead(416, { 'Content-Range': `bytes */${stat.size}` })
      res.end()
      return
    }
    res.writeHead(206, { ...headers, 'Content-Range': `bytes ${start}-${end}/${stat.size}`, 'Content-Length': end - start + 1 })
    if (req.method === 'HEAD') res.end()
    else createReadStream(file, { start, end }).pipe(res)
    return
  }
  if (req.headers['if-none-match'] === etag) {
    res.writeHead(304)
    res.end()
    return
  }
  res.writeHead(200, { ...headers, 'Content-Length': stat.size })
  if (req.method === 'HEAD') res.end()
  else createReadStream(file).pipe(res)
}

function serveStatic(req: IncomingMessage, res: ServerResponse, path: string) {
  const clean = normalize(decodeURIComponent(path)).replace(/^([/\\])+/, '')
  const file = join(publicDir, clean)
  if (file.startsWith(publicDir) && clean && existsSync(file) && statSync(file).isFile()) {
    const immutable = clean.startsWith('assets')
    sendFile(req, res, file, immutable ? 'public, max-age=31536000, immutable' : 'no-cache')
    return
  }
  // Single page app: every other path gets the shell.
  sendFile(req, res, join(publicDir, 'index.html'), 'no-cache')
}

// --- API -------------------------------------------------------------------------------------

type Handler = (req: IncomingMessage, res: ServerResponse, params: string[], url: URL, user: accounts.User) => Promise<void> | void
const routes: [string, RegExp, Handler][] = []
const route = (method: string, pattern: string, handler: Handler) =>
  routes.push([method, new RegExp('^' + pattern.replace(/:\w+/g, '([^/]+)') + '$'), handler])

route('GET', '/api/session', (req, res) => {
  const user = sessionUser(req)
  json(res, 200, { loggedIn: user != null, username: user?.username ?? null, version: VERSION, invite: Boolean(process.env.INVITE_CODE?.trim()) })
})

route('POST', '/api/register', async (req, res) => {
  const { username, password, invite } = await readJson<{ username?: string; password?: string; invite?: string }>(req)
  accountCall(() => {
    const user = accounts.register(String(username ?? ''), String(password ?? ''), String(invite ?? ''))
    startSession(req, res, user.id)
    json(res, 200, { username: user.username })
  })
})

route('POST', '/api/login', async (req, res) => {
  const { username, password } = await readJson<{ username?: string; password?: string }>(req)
  const user = accounts.login(String(username ?? ''), String(password ?? ''))
  if (!user) {
    await new Promise((r) => setTimeout(r, 800))
    throw new HttpError(401, 'Nome utente o password sbagliati')
  }
  startSession(req, res, user.id)
  json(res, 200, { username: user.username })
})

route('POST', '/api/logout', (req, res) => {
  const token = cookies(req)[SESSION]
  if (token) accounts.endSession(token)
  clearSession(res)
  json(res, 200, { ok: true })
})

route('POST', '/api/account/password', async (req, res, _p, _u, user) => {
  const { current, password } = await readJson<{ current?: string; password?: string }>(req)
  accountCall(() => accounts.changePassword(user.id, String(current ?? ''), String(password ?? '')))
  json(res, 200, { ok: true })
})

route('POST', '/api/account/delete', async (req, res, _p, _u, user) => {
  const { password } = await readJson<{ password?: string }>(req)
  accountCall(() => accounts.deleteAccount(user.id, String(password ?? '')))
  clearSession(res)
  json(res, 200, { ok: true })
})

/**
 * Everything the app shows: the prefs (small, always) and the tracks, only when the library changed
 * since [since]. Opening the app rescans the folder if the last scan is more than 2 minutes old.
 */
route('GET', '/api/state', async (_req, res, _p, url) => {
  await freshen(2 * 60 * 1000)
  const rev = data.libraryRevision()
  const base = { revision: rev, scanning: scanning(), folder: folderName(), prefs: data.prefs() }
  if (url.searchParams.get('since') === String(rev)) json(res, 200, { ...base, unchanged: true })
  else json(res, 200, { ...base, tracks: data.tracks() })
})

/** Only the keys that changed: { "spot_123": "2:61000", "lastBook": "123" }; null removes a key. */
route('POST', '/api/prefs', async (req, res) => {
  const body = await readJson<Record<string, unknown>>(req)
  const changes: Record<string, string | null> = {}
  for (const [key, value] of Object.entries(body ?? {})) {
    if (!data.prefKey.test(key) || (value !== null && typeof value !== 'string') || (value?.length ?? 0) > 200_000) {
      throw new HttpError(400, 'Preferenza non valida')
    }
    changes[key] = value as string | null
  }
  data.setPrefs(changes)
  json(res, 200, { prefs: data.prefs() })
})

route('POST', '/api/scan', async (_req, res) => {
  await scan()
  json(res, 200, { revision: data.libraryRevision() })
})

/** The audio file, with HTTP ranges so the player can seek. */
route('GET', '/api/stream/:id', (req, res, [id]) => {
  const found = trackFile(Number(id))
  if (!found) throw new HttpError(404, 'Brano non trovato')
  sendFile(req, res, found.file, 'private, max-age=3600', audioTypes[extname(found.file).toLowerCase()])
})

route('GET', '/api/cover/:id', async (_req, res, [id]) => {
  const art = await cover(Number(id))
  if (!art) throw new HttpError(404, 'Nessuna copertina')
  res.writeHead(200, { 'Content-Type': art.type, 'Content-Length': art.bytes.length, 'Cache-Control': 'private, max-age=86400' })
  res.end(art.bytes)
})

/** Characters that can't be in a file or folder name, on the server or on the shares that expose it. */
function safeName(raw: string): string {
  return raw.replace(/[\u0000-\u001f/\\:*?"<>|]/g, ' ').replace(/\s+/g, ' ').slice(0, 150).replace(/^[.\s]+|[.\s]+$/g, '')
}

/**
 * Uploads one audio file into the account folder: music into "Musica/", a book into
 * "Audiolibri/<title>/" (the folder name is what makes it a book, like on the phone).
 */
route('POST', '/api/upload', async (req, res, _p, url) => {
  const name = safeName(url.searchParams.get('name') ?? '')
  const ext = extname(name).toLowerCase()
  if (!name || !audioTypes[ext]) throw new HttpError(400, 'Formato non supportato: carica file mp3, m4a, m4b, aac, flac, ogg, opus o wav')
  const book = url.searchParams.get('kind') === 'book'
  const title = safeName(url.searchParams.get('title') ?? '')
  if (book && !title) throw new HttpError(400, 'Scrivi il titolo del libro')
  const dir = book ? join(data.root(), 'Audiolibri', title) : join(data.root(), 'Musica')
  mkdirSync(dir, { recursive: true })
  let target = join(dir, name)
  for (let i = 2; existsSync(target); i++) target = join(dir, `${basename(name, ext)} (${i})${ext}`)
  const temp = join(dir, `.${randomBytes(6).toString('hex')}.part`)
  let size = 0
  const limit = 4 * 1024 ** 3
  req.on('data', (chunk: Buffer) => {
    size += chunk.length
    if (size > limit) req.destroy(new HttpError(413, 'File troppo grande'))
  })
  try {
    await pipeline(req, createWriteStream(temp))
  } catch (e) {
    rmSync(temp, { force: true })
    throw e instanceof HttpError ? e : new HttpError(400, 'Caricamento interrotto')
  }
  renameSync(temp, target)
  await scan()
  json(res, 200, { revision: data.libraryRevision() })
})

/** The name of the account folder as the user sees it on the server (shown in Info). */
const folderName = () => join(process.env.MEDIA_HOST_DIR ?? data.mediaDir, basename(data.root())).replaceAll('\\', '/')

// --- server ----------------------------------------------------------------------------------

const open = new Set(['/api/session', '/api/register', '/api/login', '/api/logout'])

async function handle(req: IncomingMessage, res: ServerResponse) {
  const url = new URL(req.url ?? '/', 'http://localhost')
  const path = url.pathname
  try {
    if (path === '/certificato' || path === '/dmusic-ca.crt') {
      const ca = join(certDir, 'dmusic-ca.crt')
      if (!existsSync(ca)) throw new HttpError(404, 'HTTPS locale non attivo')
      if (path === '/dmusic-ca.crt') sendFile(req, res, ca, 'no-cache')
      else {
        res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' })
        res.end(certificatePage(req))
      }
      return
    }
    if (path.startsWith('/api/')) {
      const user = sessionUser(req)
      if (!open.has(path) && !user) throw new HttpError(401, 'Accesso richiesto')
      for (const [method, pattern, handler] of routes) {
        const match = pattern.exec(path)
        if (match && (method === req.method || (method === 'GET' && req.method === 'HEAD'))) {
          // Everything the handler reads or writes belongs to the logged in account.
          if (user) await data.withUser(user, () => handler(req, res, match.slice(1), url, user))
          else await handler(req, res, match.slice(1), url, { id: 0, username: '' })
          return
        }
      }
      throw new HttpError(404, 'Non trovato')
    }
    serveStatic(req, res, path)
  } catch (e) {
    const status = e instanceof HttpError ? e.status : 500
    if (status === 500) console.error(e)
    if (!res.headersSent) json(res, status, { error: e instanceof HttpError ? e.message : 'Errore del server' })
    else res.end()
  }
}

/** How to trust the local certificate authority, for the "HTTPS in casa" mode. */
function certificatePage(req: IncomingMessage): string {
  const host = (req.headers.host ?? '').split(':')[0]
  return `<!doctype html><html lang="it"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>D Music · certificato</title><style>body{font-family:system-ui,sans-serif;background:#0B0918;color:#F5F2FF;max-width:560px;margin:auto;padding:24px;line-height:1.5}
a.b{display:inline-block;background:linear-gradient(90deg,#FF5E7E,#C850FF);color:#fff;padding:14px 22px;border-radius:99px;text-decoration:none;font-weight:600}li{margin:6px 0}</style></head><body>
<h1>Installa il certificato di D Music</h1><p>Serve una volta sola per telefono: dopo, D Music si apre in HTTPS e si può installare come app.</p>
<p><a class="b" href="/dmusic-ca.crt">Scarica il certificato</a></p>
<h3>Android</h3><ol><li>Scarica il file qui sopra.</li><li>Impostazioni → Sicurezza e privacy → Altre impostazioni di sicurezza → Installa da memoria → <b>Certificato CA</b>.</li><li>Scegli <i>dmusic-ca.crt</i> e conferma.</li></ol>
<h3>iPhone</h3><ol><li>Apri questa pagina con Safari e scarica il file.</li><li>Impostazioni → Profilo scaricato → Installa.</li><li>Impostazioni → Generali → Info → Impostazioni attendibilità certificati → attiva <i>D Music CA</i>.</li></ol>
<p>Poi apri <b>https://${host}:${HTTPS_PORT}</b></p></body></html>`
}

/** The Android app read MediaStore on every start; here every account folder is rescanned each hour. */
async function scanAll() {
  for (const user of accounts.users()) {
    await data.withUser(user, scan).catch((e) => console.error(`Scansione di ${user.username} non riuscita`, e))
  }
}
void scanAll()
setInterval(scanAll, 60 * 60 * 1000)

createHttp(handle).listen(PORT, () => console.log(`D Music ${VERSION} su http://0.0.0.0:${PORT}`))

const cert = join(certDir, 'server.crt')
const key = join(certDir, 'server.key')
if (existsSync(cert) && existsSync(key)) {
  createHttps({ cert: readFileSync(cert), key: readFileSync(key) }, handle)
    .listen(HTTPS_PORT, () => console.log(`D Music in HTTPS su https://0.0.0.0:${HTTPS_PORT}`))
}
