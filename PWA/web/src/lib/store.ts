import { useSyncExternalStore } from 'react'
import { api } from './api.ts'
import { buildLibrary, emptyLibrary, parsePlaylists, playlistsOf, withSubfolders, type Album, type Library, type Track } from '../../../shared/library.ts'

// The Hub of the Android app (Hub.kt) without the player: library, prefs, what is open on screen.
// The library and the prefs come from the server (GET /api/state) and are cached per account on the
// device, so the app opens at once, also without connection.

export type Session = { username: string; version: string }

export type Section = 'music' | 'books'

export type MusicTab = 'songs' | 'artists' | 'albums' | 'folders' | 'playlists'
export const musicTabs: [MusicTab, string][] = [['songs', 'Brani'], ['artists', 'Artisti'], ['albums', 'Album'], ['folders', 'Cartelle'], ['playlists', 'Playlist']]

type Store = {
  /** undefined while checking, null when nobody is logged in. */
  session: Session | null | undefined
  invite: boolean
  version: string
  tracks: Track[] | null
  revision: number
  scanning: boolean
  folder: string
  prefs: Record<string, string>
  library: Library
  loaded: boolean
  section: Section
  /** Album, artist, folder or playlist open in the music (by key). */
  openAlbum: string | null
  /** The ones it was opened from, still open below it: a subfolder is above its folder. */
  below: string[]
  musicTab: MusicTab
  /** The song held down, with the playlist it was in (for «Togli dalla playlist»). */
  trackMenu: { track: Track; playlist: string | null } | null
  queueOpen: boolean
  openBook: string | null
  playerOpen: boolean
  infoOpen: boolean
  toast: string | null
  /** Version of a new web app waiting in the service worker. */
  update: string | null
  /** The opening is over: the animated titles start from here. */
  splashDone: boolean
}

const LAST_USER = 'dmusic.user'
const cacheKey = (user: string) => `dmusic.cache.${user.toLowerCase()}`
const outboxKey = (user: string) => `dmusic.outbox.${user.toLowerCase()}`

export function read(key: string): string | null {
  try { return localStorage.getItem(key) } catch { return null }
}

export function write(key: string, value: string | null) {
  try {
    if (value == null) localStorage.removeItem(key)
    else localStorage.setItem(key, value)
  } catch { /* too big or private mode */ }
}

const parse = <T,>(raw: string | null, fallback: T): T => {
  try { return raw ? (JSON.parse(raw) as T) : fallback } catch { return fallback }
}

let user = read(LAST_USER) ?? ''

let store: Store = {
  session: undefined,
  invite: false,
  version: '',
  tracks: null,
  revision: -1,
  scanning: false,
  folder: '',
  prefs: {},
  library: emptyLibrary,
  loaded: false,
  section: 'music',
  openAlbum: null,
  below: [],
  musicTab: 'songs',
  trackMenu: null,
  queueOpen: false,
  openBook: null,
  playerOpen: false,
  infoOpen: false,
  toast: null,
  update: null,
  splashDone: false,
}
const listeners = new Set<() => void>()

export function set(patch: Partial<Store>) {
  store = { ...store, ...patch }
  listeners.forEach((l) => l())
}

export function useStore<T>(selector: (s: Store) => T): T {
  return useSyncExternalStore(
    (l) => {
      listeners.add(l)
      return () => listeners.delete(l)
    },
    () => selector(store),
  )
}

export const getStore = () => store
export const currentUser = () => user

// --- prefs (Prefs in Library.kt) ---------------------------------------------------------------

const list = (raw: string | undefined): string[] => parse<string[]>(raw ?? null, [])

/** Prefs not yet on the server (sent at the next refresh), so nothing is lost without connection. */
let outbox: Record<string, string | null> = {}

function rebuild(tracks: Track[] | null, prefs: Record<string, string>) {
  const library = tracks ? buildLibrary(tracks, list(prefs.asBook), list(prefs.asMusic)) : emptyLibrary
  // The open album or book points to the freshly built one, or closes if it's gone.
  const below = store.below.filter((k) => groupIn(library, prefs, k) != null)
  const openAlbum = store.openAlbum != null && groupIn(library, prefs, store.openAlbum) == null ? below.pop() ?? null : store.openAlbum
  const bookGone = store.openBook != null && !library.books.some((a) => a.key === store.openBook)
  set({ tracks, prefs, library, openAlbum, below, ...(bookGone ? { openBook: null } : {}) })
}

function saveCache() {
  write(cacheKey(user), JSON.stringify({ tracks: store.tracks, revision: store.revision, prefs: store.prefs, folder: store.folder }))
}

let flushing: Promise<void> | null = null

function flushPrefs(): Promise<void> {
  if (flushing || Object.keys(outbox).length === 0) return flushing ?? Promise.resolve()
  const sending = outbox
  flushing = api<{ prefs: Record<string, string> }>('/api/prefs', { method: 'POST', json: sending })
    .then(() => {
      // Only what was sent leaves the outbox: newer values of the same keys stay for the next round.
      for (const [k, v] of Object.entries(sending)) if (outbox[k] === v) delete outbox[k]
      write(outboxKey(user), JSON.stringify(outbox))
    })
    .catch(() => { /* offline: retried at the next refresh */ })
    .finally(() => { flushing = null })
  return flushing
}

/** Writes prefs on the device at once and sends them to the server. */
export function setPrefs(changes: Record<string, string | null>, send = true) {
  const prefs = { ...store.prefs }
  for (const [k, v] of Object.entries(changes)) {
    if (v == null) delete prefs[k]
    else prefs[k] = v
  }
  outbox = { ...outbox, ...changes }
  write(outboxKey(user), JSON.stringify(outbox))
  if ('asBook' in changes || 'asMusic' in changes || 'playlists' in changes) rebuild(store.tracks, prefs)
  else set({ prefs })
  saveCache()
  if (send) void flushPrefs()
}

export type Spot = { chapter: number; positionMs: number }

export function spot(bookKey: string): Spot | null {
  const raw = store.prefs[`spot_${bookKey}`]
  if (!raw) return null
  const [c, p] = raw.split(':').map(Number)
  return { chapter: c || 0, positionMs: p || 0 }
}

export const lastBook = () => store.prefs.lastBook ?? null
export const bookSpeed = () => Number(store.prefs.bookSpeed ?? '1') || 1

// --- account -----------------------------------------------------------------------------------

/** Switches to the cache of [username], after logging in or when the app opens. */
export function setUser(username: string, version: string) {
  if (username.toLowerCase() !== user.toLowerCase() || store.tracks == null) {
    const cached = parse<{ tracks: Track[] | null; revision: number; prefs: Record<string, string>; folder: string } | null>(read(cacheKey(username)), null)
    outbox = parse(read(outboxKey(username)), {})
    user = username
    store = { ...store, revision: cached?.revision ?? -1, folder: cached?.folder ?? '', loaded: cached?.tracks != null }
    rebuild(cached?.tracks ?? null, { ...(cached?.prefs ?? {}), ...Object.fromEntries(Object.entries(outbox).filter(([, v]) => v != null)) as Record<string, string> })
  }
  user = username
  write(LAST_USER, username)
  set({ session: { username, version }, version })
}

/** Forgets the data of the account that just left this device. */
export function forgetUser(username: string) {
  write(cacheKey(username), null)
  write(outboxKey(username), null)
  write(`dmusic.queue.${username.toLowerCase()}`, null)
}

// --- data --------------------------------------------------------------------------------------

type StateResponse = { revision: number; scanning: boolean; folder: string; prefs: Record<string, string>; unchanged?: true; tracks?: Track[] }

let loading: Promise<void> | null = null

/** Sends pending prefs, then reloads what changed on the server (another phone, files added to the folder...). */
export function refresh(): Promise<void> {
  if (loading) return loading
  loading = (async () => {
    try {
      await flushPrefs()
      const since = store.tracks ? `?since=${store.revision}` : ''
      const result = await api<StateResponse>(`/api/state${since}`)
      // Prefs still in the outbox are newer than the server's copy.
      const prefs = { ...result.prefs }
      for (const [k, v] of Object.entries(outbox)) {
        if (v == null) delete prefs[k]
        else prefs[k] = v
      }
      store = { ...store, revision: result.revision, scanning: result.scanning, folder: result.folder, loaded: true }
      rebuild(result.tracks ?? store.tracks, prefs)
      saveCache()
    } catch {
      set({ loaded: true })
    } finally {
      loading = null
    }
  })()
  return loading
}

let lastRefresh = 0

/** Every 30 seconds while visible, every 2 while the server scans a big folder (the library fills in a bit at a time). */
setInterval(() => {
  if (document.visibilityState !== 'visible' || !store.session) return
  if (store.scanning || Date.now() - lastRefresh > 30_000) {
    lastRefresh = Date.now()
    void refresh()
  }
}, 2000)
document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'visible' && store.session) void refresh() })

// --- what is open (Hub fields), with the back gesture -------------------------------------------

function groupIn(library: Library, prefs: Record<string, string>, key: string): Album | null {
  const list = key.startsWith('artist:') ? library.artists
    : key.startsWith('folder:') ? library.folders.flatMap(withSubfolders)
    : key.startsWith('pl:') ? playlistsOf(prefs.playlists, library.byId)
    : library.albums
  return list.find((a) => a.key === key) ?? null
}

/** Album, artist, folder or playlist with this key (Hub.group). */
export const albumByKey = (key: string | null): Album | null => (key ? groupIn(store.library, store.prefs, key) : null)
export const bookByKey = (key: string | null): Album | null => (key ? store.library.books.find((a) => a.key === key) ?? null : null)

/** Opens something that the back gesture closes: one browser history entry each. */
export function open(patch: Partial<Pick<Store, 'openAlbum' | 'openBook' | 'playerOpen' | 'infoOpen' | 'trackMenu' | 'queueOpen'>>) {
  history.pushState({ dmusic: true }, '')
  set(patch.openAlbum ? { ...patch, ...above(patch.openAlbum) } : patch)
}

/** [key] opened above what is already open in the music, which the back gesture finds again. */
export const above = (key: string) => ({ openAlbum: key, below: store.openAlbum && store.openAlbum !== key ? [...store.below, store.openAlbum] : store.below })

/** Closes from a button: goes back in the history, and the back handler below does the closing. */
export function back() {
  history.back()
}

/** Something already closed by itself (an album moved away): only its history entry goes. */
let dropNextPop = false

function dropEntry(count = 1) {
  dropNextPop = true
  history.go(-count)
}

/** The tabs of the bar. Tapping the one already open goes back to its first page. */
export function goTo(section: Section) {
  const s = store
  if (s.infoOpen) {
    dropEntry()
    set({ infoOpen: false, section })
  } else if (s.section === section && section === 'music' && s.openAlbum != null) {
    dropEntry(s.below.length + 1)
    set({ openAlbum: null, below: [] })
  } else if (s.section === section && section === 'books' && s.openBook != null) back()
  else set({ section })
}

/** BackHandler of MainActivity: player, then info, then the open album or book of the current section. */
window.addEventListener('popstate', () => {
  if (dropNextPop) {
    dropNextPop = false
    return
  }
  const s = store
  if (s.trackMenu) set({ trackMenu: null })
  else if (s.queueOpen) set({ queueOpen: false })
  else if (s.playerOpen) set({ playerOpen: false })
  else if (s.infoOpen) set({ infoOpen: false })
  else if (s.section === 'music' && s.openAlbum != null) set({ openAlbum: s.below.at(-1) ?? null, below: s.below.slice(0, -1) })
  else if (s.section === 'books' && s.openBook != null) set({ openBook: null })
  else if (s.openAlbum != null || s.openBook != null) set({ openAlbum: null, below: [], openBook: null })
})

export function toast(text: string) {
  set({ toast: text })
}

// --- Hub.moveToBooks / moveToMusic ---------------------------------------------------------------

export function moveToBooks(album: Album) {
  const prefs = store.prefs
  const wasOpen = store.openAlbum === album.key
  setPrefs({
    asBook: JSON.stringify([...new Set([...list(prefs.asBook), album.key])]),
    asMusic: JSON.stringify(list(prefs.asMusic).filter((k) => k !== album.key)),
  })
  if (wasOpen) dropEntry()
  toast(`«${album.title}» è tra gli audiolibri`)
}

export function moveToMusic(book: Album) {
  const prefs = store.prefs
  const wasOpen = store.openBook === book.key
  setPrefs({
    asMusic: JSON.stringify([...new Set([...list(prefs.asMusic), book.key])]),
    asBook: JSON.stringify(list(prefs.asBook).filter((k) => k !== book.key)),
  })
  if (wasOpen) dropEntry()
  toast(`«${book.title}» è tornato nella musica`)
}

// --- playlists (Hub.addToPlaylist / removeFromPlaylist / deletePlaylist) --------------------------

function editPlaylists(change: (list: { name: string; ids: number[] }[]) => void) {
  const list = parsePlaylists(store.prefs.playlists)
  change(list)
  setPrefs({ playlists: JSON.stringify(list) })
}

/** Creates the playlist if missing and adds the song. False when the name is empty. */
export function addToPlaylist(name: string, track: Track | null): boolean {
  const n = name.trim()
  if (!n) return false
  editPlaylists((list) => {
    const p = list.find((x) => x.name.toLowerCase() === n.toLowerCase())
    if (!p) list.push({ name: n, ids: track ? [track.id] : [] })
    else if (track) p.ids.push(track.id)
  })
  toast(track ? `«${track.title}» è in «${n}»` : `Playlist «${n}» creata`)
  return true
}

export function removeFromPlaylist(key: string, track: Track) {
  editPlaylists((list) => {
    const p = list.find((x) => `pl:${x.name}` === key)
    // The same song can be there twice: only one goes.
    const i = p ? p.ids.indexOf(track.id) : -1
    if (p && i >= 0) p.ids.splice(i, 1)
  })
}

export function deletePlaylist(playlist: Album) {
  const wasOpen = store.openAlbum === playlist.key
  editPlaylists((list) => list.splice(0, list.length, ...list.filter((x) => `pl:${x.name}` !== playlist.key)))
  if (wasOpen) dropEntry()
  toast(`Playlist «${playlist.title}» eliminata`)
}
