import { createHash } from 'node:crypto'
import { existsSync, readdirSync, readFileSync, statSync, writeFileSync } from 'node:fs'
import { readdir, stat } from 'node:fs/promises'
import { basename, dirname, extname, join, sep } from 'node:path'
import { parseFile } from 'music-metadata'
import * as data from './db.ts'
import { isAutoBook } from '../../shared/library.ts'

// What LibraryLoader did with MediaStore, done on the account folder: find the audio files, read their
// tags once (then only when a file changes), keep the result in the account database.

export const audioTypes: Record<string, string> = {
  '.mp3': 'audio/mpeg', '.m4a': 'audio/mp4', '.m4b': 'audio/mp4', '.mp4': 'audio/mp4', '.aac': 'audio/aac',
  '.flac': 'audio/flac', '.ogg': 'audio/ogg', '.oga': 'audio/ogg', '.opus': 'audio/ogg', '.wav': 'audio/wav',
}

/** A stable 52 bit number (safe in JavaScript and a Long on Android) for a path or an album. */
export function hash52(text: string): number {
  return parseInt(createHash('sha1').update(text).digest('hex').slice(0, 13), 16)
}

/** "Disco 1", "CD2", "Disc 03" folders belong to the album folder above them. */
const discFolder = /^(cd|dis[ck]o?)\s*\d+$/i

function albumFolder(rel: string): string {
  const dir = dirname(rel)
  return discFolder.test(basename(dir)) ? dirname(dir) : dir
}

async function* walk(dir: string, rel = ''): AsyncGenerator<string> {
  let entries
  try {
    entries = await readdir(dir, { withFileTypes: true })
  } catch {
    return
  }
  for (const e of entries) {
    if (e.name.startsWith('.')) continue
    // shortcut: symbolic links are skipped (no loop checks needed); follow them if someone links folders in.
    if (e.isDirectory()) yield* walk(join(dir, e.name), `${rel}/${e.name}`)
    else if (e.isFile() && audioTypes[extname(e.name).toLowerCase()]) yield `${rel}/${e.name}`
  }
}

const clean = (s: string | undefined) => (s ?? '').trim()

async function readTrack(file: string, rel: string, size: number, mtime: number): Promise<data.TrackRow> {
  let tags: Awaited<ReturnType<typeof parseFile>> | null = null
  try {
    tags = await parseFile(file, { duration: true, skipCovers: true })
  } catch {
    // Unreadable tags: the file still plays, named after itself, like MediaStore does.
  }
  const c = tags?.common
  const folder = basename(dirname(rel))
  const unknown = (s: string) => !s || s === '<unknown>'
  const album = unknown(clean(c?.album)) ? folder || 'Sconosciuto' : clean(c?.album)
  return {
    id: hash52(rel),
    path: rel,
    size,
    mtime,
    title: clean(c?.title) || basename(rel, extname(rel)),
    artist: unknown(clean(c?.artist)) ? 'Artista sconosciuto' : clean(c?.artist),
    album,
    albumId: hash52(album.toLowerCase() + '|' + albumFolder(rel).toLowerCase()),
    durationMs: Math.round((tags?.format.duration ?? 0) * 1000),
    number: (c?.trackNumber ?? 0) % 1000,
    auto: isAutoBook(rel, (c?.genres ?? []).join(' ')),
  }
}

const running = new Map<number, Promise<void>>()
const again = new Set<number>()

/** Brings the library of the current account up to date with its folder; one scan per account at a time. */
export function scan(): Promise<void> {
  const id = data.currentUserId()
  const busy = running.get(id)
  if (busy) {
    again.add(id)
    return busy
  }
  const work = (async () => {
    try {
      do {
        again.delete(id)
        await scanOnce()
      } while (again.has(id))
    } finally {
      running.delete(id)
    }
  })()
  running.set(id, work)
  return work
}

export const scanning = () => running.has(data.currentUserId())

async function scanOnce() {
  const root = data.root()
  const known = data.trackRows()
  const seen = new Set<string>()
  let changed = 0
  for await (const rel of walk(root)) {
    seen.add(rel)
    let st
    try {
      st = await stat(join(root, rel))
    } catch {
      continue
    }
    const old = known.get(rel)
    const mtime = Math.floor(st.mtimeMs)
    if (old && old.size === st.size && old.mtime === mtime) continue
    data.saveTrack(await readTrack(join(root, rel), rel, st.size, mtime))
    // A big first scan shows up a bit at a time.
    if (++changed % 300 === 0) data.bumpLibrary()
  }
  for (const rel of known.keys()) {
    if (!seen.has(rel)) {
      data.deleteTrack(rel)
      changed++
    }
  }
  if (changed > 0) data.bumpLibrary()
  data.setMeta('lastScan', String(Date.now()))
}

/** Rescans when the last scan is older than [maxAgeMs]; doesn't wait, except for the very first one. */
export async function freshen(maxAgeMs: number) {
  const last = Number(data.getMeta('lastScan') ?? '0')
  if (Date.now() - last < maxAgeMs) return
  const work = scan()
  if (last === 0) await work
}

/** Absolute path of a track of the current account, never outside its folder. */
export function trackFile(id: number): { file: string; size: number } | null {
  const row = data.trackPath(id)
  if (!row) return null
  const root = data.root()
  const file = join(root, row.path)
  if (!file.startsWith(root + sep) && !file.startsWith(root + '/')) return null
  return existsSync(file) ? { file, size: statSync(file).size } : null
}

const sniff = (b: Buffer) =>
  b[0] === 0xff && b[1] === 0xd8 ? 'image/jpeg' : b[0] === 0x89 && b[1] === 0x50 ? 'image/png' : b.length > 11 && b.toString('latin1', 8, 12) === 'WEBP' ? 'image/webp' : null

const folderImages = /^(cover|folder|front|album)\.(jpe?g|png|webp)$/i

/** The cover of a track: the picture inside the file, else cover.jpg/folder.jpg next to it. Cached on disk. */
export async function cover(id: number): Promise<{ bytes: Buffer; type: string } | null> {
  const found = trackFile(id)
  if (!found) return null
  const cached = join(data.coversDir(), `${id}_${found.size}`)
  if (existsSync(cached)) {
    const bytes = readFileSync(cached)
    const type = sniff(bytes)
    return type ? { bytes, type } : null
  }
  let bytes: Buffer | null = null
  try {
    const tags = await parseFile(found.file, { duration: false })
    const pic = tags.common.picture?.[0]
    if (pic) bytes = Buffer.from(pic.data)
  } catch { /* no tags */ }
  if (!bytes || !sniff(bytes)) {
    const dir = dirname(found.file)
    const image = readdirSync(dir).find((n) => folderImages.test(n))
    bytes = image ? readFileSync(join(dir, image)) : null
  }
  const type = bytes ? sniff(bytes) : null
  // An empty file remembers "no cover", so the file is not read again.
  writeFileSync(cached, type && bytes ? bytes : Buffer.alloc(0))
  return type && bytes ? { bytes, type } : null
}
