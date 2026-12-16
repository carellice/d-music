// Library rules of the Android app (Library.kt), shared by the server and the web app.

/** One audio file of the account, as the server scanned it. */
export type Track = {
  id: number
  title: string
  artist: string
  album: string
  albumId: number
  durationMs: number
  number: number
  /** Path inside the account folder, starting with "/": used for sorting and the folder rules. */
  path: string
  /** Audiobook by its own nature (folder name, .m4b, genre), before the user's overrides. */
  auto: boolean
}

/** A music album or an audiobook: the tracks are the chapters, in order. */
export type Album = { key: string; title: string; artist: string; tracks: Track[]; durationMs: number }

export type Library = { songs: Track[]; albums: Album[]; books: Album[]; byId: Map<number, Track> }

export const emptyLibrary: Library = { songs: [], albums: [], books: [], byId: new Map() }

export const bookPath = /audio ?books?|audiolibr|h[öo]rb[üu]ch|livres? audio/i
export const skipPath = /\/(whatsapp|telegram|recordings|call|voice ?recorder|registrazioni)\//i
export const minDurationMs = 20000

/** Same test as LibraryLoader: book folder, .m4b, or (instead of MediaStore's IS_AUDIOBOOK) the genre. */
export function isAutoBook(path: string, genre: string): boolean {
  return bookPath.test(path) || /\.m4b$/i.test(path) || bookPath.test(genre)
}

// Kotlin's String.compareTo: UTF-16 code units, not the locale.
const cmp = (a: string, b: string) => (a < b ? -1 : a > b ? 1 : 0)
/** naturalKey in Library.kt: "Part 2" before "Part 10", every number padded to 20 digits. */
export const naturalKey = (s: string) => s.toLowerCase().replace(/\d+/g, (d) => d.replace(/^0+/, '').padStart(20, '0'))
const byTitle = <T extends { title: string }>(list: T[]) => [...list].sort((a, b) => cmp(a.title.toLowerCase(), b.title.toLowerCase()))

function group(tracks: Track[]): Album[] {
  const byAlbum = new Map<number, Track[]>()
  for (const t of tracks) {
    const list = byAlbum.get(t.albumId)
    if (list) list.push(t)
    else byAlbum.set(t.albumId, [t])
  }
  return [...byAlbum].map(([id, list]) => {
    const sorted = [...list].sort((a, b) => a.number - b.number || cmp(naturalKey(a.path), naturalKey(b.path)))
    const counts = new Map<string, number>()
    for (const t of sorted) counts.set(t.artist, (counts.get(t.artist) ?? 0) + 1)
    let artist = sorted[0].artist
    let best = 0
    for (const [name, n] of counts) if (n > best) { best = n; artist = name }
    return { key: String(id), title: sorted[0].album, artist, tracks: sorted, durationMs: sorted.reduce((s, t) => s + t.durationMs, 0) }
  })
}

/** LibraryLoader.load after the scan: music and books split with the user's overrides, grouped and sorted. */
export function buildLibrary(tracks: Track[], asBook: string[], asMusic: string[]): Library {
  const book = new Set(asBook)
  const music = new Set(asMusic)
  const songs: Track[] = []
  const books: Track[] = []
  for (const t of tracks) {
    if (skipPath.test(t.path) || t.durationMs < minDurationMs) continue
    const key = String(t.albumId)
    if (!music.has(key) && (t.auto || book.has(key))) books.push(t)
    else songs.push(t)
  }
  return {
    songs: byTitle(songs),
    albums: byTitle(group(songs)),
    books: byTitle(group(books)),
    byId: new Map([...songs, ...books].map((t) => [t.id, t])),
  }
}
