import { useEffect, useRef, useState, type ReactNode } from 'react'
import { animate, motion, Reorder, useDragControls, useMotionValue, useMotionValueEvent } from 'framer-motion'
import { alpha, DF } from '../lib/colors.ts'
import { above, addToPlaylist, albumByKey, back, open, removeFromPlaylist, set, useStore } from '../lib/store.ts'
import { addToQueue, clearUpcoming, currentTrack, playAt, playNext, removeAt, setUpcoming, usePlayer } from '../lib/player.ts'
import { formatLong } from '../../../shared/format.ts'
import { playlistsOf, type Track } from '../../../shared/library.ts'
import { Artwork } from '../components/Artwork.tsx'
import { Bouncy, Chip, EqBars, Field, Gap, GoldButton, Icon, IconBtn, type IconName } from '../components/ui.tsx'
import { Damping, spring, Stiffness } from '../components/motion.ts'

/** Sheet from the bottom over a dark veil: tap outside to close. */
function Sheet({ children, tall }: { children: ReactNode; tall?: boolean }) {
  return (
    <div className="fill" style={{ background: 'rgba(0,0,0,0.6)' }} onClick={back}>
      <div
        className="column nav-pad"
        onClick={(e) => e.stopPropagation()}
        style={{ position: 'absolute', left: 0, right: 0, bottom: 0, maxHeight: '100%', height: tall ? '86%' : undefined, borderRadius: '28px 28px 0 0', background: 'var(--bg-elevated)', border: '1px solid var(--line)', borderBottom: 0, paddingTop: 12 }}
      >
        <div style={{ alignSelf: 'center', width: 40, height: 4, borderRadius: 2, background: 'var(--line-strong)', flexShrink: 0 }} />
        {children}
      </div>
    </div>
  )
}

function MenuLine({ icon, text, color = DF.text, onClick }: { icon: IconName; text: string; color?: string; onClick: () => void }) {
  return (
    <Bouncy press={0.97} onClick={onClick} className="row" style={{ padding: '13px 14px', borderRadius: 16 }}>
      <Icon name={icon} size={22} color={color} />
      <Gap w={16} />
      <div className="t-title-m" style={{ color }}>{text}</div>
    </Bouncy>
  )
}

/** Creates a playlist, with [track] already in it if there is one. */
export function NewPlaylistRow({ hint, track, onDone }: { hint: string; track: Track | null; onDone?: () => void }) {
  const [name, setName] = useState('')
  const create = () => {
    if (!addToPlaylist(name, track)) return
    setName('')
    onDone?.()
  }
  return (
    <div className="row" style={{ gap: 10 }}>
      <Field value={name} placeholder={hint} onChange={setName} onDone={create} />
      <GoldButton text="Crea" filled={name.trim() !== ''} onClick={create} />
    </div>
  )
}

/** Holding a song: queue, playlists, album and artist (Screens.kt TrackMenu). */
export function TrackMenu() {
  const menu = useStore((s) => s.trackMenu)
  const prefs = useStore((s) => s.prefs)
  const lib = useStore((s) => s.library)
  if (!menu) return null
  const t = menu.track
  const playlists = playlistsOf(prefs.playlists, lib.byId)
  const goTo = (key: string) => {
    // The menu's history entry becomes the one of the open album.
    set({ trackMenu: null, playerOpen: false, queueOpen: false, section: 'music', ...above(key) })
  }
  const done = () => back()
  const album = albumByKey(String(t.albumId))
  const artist = albumByKey(`artist:${t.artist}`)
  return (
    <Sheet>
      <div className="scroll" style={{ padding: '16px 14px' }}>
        <div className="row" style={{ padding: '0 6px' }}>
          <Artwork track={t} seed={t.album} radius={14} style={{ width: 54, height: 54, flexShrink: 0 }} />
          <Gap w={14} />
          <div className="grow">
            <div className="t-title-m ellipsis">{t.title}</div>
            <div className="t-body-m ellipsis">{t.artist}</div>
          </div>
        </div>
        <Gap h={10} />
        <MenuLine icon="queue_play_next" text="Riproduci dopo" color={DF.primary} onClick={() => { playNext(t); done() }} />
        <MenuLine icon="add_to_queue" text="Aggiungi in coda" onClick={() => { addToQueue(t); done() }} />
        {album && <MenuLine icon="album" text="Vai all'album" onClick={() => goTo(album.key)} />}
        {artist && <MenuLine icon="person" text="Vai all'artista" onClick={() => goTo(artist.key)} />}
        {menu.playlist && <MenuLine icon="remove_circle_outline" text="Togli dalla playlist" color={DF.error} onClick={() => { removeFromPlaylist(menu.playlist!, t); done() }} />}
        <div className="t-title-l" style={{ padding: '14px 14px 10px' }}>Aggiungi a una playlist</div>
        {playlists.length > 0 && (
          <div className="hscroll" style={{ display: 'flex', gap: 8, padding: '0 8px 10px' }}>
            {playlists.map((p) => <Chip key={p.key} text={p.title} icon="queue_music" active={false} onClick={() => { addToPlaylist(p.title, t); done() }} />)}
          </div>
        )}
        <div style={{ padding: '0 8px' }}><NewPlaylistRow hint="Nuova playlist" track={t} onDone={done} /></div>
      </div>
    </Sheet>
  )
}

/** The queue: current song and the ones after it, to tap, remove and drag into a new order. */
export function QueueSheet() {
  const p = usePlayer((s) => s)
  const now = currentTrack(p)
  const upcoming = p.order.slice(p.pos + 1)
  // While dragging the order lives here; it goes to the player when the finger lifts.
  const [list, setList] = useState(upcoming)
  const key = upcoming.join(',')
  useEffect(() => setList(key ? key.split(',').map(Number) : []), [key])
  const total = upcoming.reduce((s, i) => s + (p.items[i]?.durationMs ?? 0), 0)
  return (
    <Sheet tall>
      <div className="row" style={{ padding: '14px 16px 6px 24px', flexShrink: 0 }}>
        <div className="grow">
          <div className="t-headline-m">Coda</div>
          <div className="t-body-m">{upcoming.length} {upcoming.length === 1 ? 'brano' : 'brani'} a seguire · {formatLong(total)}</div>
        </div>
        {upcoming.length > 0 && <Chip text="Svuota" icon="clear_all" active={false} onClick={clearUpcoming} />}
      </div>
      <div className="scroll grow" style={{ padding: '0 10px 24px' }}>
        {now && (
          <>
            <div className="t-title-l" style={{ padding: '10px 14px 6px' }}>In riproduzione</div>
            <div className="row" style={{ borderRadius: 18, background: alpha(DF.primary, 0.14), padding: 10 }}>
              <Artwork track={now} seed={now.album} radius={14} style={{ width: 46, height: 46, flexShrink: 0 }} />
              <Gap w={14} />
              <div className="grow">
                <div className="t-title-m ellipsis" style={{ color: DF.primary }}>{now.title}</div>
                <div className="t-body-s ellipsis">{now.artist}</div>
              </div>
              <EqBars playing={p.isPlaying} color={DF.primary} />
            </div>
          </>
        )}
        <div className="t-title-l" style={{ padding: '18px 14px 6px' }}>A seguire</div>
        {upcoming.length === 0 && <div className="t-body-m" style={{ padding: '8px 14px' }}>Niente in coda. Scorri un brano a destra per farlo partire dopo questo.</div>}
        <Reorder.Group as="div" axis="y" values={list} onReorder={setList} style={{ position: 'relative' }}>
          {list.map((idx) => (
            <QueueRow key={idx} idx={idx} track={p.items[idx]} pos={p.pos + 1 + upcoming.indexOf(idx)} onDrop={() => setUpcoming(list)} />
          ))}
        </Reorder.Group>
      </div>
    </Sheet>
  )
}

function QueueRow({ idx, track: t, pos, onDrop }: { idx: number; track: Track | undefined; pos: number; onDrop: () => void }) {
  const controls = useDragControls()
  if (!t) return null
  return (
    <Reorder.Item as="div" value={idx} dragListener={false} dragControls={controls} onDragEnd={onDrop}
      style={{ position: 'relative', borderRadius: 18, background: '#0b0a08' }}
      whileDrag={{ scale: 1.03, backgroundColor: '#242016' }}>
      <div className="row" style={{ height: 66 }}>
        <Bouncy press={0.97} onClick={() => playAt(pos)} className="row grow" style={{ padding: '0 0 0 10px', height: '100%' }}>
          <Artwork track={t} seed={t.album} radius={14} style={{ width: 46, height: 46, flexShrink: 0 }} />
          <Gap w={14} />
          <div className="grow">
            <div className="t-title-m ellipsis">{t.title}</div>
            <div className="t-body-s ellipsis">{t.artist}</div>
          </div>
        </Bouncy>
        <IconBtn icon="close" label="Togli dalla coda" color={DF.muted} size={40} onClick={() => removeAt(pos)} />
        <div
          className="center"
          aria-label="Trascina per spostare"
          onPointerDown={(e) => { e.preventDefault(); controls.start(e) }}
          style={{ width: 44, height: 44, touchAction: 'none', cursor: 'grab' }}
        >
          <Icon name="drag_handle" color={DF.muted} />
        </div>
      </div>
    </Reorder.Item>
  )
}

/** For the long press of a song row. */
export const openTrackMenu = (track: Track, playlist: string | null = null) => open({ trackMenu: { track, playlist } })

/** Swipe to the right: «Riproduci dopo» shows under the row; past the threshold the song goes right after the current one. */
export function SwipeToPlayNext({ track, children }: { track: Track; children: ReactNode }) {
  const limit = 96
  const x = useMotionValue(0)
  const [p, setP] = useState(0)
  useMotionValueEvent(x, 'change', (v) => setP(Math.min(Math.max(v, 0) / limit, 1)))
  // Capture phase: the rows inside (Bouncy) stop the bubbling of pointerdown and pointerup.
  const g = useRef<{ x: number; y: number; on: boolean; dead: boolean } | null>(null)
  const end = () => {
    const was = g.current
    g.current = null
    if (!was?.on) return
    if (x.get() >= limit) playNext(track)
    animate(x, 0, spring(Damping.MediumBouncy, Stiffness.Medium))
  }
  return (
    <div
      style={{ position: 'relative', touchAction: 'pan-y' }}
      onPointerDownCapture={(e) => { g.current = { x: e.clientX, y: e.clientY, on: false, dead: false } }}
      onPointerMove={(e) => {
        const s = g.current
        if (!s || s.dead) return
        const dx = e.clientX - s.x
        const dy = e.clientY - s.y
        if (!s.on) {
          if (Math.abs(dy) > 10 && Math.abs(dy) > Math.abs(dx)) s.dead = true
          else if (dx > 10) {
            s.on = true
            e.currentTarget.setPointerCapture(e.pointerId)
          }
          if (!s.on) return
        }
        const before = x.get()
        // Past the threshold the row brakes, like a rubber band.
        const next = Math.max(dx <= limit ? dx : limit + (dx - limit) * 0.3, 0)
        if (before < limit && next >= limit) try { navigator.vibrate?.(15) } catch { /* not supported */ }
        x.set(next)
      }}
      onPointerUpCapture={end}
      onPointerCancel={end}
    >
      <div className="row" style={{ position: 'absolute', inset: '0 10px', borderRadius: 18, background: alpha(DF.primary, 0.22 * p), paddingLeft: 20, pointerEvents: 'none', opacity: p > 0 ? 1 : 0 }}>
        <div style={{ opacity: p, display: 'flex', transform: `scale(${p >= 1 ? 1.15 : 0.6 + 0.4 * p})`, transition: 'transform 150ms' }}>
          <Icon name="queue_play_next" color={DF.primary} />
        </div>
        <Gap w={10} />
        <div className="t-title-m" style={{ color: DF.primary, opacity: p }}>Riproduci dopo</div>
      </div>
      <motion.div style={{ x }}>{children}</motion.div>
    </div>
  )
}
