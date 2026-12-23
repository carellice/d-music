import { useEffect, useMemo, useRef, useState } from 'react'
import { animate, AnimatePresence, motion, useMotionValue, useTransform } from 'framer-motion'
import { DF } from '../lib/colors.ts'
import { back, open } from '../lib/store.ts'
import { currentIndex, currentTrack, cycleRepeat, cycleSleep, cycleSpeed, next, previous, seekTo, skip, stop, toggle, toggleShuffle, usePlayer } from '../lib/player.ts'
import { hashCode, KotlinRandom } from '../lib/kotlinRandom.ts'
import { formatTime } from '../../../shared/format.ts'
import type { Track } from '../../../shared/library.ts'
import { Artwork, HeroBackdrop, useAccent } from '../components/Artwork.tsx'
import { onFrame, still, useClock } from '../components/clock.ts'
import { Chip, Gap, IconBtn, Marquee, Pill, PlayButton } from '../components/ui.tsx'
import { Damping, ease, enterDefault, pingPong, PX, spring, Stiffness, tween } from '../components/motion.ts'

function useBox<T extends HTMLElement>(): [React.RefObject<T>, { w: number; h: number }] {
  const ref = useRef<T>(null)
  const [size, setSize] = useState({ w: 0, h: 0 })
  useEffect(() => {
    const el = ref.current!
    const ro = new ResizeObserver(() => setSize({ w: el.clientWidth, h: el.clientHeight }))
    ro.observe(el)
    return () => ro.disconnect()
  }, [])
  return [ref, size]
}

/** A value that follows [target] with a tween, like animateFloatAsState(target, tween(ms)). */
function useTweened(target: number, ms: number): number {
  const [v, setV] = useState(target)
  const current = useRef(target)
  useEffect(() => {
    const c = animate(current.current, target, { ...tween(ms), onUpdate: (x) => { current.current = x; setV(x) } })
    return () => c.stop()
  }, [target, ms])
  return v
}

const speedLabel = (s: number) => s.toFixed(2).replace('.', ',').replace(/0+$/, '').replace(/[,.]$/, '') + '×'

/** Full screen player: vinyl or book, wave seek bar, controls (Screens.kt FullPlayer). Drag down to close. */
export function FullPlayer() {
  const t = usePlayer((p) => currentTrack(p))
  const p = usePlayer((s) => s)
  const seed = t?.album ?? 'D Music'
  const accent = useAccent(t)
  const book = p.isBook
  const drag = useMotionValue(0)
  const fade = useTransform(drag, (d) => 1 - Math.min(Math.max(d / (2400 * PX), 0), 0.4))
  const startY = useRef<number | null>(null)
  const [coverRef, box] = useBox<HTMLDivElement>()
  const bookH = Math.min(box.h, box.w / 0.82, 400)
  return (
    <motion.div
      className="fill"
      style={{ y: drag, opacity: fade, background: DF.bg, touchAction: 'none' }}
      onPointerDown={(e) => {
        startY.current = e.clientY - drag.get()
        ;(e.currentTarget as HTMLElement).setPointerCapture?.(e.pointerId)
      }}
      onPointerMove={(e) => { if (startY.current != null) drag.set(Math.max(0, e.clientY - startY.current)) }}
      onPointerUp={() => {
        if (startY.current == null) return
        startY.current = null
        if (drag.get() > 260 * PX) back()
        animate(drag, 0, spring(1, Stiffness.MediumLow))
      }}
      onPointerCancel={() => {
        startY.current = null
        animate(drag, 0, spring(1, Stiffness.MediumLow))
      }}
    >
      <HeroBackdrop track={t} seed={seed} accent={accent} />
      <div className="fill column status-pad" style={{ padding: '0 20px', paddingTop: 'env(safe-area-inset-top)', paddingBottom: 'env(safe-area-inset-bottom)', alignItems: 'center' }}>
        <div className="row" style={{ width: '100%', paddingTop: 8 }}>
          <IconBtn icon="keyboard_arrow_down" label="Chiudi" size={48} onClick={back} />
          {/* As much room on the left as the buttons on the right: the title stays in the middle. */}
          {!book && <Gap w={44} />}
          <div className="grow column" style={{ alignItems: 'center' }}>
            <Pill text={book ? 'Audiolibro' : 'In riproduzione'} accent={accent} />
            <Gap h={4} />
            <div className="t-body-s ellipsis" style={{ color: DF.text, maxWidth: '100%' }}>{t?.album ?? ''}</div>
          </div>
          {!book && <IconBtn icon="queue_music" label="Coda" onClick={() => open({ queueOpen: true })} />}
          <IconBtn icon="stop" label={book ? "Ferma l'audiolibro" : 'Ferma la musica'} size={48} onClick={() => { back(); stop() }} />
        </div>
        {/* The cover takes the room left, so the controls always fit, also on short screens. */}
        <div ref={coverRef} className="center" style={{ flex: 1, width: '100%', minHeight: 0, margin: '18px 0' }}>
          {box.w > 0 && (book
            ? <BookCover track={t} seed={seed} playing={p.isPlaying} accent={accent} w={bookH * 0.82} h={bookH} />
            : <Vinyl track={t} seed={seed} playing={p.isPlaying} accent={accent} size={Math.min(box.w, box.h, 360)} />)}
        </div>
        <div style={{ position: 'relative', width: '100%', height: 58, overflow: 'hidden' }}>
          <AnimatePresence initial={false}>
            <motion.div
              key={t?.id ?? 0}
              className="fill"
              initial={{ x: '25%', opacity: 0 }}
              animate={{ x: 0, opacity: 1, transition: { x: tween(460, ease.reveal), opacity: enterDefault } }}
              exit={{ x: '-25%', opacity: 0, transition: enterDefault }}
            >
              <Marquee className="t-headline-m">{t?.title ?? ''}</Marquee>
              <div className="t-body-l ellipsis" style={{ marginTop: 2 }}>
                {book ? `${t?.artist} · capitolo ${currentIndex(p) + 1} di ${p.items.length}` : t?.artist ?? ''}
              </div>
            </motion.div>
          </AnimatePresence>
        </div>
        <Gap h={14} />
        <WaveSeek position={p.position} duration={p.duration} seed={t ? String(t.id) : seed} playing={p.isPlaying} accent={accent} onSeek={(f) => seekTo(f * p.duration)} />
        <div className="row" style={{ width: '100%' }}>
          <div className="t-body-s">{formatTime(p.position)}</div>
          <div className="grow" />
          <div className="t-body-s">-{formatTime(p.duration - p.position)}</div>
        </div>
        <Gap h={14} />
        <div className="row" style={{ width: '100%', justifyContent: 'space-between' }}>
          {book ? (
            <>
              <IconBtn icon="replay_30" label="Indietro 30 secondi" size={52} onClick={() => skip(-30000)} />
              <IconBtn icon="skip_previous" label="Capitolo precedente" size={52} onClick={previous} />
              <PlayButton playing={p.isPlaying} accent={accent} size={80} onClick={toggle} />
              <IconBtn icon="skip_next" label="Capitolo successivo" size={52} onClick={next} />
              <IconBtn icon="forward_30" label="Avanti 30 secondi" size={52} onClick={() => skip(30000)} />
            </>
          ) : (
            <>
              <IconBtn icon="shuffle" label="Casuale" color={p.shuffle ? accent : DF.muted} size={48} onClick={toggleShuffle} />
              <IconBtn icon="skip_previous" label="Precedente" size={58} onClick={previous} />
              <PlayButton playing={p.isPlaying} accent={accent} size={80} onClick={toggle} />
              <IconBtn icon="skip_next" label="Successivo" size={58} onClick={next} />
              <IconBtn icon={p.repeat === 'one' ? 'repeat_one' : 'repeat'} label="Ripeti" color={p.repeat !== 'off' ? accent : DF.muted} size={48} onClick={cycleRepeat} />
            </>
          )}
        </div>
        <Gap h={20} />
        <div className="row" style={{ gap: 8 }}>
          {(book || p.speed !== 1) && <Chip text={speedLabel(p.speed)} icon="speed" active={p.speed !== 1} accent={accent} onClick={cycleSpeed} />}
          <SleepChip accent={accent} />
        </div>
        <Gap h={18} />
      </div>
    </motion.div>
  )
}

function SleepChip({ accent }: { accent: string }) {
  const sleepAt = usePlayer((p) => p.sleepAt)
  const [now, setNow] = useState(Date.now())
  useEffect(() => {
    if (sleepAt == null) return
    setNow(Date.now())
    const id = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(id)
  }, [sleepAt])
  const left = sleepAt != null ? Math.floor((sleepAt - now) / 60000) + 1 : null
  return <Chip text={left == null ? 'Timer' : `${left} min`} icon="bedtime" active={left != null} accent={accent} onClick={cycleSleep} />
}

/** The record: the cover in the middle turns while it plays, grooves and a still reflection (Screens.kt Vinyl). */
function Vinyl({ track, seed, playing, accent, size }: { track: Track | null; seed: string; playing: boolean; accent: string; size: number }) {
  const angle = useMotionValue(0)
  useEffect(() => {
    if (!playing || still) return
    let last = -1
    return onFrame((now) => {
      if (last >= 0) angle.set((angle.get() + ((now - last) / 1000) * 30) % 360)
      last = now
    })
  }, [playing, angle])
  const r = size / 2
  const c = r
  const wedge = (center: number, sweep: number) => {
    const s = ((center - sweep / 2) * Math.PI) / 180
    const e = ((center + sweep / 2) * Math.PI) / 180
    return `M ${c} ${c} L ${c + r * Math.cos(s)} ${c + r * Math.sin(s)} A ${r} ${r} 0 0 1 ${c + r * Math.cos(e)} ${c + r * Math.sin(e)} Z`
  }
  return (
    <motion.div
      className="center"
      style={{ width: size, height: size, position: 'relative', flexShrink: 0 }}
      initial={false}
      animate={{ scale: playing ? 1 : 0.9 }}
      transition={spring(Damping.MediumBouncy, Stiffness.Low)}
    >
      <svg width={size} height={size} style={{ position: 'absolute', inset: 0, overflow: 'visible' }} aria-hidden>
        <defs>
          <radialGradient id="vinylGlow" gradientUnits="userSpaceOnUse" cx={c} cy={c} r={r * 1.15}>
            <stop offset="0" stopColor={accent} stopOpacity={0.3} />
            <stop offset="1" stopColor={accent} stopOpacity={0} />
          </radialGradient>
          <radialGradient id="vinylShine" gradientUnits="userSpaceOnUse" cx={c} cy={c} r={r}>
            <stop offset="0" stopColor="#fff" stopOpacity={0} />
            <stop offset="0.5" stopColor="#fff" stopOpacity={0.035} />
            <stop offset="1" stopColor="#fff" stopOpacity={0} />
          </radialGradient>
        </defs>
        <circle cx={c} cy={c} r={r * 1.15} fill="url(#vinylGlow)" />
        <circle cx={c} cy={c} r={r * 0.98} fill="#0b0a08" />
        {Array.from({ length: 27 }, (_, i) => (
          <circle key={i} cx={c} cy={c} r={r * (0.46 + i * 0.019)} fill="none" stroke={`rgba(255,240,173,${i % 4 === 0 ? 0.09 : 0.04})`} strokeWidth={1.2 * PX} />
        ))}
        {/* Three overlapping wedges, narrower each time: the edge of the reflection comes out soft. */}
        {[-45, 135].flatMap((center) => [40, 26, 12].map((sweep) => <path key={`${center}${sweep}`} d={wedge(center, sweep)} fill="url(#vinylShine)" />))}
        <circle cx={c} cy={c} r={r * 0.98} fill="none" stroke="var(--line-strong)" strokeWidth={1} />
      </svg>
      <motion.div style={{ width: '42%', height: '42%', rotate: angle, position: 'relative' }}>
        <Artwork track={track} seed={seed} radius="50%" style={{ width: '100%', height: '100%' }} />
      </motion.div>
      <div style={{ position: 'absolute', width: 12, height: 12, borderRadius: '50%', background: DF.bg, border: `2px solid ${accent}` }} />
    </motion.div>
  )
}

/**
 * The book: cover with its spine and a slight breath while it reads (Screens.kt BookCover).
 */
function BookCover({ track, seed, playing, accent, w, h }: { track: Track | null; seed: string; playing: boolean; accent: string; w: number; h: number }) {
  const t = useClock(playing)
  const breath = pingPong(t, 2600, 0, 1)
  const on = useTweened(playing ? 1 : 0, 500)
  const s = 0.94 + 0.04 * on + 0.02 * breath * on
  const radius = '10px 26px 26px 10px'
  // cameraDistance = 30 · density: a far camera, the 6° turn is barely in perspective.
  return (
    <div style={{ perspective: 1800, flexShrink: 0 }}>
      <div style={{ width: w, height: h, position: 'relative', transform: `scale(${s}) rotateY(${-6 * on}deg)` }}>
        <div style={{ position: 'absolute', inset: '-25%', opacity: 0.22 + 0.12 * breath * on, background: `radial-gradient(closest-side, ${accent}, transparent)` }} />
        <Artwork track={track} seed={seed} radius={radius} style={{ width: '100%', height: '100%' }} />
        <div className="fill" style={{
          borderRadius: radius,
          background: 'linear-gradient(90deg, rgba(0,0,0,0.4) 0%, rgba(255,255,255,0.15) 5%, transparent 10%, transparent 90%, rgba(0,0,0,0.2) 100%)',
        }} />
      </div>
    </div>
  )
}

/** Wave seek bar: tap or drag it; the bars sway while it plays (Screens.kt WaveSeek). */
function WaveSeek({ position, duration, seed, playing, accent, onSeek }: {
  position: number; duration: number; seed: string; playing: boolean; accent: string; onSeek: (f: number) => void
}) {
  const bars = useMemo(() => {
    const r = new KotlinRandom(hashCode(seed))
    return Array.from({ length: 46 }, () => 0.22 + r.nextFloat() * 0.78)
  }, [seed])
  const [ref, { w: W }] = useBox<HTMLDivElement>()
  const [dragFrac, setDragFrac] = useState<number | null>(null)
  const frac = dragFrac ?? (duration > 0 ? position / duration : 0)
  const t = useClock()
  const wob = ((t % 2200) / 2200) * 2 * Math.PI
  const live = useTweened(playing ? 1 : 0, 500)
  const H = 64
  const n = bars.length
  const gap = W / n
  const bw = gap * 0.52
  const mid = H / 2
  const fracAt = (x: number) => Math.min(Math.max(x / Math.max(W, 1), 0), 1)
  const down = useRef<{ x: number; moved: boolean } | null>(null)
  return (
    <div
      ref={ref}
      role="slider"
      tabIndex={0}
      aria-label="Avanzamento"
      aria-valuemin={0}
      aria-valuemax={Math.round(duration / 1000)}
      aria-valuenow={Math.round((frac * duration) / 1000)}
      aria-valuetext={formatTime(frac * duration)}
      onKeyDown={(e) => {
        const step = e.key === 'ArrowRight' ? 5000 : e.key === 'ArrowLeft' ? -5000 : 0
        if (step && duration > 0) onSeek(Math.min(Math.max((position + step) / duration, 0), 1))
      }}
      style={{ width: '100%', height: H, touchAction: 'none' }}
      onPointerDown={(e) => {
        // The whole player follows vertical drags: the bar keeps its own.
        e.stopPropagation()
        ;(e.currentTarget as HTMLElement).setPointerCapture?.(e.pointerId)
        const x = e.clientX - e.currentTarget.getBoundingClientRect().left
        down.current = { x, moved: false }
      }}
      onPointerMove={(e) => {
        const d = down.current
        if (!d) return
        const x = e.clientX - e.currentTarget.getBoundingClientRect().left
        if (!d.moved && Math.abs(x - d.x) > 8) d.moved = true
        if (d.moved) setDragFrac(fracAt(x))
      }}
      onPointerUp={(e) => {
        const d = down.current
        down.current = null
        if (!d) return
        e.stopPropagation()
        if (d.moved) {
          if (dragFrac != null) onSeek(dragFrac)
        } else onSeek(fracAt(d.x))
        setDragFrac(null)
      }}
      onPointerCancel={() => {
        down.current = null
        setDragFrac(null)
      }}
    >
      {W > 0 && (
        <svg width={W} height={H} style={{ display: 'block', overflow: 'visible' }} aria-hidden>
          <defs>
            <linearGradient id="waveGrad" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2={W} y2="0">
              <stop offset="0" stopColor={accent} />
              <stop offset="1" stopColor={`color-mix(in srgb, ${accent} 65%, ${DF.primaryStrong})`} />
            </linearGradient>
          </defs>
          {bars.map((h, i) => {
            const x = gap * (i + 0.5)
            const wave = 1 + 0.22 * live * Math.sin(wob + i * 0.5)
            const bh = Math.min(Math.max(H * 0.8 * h * wave, bw), H)
            const played = (i + 0.5) / n <= frac
            return <line key={i} x1={x} y1={mid - bh / 2} x2={x} y2={mid + bh / 2} stroke={played ? 'url(#waveGrad)' : 'rgba(255,240,173,0.18)'} strokeWidth={bw} strokeLinecap="round" />
          })}
          {dragFrac != null && <circle cx={W * dragFrac} cy={mid} r={bw * 1.4} fill={DF.text} />}
        </svg>
      )}
    </div>
  )
}
