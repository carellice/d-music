import { AsyncLocalStorage } from 'node:async_hooks'
import { DatabaseSync } from 'node:sqlite'
import { mkdirSync } from 'node:fs'
import { join } from 'node:path'
import type { Track } from '../../shared/library.ts'

// Data of one account. Every account has its own SQLite file under data/users/<id>/ and its own
// music folder under MEDIA_DIR/<username>/, picked per request with withUser(): the functions below
// never take a user id, they just read and write "the current account".

export const dataDir = process.env.DATA_DIR ?? join(process.cwd(), 'data')
mkdirSync(dataDir, { recursive: true })
/** One folder per account inside it, like the phone's own storage was for the Android app. */
export const mediaDir = process.env.MEDIA_DIR ?? join(dataDir, 'media')
mkdirSync(mediaDir, { recursive: true })

// prefs: the keys of the Android app's SharedPreferences "dmusic" (Library.kt, Prefs).
// tracks: what the last scan found in the account folder, so unchanged files are not read again.
const schema = `
CREATE TABLE IF NOT EXISTS prefs (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS tracks (
  id INTEGER PRIMARY KEY NOT NULL, path TEXT NOT NULL UNIQUE, size INTEGER NOT NULL, mtime INTEGER NOT NULL,
  title TEXT NOT NULL, artist TEXT NOT NULL, album TEXT NOT NULL, albumId INTEGER NOT NULL,
  durationMs INTEGER NOT NULL, number INTEGER NOT NULL, auto INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS meta (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL);
`

// --- accounts: every account has its own database, picked per request -------------------------

export type Owner = { id: number; username: string }
type UserData = { id: number; db: DatabaseSync; root: string; coversDir: string }

const opened = new Map<number, UserData>()
const current = new AsyncLocalStorage<UserData>()

export const userDir = (userId: number) => join(dataDir, 'users', String(userId))

function open(owner: Owner): UserData {
  const known = opened.get(owner.id)
  if (known) return known
  const dir = userDir(owner.id)
  const coversDir = join(dir, 'covers')
  mkdirSync(coversDir, { recursive: true })
  const root = join(mediaDir, owner.username)
  mkdirSync(root, { recursive: true })
  const db = new DatabaseSync(join(dir, 'dmusic.db'))
  db.exec('PRAGMA journal_mode = WAL;')
  db.exec(schema)
  const data = { id: owner.id, db, root, coversDir }
  opened.set(owner.id, data)
  return data
}

/** Runs [work] on the data of [owner]: every function of this module then reads and writes there. */
export function withUser<T>(owner: Owner, work: () => T): T {
  return current.run(open(owner), work)
}

export function closeUser(userId: number) {
  opened.get(userId)?.db.close()
  opened.delete(userId)
}

function user(): UserData {
  const data = current.getStore()
  if (!data) throw new Error('Nessun account attivo')
  return data
}

export const db = {
  prepare: (sql: string) => user().db.prepare(sql),
  exec: (sql: string) => user().db.exec(sql),
}

/** The account's music folder. */
export const root = () => user().root
export const coversDir = () => user().coversDir
export const currentUserId = () => user().id

// --- meta ------------------------------------------------------------------------------------

export function getMeta(key: string): string | null {
  const row = db.prepare('SELECT value FROM meta WHERE key = ?').get(key) as { value: string } | undefined
  return row?.value ?? null
}

export function setMeta(key: string, value: string) {
  db.prepare('INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value').run(key, value)
}

/** Bumped when the library changes, so clients reload the tracks only then (GET /api/state?since=). */
export const libraryRevision = () => Number(getMeta('libRevision') ?? '0')
export const bumpLibrary = () => setMeta('libRevision', String(libraryRevision() + 1))

// --- prefs -----------------------------------------------------------------------------------

/** Keys the apps may write: the Android app's own SharedPreferences keys. */
export const prefKey = /^(asBook|asMusic|lastBook|bookSpeed|playlists|spot_\d{1,16})$/

export function prefs(): Record<string, string> {
  const rows = db.prepare('SELECT key, value FROM prefs').all() as { key: string; value: string }[]
  return Object.fromEntries(rows.map((r) => [r.key, r.value]))
}

/** Last write wins: phones and browsers send only the keys they changed. null removes the key. */
export function setPrefs(changes: Record<string, string | null>) {
  db.exec('BEGIN')
  try {
    for (const [key, value] of Object.entries(changes)) {
      if (value == null) db.prepare('DELETE FROM prefs WHERE key = ?').run(key)
      else db.prepare('INSERT INTO prefs (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value').run(key, value)
    }
    db.exec('COMMIT')
  } catch (e) {
    db.exec('ROLLBACK')
    throw e
  }
}

// --- tracks ----------------------------------------------------------------------------------

export type TrackRow = Track & { size: number; mtime: number }

export function tracks(): Track[] {
  const rows = db.prepare('SELECT id, title, artist, album, albumId, durationMs, number, path, auto FROM tracks').all() as
    (Omit<Track, 'auto'> & { auto: number })[]
  return rows.map((r) => ({ ...r, id: Number(r.id), albumId: Number(r.albumId), auto: r.auto === 1 }))
}

export function trackRows(): Map<string, TrackRow> {
  const rows = db.prepare('SELECT * FROM tracks').all() as (Omit<TrackRow, 'auto'> & { auto: number })[]
  return new Map(rows.map((r) => [r.path, { ...r, auto: Boolean(r.auto) }]))
}

export function trackPath(id: number): { path: string; size: number; mtime: number } | null {
  return (db.prepare('SELECT path, size, mtime FROM tracks WHERE id = ?').get(id) as { path: string; size: number; mtime: number } | undefined) ?? null
}

export function saveTrack(t: TrackRow) {
  db.prepare(`INSERT OR REPLACE INTO tracks (id, path, size, mtime, title, artist, album, albumId, durationMs, number, auto)
    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`)
    .run(t.id, t.path, t.size, t.mtime, t.title, t.artist, t.album, t.albumId, t.durationMs, t.number, t.auto ? 1 : 0)
}

export function deleteTrack(path: string) {
  db.prepare('DELETE FROM tracks WHERE path = ?').run(path)
}
