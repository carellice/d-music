# D Music · port to PWA

Checklist of the conversion from the Android app (Kotlin + Jetpack Compose). Every row: native source →
web file → status (`todo`, `done`, `verified` = compared with the native app).

Native sources: `app/src/main/java/app/dmusic/` — `MainActivity.kt` (root, intro, welcome, app shell),
`Screens.kt` (every screen), `Ui.kt` (palette, type, shared drawing), `Hub.kt` (state and player),
`Library.kt` (scan, grouping, prefs, formatting), `PlaybackService.kt`, `Update.kt`.

## Where the files come from (the big difference)

| Native | PWA |
|---|---|
| MediaStore of the phone (`LibraryLoader.load`) | Server scans `MEDIA_DIR/<username>/` (one folder per account, created on register; on CasaOS `/DATA/Media/DMusic/<username>`) |
| Files copied to the phone | Files copied in the account folder (CasaOS Files / SMB) **or** uploaded from the PWA (Info → Carica): music → `Musica/`, audiobook → `Audiolibri/<titolo>/` |
| `MediaStore.Audio.Media` columns | tags read by `music-metadata` (title, artist, album, track no., duration, genre, embedded cover); cached per file (path, size, mtime) in the account DB |
| `IS_AUDIOBOOK` | `.m4b`, genre matching the book regex |
| `ALBUM_ID` | 52-bit hash of `lowercase(album) + parent folder` (disc folders `CD1`, `Disc 2` folded) |
| `_ID` | 52-bit hash of the relative path |
| `content://` uri | `GET /api/stream/<id>` with HTTP Range |
| `loadThumbnail` | `GET /api/cover/<id>`: embedded picture, else `cover/folder/front.jpg|png` next to the file |

## Screens and routes

| Screen | Reached from | Native file | Web file | Status |
|---|---|---|---|---|
| Intro (D draws itself, 1.5 s, fade out + scale 1.15) | app start | MainActivity.kt `Intro` | `screens/Intro.tsx` | done |
| Welcome → **Login / registrazione** (same aurora amber/magenta, logo, gradient button) | not logged in | MainActivity.kt `Welcome` | `screens/Login.tsx` | done |
| Header + update banner + section switch | always | Screens.kt `Header`, `UpdateBanner`, `SectionSwitch` | `screens/Chrome.tsx` | done |
| Music home (hero, count, search, tabs Brani/Artisti/Album/Cartelle/Playlist, Casuale chip) | section Music | Screens.kt `MusicHome` | `screens/Music.tsx` | done |
| Album detail (pop cover, play/shuffle, track list, move chip) | album tap | Screens.kt `AlbumDetail` | `screens/AlbumDetail.tsx` | done |
| Swipe right «Riproduci dopo», long-press track menu (queue, playlists) | song row | Screens.kt `SwipeToPlayNext`, `TrackMenu` | `screens/Queue.tsx` | done |
| Queue sheet (reorder, remove, clear) | player queue button | Screens.kt `QueueSheet` | `screens/Queue.tsx` | done |
| Books home (hero, Continue card, 2-col grid with spine + progress) | section Books | Screens.kt `BooksHome`, `ContinueCard` | `screens/Books.tsx` | done |
| Book detail (same as album, `book = true`) | book tap | Screens.kt `AlbumDetail` | `screens/AlbumDetail.tsx` | done |
| Loading (logo pulsing 1400 ms reverse) / Empty states (floating icon 2200 ms) | no data | Screens.kt `Loading`, `EmptyState` | `components/ui.tsx` | done |
| Mini player (70 dp, drag up opens, 2 dp progress) | something loaded | Screens.kt `MiniPlayer` | `screens/MiniPlayer.tsx` | done |
| Full player (vinyl / book, wave seek, controls, speed and sleep chips, drag down closes > 260 px) | mini player | Screens.kt `FullPlayer` | `screens/FullPlayer.tsx` | done |
| Info sheet (logo, version, update button, GitHub link) + **account** (user, password, logout, delete) + **upload** | Tune icon | Screens.kt `InfoSheet` | `screens/InfoSheet.tsx` | done |
| Toast (top, 2200 ms) | messages | Screens.kt `Toast` | `components/ui.tsx` | done |

Back behavior (`BackHandler` in MainActivity `App`): info → player → open album/book of the current
section → both. Web: every open pushes a history entry; `popstate` runs the same `when` (`lib/hub.ts`).

## Navigation chrome and transitions

| Element | Spec | Native file | Web file | Status |
|---|---|---|---|---|
| Section content | in: slide x ±1/2 spring(0.85, Low 200) + fade tween 350; out: slide ∓1/3 tween 300 + fade 200 | MainActivity.kt | `App.tsx` | done |
| Section pill | offset spring(0.72, 380); tint animateColor default spring | Screens.kt `SectionSwitch` | `Chrome.tsx` | done |
| Music: album open/close | in slide x +1/3 + fade; out scale 0.94 + fade (defaults: spring 1/1500-ish for slide, fade tween? Compose `fadeIn()` = spring(stiffness 1500)) | Screens.kt `MusicScreen` | `Music.tsx` | done |
| Books: book open/close | in slide y +1/4 + fade; out scale 0.94 + fade | Screens.kt `BooksScreen` | `Books.tsx` | done |
| Mini player | in slide y spring(0.7, Low) + fade; out slide y + fade | MainActivity.kt | `App.tsx` | done |
| Full player | in slide y spring(0.82, Low) + fade; out slide y tween 320 + fade 320 | MainActivity.kt | `App.tsx` | done |
| Info sheet | fade + slide y 1/3 | MainActivity.kt | `App.tsx` | done |
| Update banner | expandVertically + fade | Screens.kt | `Chrome.tsx` | done |

## Theme (dark only, like the native app)

| Token | Value | Native source | Status |
|---|---|---|---|
| ink | #0B0918 | Ui.kt `Palette` | done |
| panel | #17132B | | done |
| line | #FFFFFF @ 0x1F | | done |
| text | #F5F2FF | | done |
| muted | #9D97BA | | done |
| coral / magenta (Musica) | #FF5E7E / #C850FF | | done |
| amber / teal (Audiolibri) | #FFB347 / #3FD8C2 | | done |
| seedColors(seed) | hsv(h%360, .62, .95), hsv((h+40+(h/360)%80)%360, .72, .55), h = abs(String.hashCode) | Ui.kt | `lib/colors.ts` | done |

## Typography (default font: Roboto, shipped as `@fontsource-variable/roboto`)

| Style | Size / weight / spacing | CSS class | Status |
|---|---|---|---|
| hero | 34 / 900 / -1 | `.t-hero` | done |
| title | 22 / 800 / -0.4 | `.t-title` | done |
| name | 16 / 600 | `.t-name` | done |
| body | 14 / 400 muted | `.t-body` | done |
| small | 12 / 500 / 0.3 muted | `.t-small` | done |
| label | 11 / 700 / 1.6 muted | `.t-label` | done |

## Components

| Component | Behavior | Native file | Web file | Status |
|---|---|---|---|---|
| `bouncy` | scale 0.94 pressed, spring(0.5, 1500); optional long press (~500 ms) | Ui.kt | `components/ui.tsx` `Bouncy` | done |
| IconBtn | circle, icon 56 % | Screens.kt | `ui.tsx` | done |
| Chip | bg line / color 22 %, animated | Ui.kt | `ui.tsx` | done |
| SearchField | 50 dp, radius 16, clear button scale+fade | Screens.kt | `ui.tsx` | done |
| ProgressLine | 4 dp gradient | Ui.kt | `ui.tsx` | done |
| PlayButton | gradient circle, breathing glow 0.35↔0.7 tween 1600, icon swap scale 0.4 spring(0.5) | Ui.kt | `ui.tsx` | done |
| EqBars | 3 bars 420/560/380 ms reverse FastOutSlowIn, calm tween 300 | Ui.kt | `ui.tsx` | done |
| Artwork / GeneratedArt | gradient + 5 rings + first letter (articles skipped); image fades in 400 | Ui.kt | `components/Artwork.tsx` | done |
| `appear(index)` | delay index·35 ms (first 14), spring(0.75, Low), alpha + translateY 60 px | Screens.kt | `ui.tsx` | done |
| basicMarquee | 1.2 s delay, 30 dp/s, 3 iterations | Screens.kt | `ui.tsx` `Marquee` | done |

## Custom drawing and randomness

| Drawing | Seed / RNG | Native file | Web file | Status |
|---|---|---|---|---|
| Aurora (3 radial blobs, 22 s linear phase, colors tween 900) | none | Ui.kt | `components/Aurora.tsx` (canvas) | done |
| Logo (stem + 3 half ellipses, progress) | none | Ui.kt | `components/Logo.tsx` (SVG) | done |
| Vinyl (27 grooves, highlights, label rotates 30°/s, scale 0.9↔1 spring(0.5, Low)) | none | Screens.kt | `screens/FullPlayer.tsx` | done |
| BookCover (breath 2600 reverse, rotationY -6°, scale) | none | Screens.kt | `FullPlayer.tsx` | done |
| WaveSeek (46 bars) | `Random(seed.hashCode())` → `KotlinRandom` | Screens.kt | `FullPlayer.tsx` | done |

## Data model

No Room: the native app keeps everything in SharedPreferences `dmusic`. The server keeps the same keys
per account (`prefs` table), the library cache in `tracks`.

| Table | Columns | Notes | Status |
|---|---|---|---|
| prefs | key, value, at | keys as native: `asBook`, `asMusic` (JSON arrays), `spot_<albumKey>` (`chapter:positionMs`), `lastBook`, `bookSpeed` | done |
| tracks | id, path, size, mtime, title, artist, album, albumId, durationMs, number, genre, auto | scan cache | done |
| meta | revision (prefs), libRevision, lastScan | | done |

## Business logic (shared/)

| Logic | Native file | shared/ file | Status |
|---|---|---|---|
| book detection regex, skip regex, duration ≥ 20 s | Library.kt | `shared/library.ts` | done |
| group into albums (number, then path; artist = most common) and sort | Library.kt | `shared/library.ts` | done |
| asBook / asMusic overrides | Library.kt | `shared/library.ts` | done |
| formatTime, formatLong | Library.kt | `shared/format.ts` | done |
| progress(book) | Hub.kt | `web/src/lib/player.ts` | done |
| speed steps 0.8…2, sleep steps 15/30/45/60 | Hub.kt | `player.ts` | done |

## Background work and notifications

| Job | Schedule | Server function | Status |
|---|---|---|---|
| Library rescan (was: MediaStore query on every `onStart`) | at start, hourly, after upload, on app open if > 2 min old | `scan.ts` `scanUser` | done |
| Media notification, lock screen, headset buttons | Media Session API in the browser | `player.ts` | done |

## Device features

| Feature | Web equivalent | Status |
|---|---|---|
| Background playback (`MediaSessionService`) | `<audio>` + Media Session (Android Chrome keeps playing with the notification) | done |
| Pause on headphones unplugged | browser does it on Android | done (browser) |
| READ_MEDIA_AUDIO permission | account login | done |
| In-app APK updater | server nightly update + service worker; banner when a new build is waiting | done |

## Settings

| Preference | Default | Scope | Status |
|---|---|---|---|
| asBook / asMusic, spots, lastBook, bookSpeed | empty / 1 | account (server) | done |
| current queue (to restore the mini player after reload) | — | device + account (localStorage) | done |

## Backup format

The native app has none (`allowBackup=false`, no export). Nothing to port.

## Android app: server mode (intake round 3)

| Piece | File | Status |
|---|---|---|
| Account, encrypted token, HTTP client (from the template) | `app/.../Server.kt` | verified (emulator) |
| Library from the server, cached JSON for offline | `Server.kt` `pull`, `Library.kt` `LibraryLoader.fromServer` | verified (emulator) |
| Prefs synced (outbox of keys, last write wins), both directions | `Library.kt` `Prefs`, `Hub.kt` `refresh` (every 30 s) | verified (emulator) |
| Streaming with the session cookie | `PlaybackService.kt` (`ResolvingDataSource`) | verified (emulator) |
| Covers over HTTP, downsampled to ~600 px | `Server.kt` `cover`, `Ui.kt` `ArtCache` | verified (emulator) |
| Save album / book offline, plays without the server | `Server.kt` `save`, `ServerScreen.kt` `OfflineChip` | verified (emulator) |
| Info → Server (connect / create account with invite / back to the phone) | `ServerScreen.kt` `ServerSection` | verified (emulator) |
| Welcome: "Oppure collegati al tuo server" (no file permission needed) | `MainActivity.kt` | verified (emulator) |

## Not portable

| Native feature | Why | Alternative |
|---|---|---|
| Reading the phone's own files | a browser cannot scan the phone | files live on the server (folder or upload) |
| Offline listening in the PWA | intake: only the Android app saves offline | Android app in server mode → "Salva offline" |
| APK install from GitHub | not an APK | nightly server update |
