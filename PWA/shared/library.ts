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

/**
 * A music album or an audiobook: the tracks are the chapters, in order. A folder also has its subfolders:
 * their songs are in tracks too, after the ones right inside the folder (ownTracks).
 */
export type Album = { key: string; title: string; artist: string; tracks: Track[]; durationMs: number; folders?: Album[] }

export const ownTracks = (a: Album) => a.tracks.slice(0, a.tracks.length - (a.folders ?? []).reduce((n, f) => n + f.tracks.length, 0))

export type Library = { songs: Track[]; albums: Album[]; books: Album[]; artists: Album[]; folders: Album[]; byId: Map<number, Track> }

export const emptyLibrary: Library = { songs: [], albums: [], books: [], artists: [], folders: [], byId: new Map() }

/** A real album (key = album id): only these move between music and books. Artists, folders and playlists have a prefix. */
export const isAlbum = (a: Album) => /^\d+$/.test(a.key)

const count = (n: number) => `${n} ${n === 1 ? 'brano' : 'brani'}`
const toAlbum = (key: string, title: string, artist: string, tracks: Track[]): Album =>
  ({ key, title, artist, tracks, durationMs: tracks.reduce((s, t) => s + t.durationMs, 0) })

function bucket(tracks: Track[], keyOf: (t: Track) => string): Map<string, Track[]> {
  const m = new Map<string, Track[]>()
  for (const t of tracks) {
    const k = keyOf(t)
    const list = m.get(k)
    if (list) list.push(t)
    else m.set(k, [t])
  }
  return m
}

/** Library.artists: the songs of every artist, album by album. Subtitle: how many songs. */
function artistsOf(songs: Track[]): Album[] {
  return byTitle([...bucket(songs, (t) => t.artist)].map(([name, list]) => toAlbum(
    `artist:${name}`, name, count(list.length),
    [...list].sort((a, b) => cmp(a.album.toLowerCase(), b.album.toLowerCase()) || a.number - b.number || cmp(naturalKey(a.path), naturalKey(b.path))),
  )))
}

/** Library.folders: the main folders of the account, with their subfolders inside. */
function foldersOf(songs: Track[]): Album[] {
  const root = folderOf('', songs)
  const loose = ownTracks(root)
  let top = root.folders!
  if (loose.length) top.push(toAlbum(root.key, 'Senza cartella', '/', loose))
  // When everything is inside «Musica», the main folders are the ones in there.
  while (top.length === 1 && top[0].folders && ownTracks(top[0]).length === 0) top = top[0].folders
  return byName(top)
}

/** The folder [dir], where [list] are all the songs in it at any level. Subtitle: the folder above. */
function folderOf(dir: string, list: Track[]): Album {
  const own = list.filter((t) => t.path.lastIndexOf('/') <= dir.length)
  const deeper = list.filter((t) => t.path.lastIndexOf('/') > dir.length)
  const folders = byName([...bucket(deeper, (t) => t.path.slice(0, t.path.indexOf('/', dir.length + 1)))].map(([d, l]) => folderOf(d, l)))
  const cut = dir.lastIndexOf('/')
  return {
    ...toAlbum(`folder:${dir}`, dir.slice(cut + 1), dir.slice(0, Math.max(cut, 0)) || '/',
      [...own.sort((a, b) => cmp(naturalKey(a.path), naturalKey(b.path))), ...folders.flatMap((f) => f.tracks)]),
    folders,
  }
}

export const withSubfolders = (f: Album): Album[] => [f, ...(f.folders ?? []).flatMap(withSubfolders)]

/** What a folder holds: «3 cartelle · 40 brani». */
export function folderContents(f: Album): string {
  const n = f.folders?.length ?? 0
  return (n ? `${n} ${n === 1 ? 'cartella' : 'cartelle'} · ` : '') + count(f.tracks.length)
}

/** Prefs "playlists" (same JSON as the Android app): [{"name": …, "ids": […]}]. */
export type PlaylistPref = { name: string; ids: number[] }

export function parsePlaylists(raw: string | undefined): PlaylistPref[] {
  try {
    const v = JSON.parse(raw ?? '[]')
    return Array.isArray(v) ? v.filter((p) => typeof p?.name === 'string' && Array.isArray(p.ids)) : []
  } catch { return [] }
}

/** Playlists as albums ("pl:" + name), with the songs still in the library. */
export function playlistsOf(raw: string | undefined, byId: Map<number, Track>): Album[] {
  return parsePlaylists(raw).map((p) => {
    const tracks = p.ids.map((id) => byId.get(id)).filter((t): t is Track => t != null)
    return toAlbum(`pl:${p.name}`, p.name, count(tracks.length), tracks)
  })
}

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

/** Folders: "Disco 2" before "Disco 10". */
const byName = (list: Album[]) => [...list].sort((a, b) => cmp(naturalKey(a.title), naturalKey(b.title)))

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
    artists: artistsOf(songs),
    folders: foldersOf(songs),
    byId: new Map([...songs, ...books].map((t) => [t.id, t])),
  }
}
