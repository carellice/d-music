import { useSyncExternalStore } from 'react'
import type { Album, Track } from '../../../shared/library.ts'
import { bookSpeed, currentUser, getStore, read, setPrefs, spot, toast, write } from './store.ts'

// The player half of Hub.kt: what ExoPlayer and the MediaController did, on one <audio> element,
// with the Media Session API for the notification, the lock screen and the headphone buttons.

export type Repeat = 'off' | 'all' | 'one'

type PlayerState = {
  items: Track[]
  /** Play order: indexes of [items]; shuffled when shuffle is on. */
  order: number[]
  /** Position in [order]. */
  pos: number
  isBook: boolean
  albumKey: string | null
  isPlaying: boolean
  position: number
  duration: number
  shuffle: boolean
  repeat: Repeat
  speed: number
  /** When the sleep timer stops the music (Date.now() time), null when off. */
  sleepAt: number | null
}

let state: PlayerState = {
  items: [], order: [], pos: 0, isBook: false, albumKey: null, isPlaying: false,
  position: 0, duration: 0, shuffle: false, repeat: 'off', speed: 1, sleepAt: null,
}
const listeners = new Set<() => void>()

function set(patch: Partial<PlayerState>) {
  state = { ...state, ...patch }
  listeners.forEach((l) => l())
}

export function usePlayer<T>(selector: (s: PlayerState) => T): T {
  return useSyncExternalStore(
    (l) => {
      listeners.add(l)
      return () => listeners.delete(l)
    },
    () => selector(state),
  )
}

export const getPlayer = () => state
export const currentTrack = (s: PlayerState = state): Track | null => (s.items.length ? s.items[s.order[s.pos]] ?? null : null)
/** currentMediaItemIndex: the index in the list, not in the shuffled order. */
export const currentIndex = (s: PlayerState = state) => s.order[s.pos] ?? 0

const audio = new Audio()
audio.preload = 'auto'

// AudioSession is optional. Do not treat focus/visibility changes as audio interruptions.
const session = (navigator as Navigator & { audioSession?: EventTarget & { state: string; type: string } }).audioSession
let interrupted: string | null = null

function pauseByChoice() {
  interrupted = null
  audio.pause()
}

if (session) {
  try { session.type = 'playback' } catch { /* browser manages its own audio policy */ }
  session.addEventListener('statechange', () => {
    if (session.state === 'interrupted') {
      if (state.isBook && !audio.ended && (!audio.paused || state.isPlaying)) {
        interrupted = audio.src
        saveSpot(true)
        saveQueue()
        // Some browsers already suspend the element and resume it themselves.
        if (!audio.paused) audio.pause()
      }
      return
    }
    const source = interrupted
    interrupted = null
    if (session.state !== 'active' || !source || source !== audio.src || !state.isBook || audio.ended) return
    if (audio.paused) void audio.play().catch(() => {
      if (audio.src === source && audio.paused) set({ isPlaying: false })
    })
  })
}

// --- spots of the books (Hub.saveSpot) ---------------------------------------------------------

let lastSave = 0
let lastSent = 0

function saveSpot(force: boolean) {
  if (!state.isBook || !state.albumKey || !state.items.length) return
  const now = Date.now()
  if (!force && now - lastSave < 4000) return
  lastSave = now
  // On the device every 4 seconds, like the phone; to the server every 15, and at once on pause or chapter change.
  const send = force || now - lastSent > 15000
  if (send) lastSent = now
  setPrefs({ [`spot_${state.albumKey}`]: `${currentIndex()}:${Math.round(audio.currentTime * 1000)}`, lastBook: state.albumKey }, send)
}

// --- queue kept on the device, so the mini player is still there after reopening the app ---------

const queueKey = () => `dmusic.queue.${currentUser().toLowerCase()}`

function saveQueue() {
  if (!state.items.length) return write(queueKey(), null)
  write(queueKey(), JSON.stringify({
    ids: state.items.map((t) => t.id), order: state.order, pos: state.pos, isBook: state.isBook, albumKey: state.albumKey,
    position: Math.round(audio.currentTime * 1000), shuffle: state.shuffle, repeat: state.repeat, speed: state.speed,
  }))
}

/** Puts back the last queue, paused, once the library is there. */
export function restoreQueue() {
  if (state.items.length) return
  try {
    const q = JSON.parse(read(queueKey()) ?? 'null')
    if (!q) return
    const byId = getStore().library.byId
    const items = (q.ids as number[]).map((id) => byId.get(id)).filter((t): t is Track => t != null)
    if (items.length !== q.ids.length || !items.length) return
    set({ items, order: q.order, pos: q.pos, isBook: q.isBook, albumKey: q.albumKey, shuffle: q.shuffle, repeat: q.repeat, speed: q.speed })
    load(q.position)
  } catch { /* old or broken queue */ }
}

// --- loading and playing -----------------------------------------------------------------------

function load(positionMs: number, play = false) {
  const t = currentTrack()
  if (!t) return
  interrupted = null
  audio.src = `/api/stream/${t.id}`
  audio.playbackRate = state.speed
  audio.defaultPlaybackRate = state.speed
  const start = () => {
    if (positionMs > 0) audio.currentTime = positionMs / 1000
    if (play) void audio.play().catch(() => set({ isPlaying: false }))
  }
  if (audio.readyState >= 1) start()
  else audio.addEventListener('loadedmetadata', start, { once: true })
  set({ position: positionMs, duration: t.durationMs })
  updateMetadata()
  saveQueue()
}

function setQueue(items: Track[], start: number, positionMs: number, patch: Partial<PlayerState>) {
  const index = Math.min(Math.max(start, 0), items.length - 1)
  const order = items.map((_, i) => i)
  if (patch.shuffle) {
    // The chosen track first, then the others in random order.
    order.splice(index, 1)
    for (let i = order.length - 1; i > 0; i--) {
      const j = Math.floor(Math.random() * (i + 1))
      ;[order[i], order[j]] = [order[j], order[i]]
    }
    order.unshift(index)
  }
  set({ items, order, pos: patch.shuffle ? 0 : index, ...patch })
  load(positionMs, true)
}

export function playSongs(tracks: Track[], start: number, shuffled = false) {
  saveSpot(true)
  setQueue(tracks, start, 0, { isBook: false, albumKey: null, shuffle: shuffled, speed: 1 })
}

export function playBook(book: Album, chapter?: number) {
  if (chapter == null && state.albumKey === book.key && state.isBook) {
    interrupted = null
    void audio.play().catch(() => set({ isPlaying: false }))
    return
  }
  saveSpot(true)
  const s = spot(book.key)
  const start = chapter ?? s?.chapter ?? 0
  const pos = chapter == null || chapter === s?.chapter ? s?.positionMs ?? 0 : 0
  setQueue(book.tracks, start, pos, { isBook: true, albumKey: book.key, shuffle: false, repeat: 'off', speed: bookSpeed() })
  setPrefs({ [`spot_${book.key}`]: `${Math.min(Math.max(start, 0), book.tracks.length - 1)}:${pos}`, lastBook: book.key })
}

/** Point and overall progress (0..1) of a book, also when it's not the one playing (Hub.progress). */
export function progress(book: Album): [number, number] {
  const s = spot(book.key)
  if (!s) return [0, 0]
  const live = state.isBook && state.albumKey === book.key
  const chapter = live ? currentIndex() : s.chapter
  const pos = live ? state.position : s.positionMs
  const done = book.tracks.slice(0, chapter).reduce((sum, t) => sum + t.durationMs, 0) + pos
  return [chapter, Math.min(1, Math.max(0, done / Math.max(book.durationMs, 1)))]
}

let ended = false

export function toggle() {
  if (!state.items.length) return
  interrupted = null
  if (!audio.paused) pauseByChoice()
  else {
    if (ended) {
      ended = false
      set({ pos: 0 })
      load(0, true)
      return
    }
    void audio.play().catch(() => {})
  }
}

/** Hub.stop: saves the book spot, stops and empties the queue, so the mini player and the media notification go away. */
export function stop() {
  if (!state.items.length) return
  saveSpot(true)
  if (sleepTimer) clearTimeout(sleepTimer)
  set({ items: [], order: [], pos: 0, isBook: false, albumKey: null, isPlaying: false, position: 0, duration: 0, sleepAt: null })
  pauseByChoice()
  audio.removeAttribute('src')
  audio.load()
  write(queueKey(), null)
  if ('mediaSession' in navigator) navigator.mediaSession.metadata = null
}

function go(pos: number) {
  saveSpot(true)
  ended = false
  set({ pos })
  load(0, true)
}

function nextPos(): number | null {
  if (state.pos + 1 < state.order.length) return state.pos + 1
  return state.repeat === 'all' ? 0 : null
}

export function next() {
  const p = nextPos()
  if (p != null) go(p)
}

export function previous() {
  if (audio.currentTime > 3) seekTo(0)
  else if (state.pos > 0) go(state.pos - 1)
  else if (state.repeat === 'all' && state.order.length > 1) go(state.order.length - 1)
  else seekTo(0)
}

// --- queue (Hub.playNext / addToQueue / the queue screen) ---------------------------------------
// [order] is the play order, also with shuffle: what is added or moved goes exactly where the user put it.

/** «Riproduci dopo»: right after the current song. With a book or nothing loaded, it starts at once. */
export function playNext(t: Track) { enqueue(t, true) }

export function addToQueue(t: Track) { enqueue(t, false) }

function enqueue(t: Track, next: boolean) {
  if (!state.items.length || state.isBook) {
    playSongs([t], 0)
    return
  }
  const items = [...state.items, t]
  const order = [...state.order]
  order.splice(next ? state.pos + 1 : order.length, 0, items.length - 1)
  set({ items, order })
  saveQueue()
  toast(next ? `«${t.title}» parte dopo` : `«${t.title}» è in coda`)
}

/** Plays the song at [pos] of the play order. */
export function playAt(pos: number) {
  if (pos >= 0 && pos < state.order.length) go(pos)
}

/** Takes the song at [pos] of the play order out of the queue (never the current one). */
export function removeAt(pos: number) {
  if (pos === state.pos || pos < 0 || pos >= state.order.length) return
  const idx = state.order[pos]
  const items = state.items.filter((_, i) => i !== idx)
  const order = state.order.filter((_, i) => i !== pos).map((i) => (i > idx ? i - 1 : i))
  set({ items, order, pos: pos < state.pos ? state.pos - 1 : state.pos })
  saveQueue()
}

/** The songs after the current one, in a new order (indexes of [items], as the queue screen drags them). */
export function setUpcoming(upcoming: number[]) {
  set({ order: [...state.order.slice(0, state.pos + 1), ...upcoming] })
  saveQueue()
}

/** Everything after the current song goes. */
export function clearUpcoming() {
  const keep = state.order.slice(0, state.pos + 1)
  const items = keep.map((i) => state.items[i])
  set({ items, order: items.map((_, i) => i), pos: state.pos })
  saveQueue()
}

export function seekTo(ms: number) {
  audio.currentTime = Math.max(0, ms / 1000)
  set({ position: ms })
}

export function skip(deltaMs: number) {
  const dur = state.duration
  seekTo(Math.min(Math.max(audio.currentTime * 1000 + deltaMs, 0), Math.max(dur, 0)))
}

export function toggleShuffle() {
  if (!state.items.length) return
  const current = currentIndex()
  if (state.shuffle) set({ shuffle: false, order: state.items.map((_, i) => i), pos: current })
  else {
    const rest = state.items.map((_, i) => i).filter((i) => i !== current)
    for (let i = rest.length - 1; i > 0; i--) {
      const j = Math.floor(Math.random() * (i + 1))
      ;[rest[i], rest[j]] = [rest[j], rest[i]]
    }
    set({ shuffle: true, order: [current, ...rest], pos: 0 })
  }
  saveQueue()
}

export function cycleRepeat() {
  set({ repeat: state.repeat === 'off' ? 'all' : state.repeat === 'all' ? 'one' : 'off' })
  saveQueue()
}

export function cycleSpeed() {
  const steps = [0.8, 1, 1.2, 1.5, 1.75, 2]
  const next = steps.find((s) => s > state.speed + 0.01) ?? steps[0]
  audio.playbackRate = next
  audio.defaultPlaybackRate = next
  set({ speed: next })
  if (state.isBook) setPrefs({ bookSpeed: String(next) })
  saveQueue()
}

// shortcut: the timer lives in the page; if the browser closes the PWA in the background the timer goes with it.
let sleepTimer: ReturnType<typeof setTimeout> | null = null

export function cycleSleep() {
  const steps = [15, 30, 45, 60]
  const left = state.sleepAt != null ? Math.floor((state.sleepAt - Date.now()) / 60000) + 1 : null
  const minutes = left == null ? steps[0] : steps.find((s) => s > left)
  if (sleepTimer) clearTimeout(sleepTimer)
  if (minutes == null) {
    set({ sleepAt: null })
    toast('Timer spento')
    return
  }
  set({ sleepAt: Date.now() + minutes * 60000 })
  toast(`Mi fermo tra ${minutes} minuti`)
  sleepTimer = setTimeout(() => {
    pauseByChoice()
    set({ sleepAt: null })
  }, minutes * 60000)
}

// --- events from the audio element -------------------------------------------------------------

audio.addEventListener('play', () => set({ isPlaying: true }))
audio.addEventListener('playing', () => set({ isPlaying: true }))
audio.addEventListener('pause', () => {
  set({ isPlaying: false, position: audio.currentTime * 1000 })
  saveSpot(true)
  saveQueue()
})
audio.addEventListener('loadedmetadata', () => {
  if (Number.isFinite(audio.duration) && audio.duration > 0) set({ duration: audio.duration * 1000 })
})
audio.addEventListener('ended', () => {
  interrupted = null
  if (state.repeat === 'one') {
    audio.currentTime = 0
    void audio.play()
    return
  }
  const p = nextPos()
  if (p != null) go(p)
  else {
    ended = true
    set({ isPlaying: false })
  }
})
audio.addEventListener('error', () => {
  interrupted = null
  if (state.items.length && audio.src) {
    set({ isPlaying: false })
    toast(navigator.onLine ? 'Non riesco a leggere questo brano' : 'Senza connessione: il brano arriva dal server')
  }
})

/** Hub.tick: called every 200 ms while the app is visible. */
export function tick() {
  if (!state.items.length) return
  const position = audio.currentTime * 1000
  if (Math.abs(position - state.position) > 1) set({ position })
  saveSpot(false)
  if ('mediaSession' in navigator && state.duration > 0 && !audio.paused) {
    try {
      navigator.mediaSession.setPositionState({ duration: state.duration / 1000, position: Math.min(audio.currentTime, state.duration / 1000), playbackRate: audio.playbackRate })
    } catch { /* not supported */ }
  }
}
setInterval(() => {
  // In the background only the book spot matters: the screen is not drawn.
  if (document.visibilityState === 'visible') tick()
  else saveSpot(false)
}, 200)
window.addEventListener('pagehide', () => {
  saveSpot(true)
  saveQueue()
})

// --- notification, lock screen, headphones -----------------------------------------------------

function updateMetadata() {
  const t = currentTrack()
  if (!t || !('mediaSession' in navigator)) return
  navigator.mediaSession.metadata = new MediaMetadata({
    title: t.title,
    artist: t.artist,
    album: t.album,
    artwork: [
      { src: `/api/cover/${t.id}`, sizes: '512x512' },
      { src: '/icon-512.png', sizes: '512x512', type: 'image/png' },
    ],
  })
}

if ('mediaSession' in navigator) {
  const ms = navigator.mediaSession
  const on = (action: MediaSessionAction, handler: MediaSessionActionHandler) => {
    try { ms.setActionHandler(action, handler) } catch { /* action not supported */ }
  }
  on('play', () => { if (audio.paused) toggle() })
  on('pause', pauseByChoice)
  on('previoustrack', () => previous())
  on('nexttrack', () => next())
  on('seekbackward', (d) => skip(-(d.seekOffset ?? (state.isBook ? 30 : 10)) * 1000))
  on('seekforward', (d) => skip((d.seekOffset ?? (state.isBook ? 30 : 10)) * 1000))
  on('seekto', (d) => { if (d.seekTime != null) seekTo(d.seekTime * 1000) })
}

/** After logout: nothing plays for the next account. */
export function stopAll() {
  if (sleepTimer) clearTimeout(sleepTimer)
  pauseByChoice()
  audio.removeAttribute('src')
  set({ items: [], order: [], pos: 0, isPlaying: false, albumKey: null, sleepAt: null })
}
