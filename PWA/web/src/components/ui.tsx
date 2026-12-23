import { useEffect, useRef, useState, type CSSProperties, type ReactNode } from 'react'
import { animate, AnimatePresence, motion, useMotionValue, type MotionStyle } from 'framer-motion'
import { uiIcons } from '../lib/icons.gen.ts'
import { alpha, DF } from '../lib/colors.ts'
import { useStore } from '../lib/store.ts'
import { still, useClock } from './clock.ts'
import { ease, enterDefault, pingPong, spring, tween } from './motion.ts'

export type IconName = keyof typeof uiIcons

export function Icon({ name, size = 24, color, style }: { name: IconName; size?: number; color?: string; style?: CSSProperties }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" fill={color ?? 'currentColor'} style={{ display: 'block', flexShrink: 0, ...style }}
      aria-hidden dangerouslySetInnerHTML={{ __html: uiIcons[name] }} />
  )
}

/** Compose's default long press timeout. */
const LONG_PRESS_MS = 400

/** Modifier.bouncy (Ui.kt): shrinks to [press] under the finger and comes back with a bounce. Optional long press. */
export function Bouncy({ onClick, onLongPress, children, className, style, label, disabled, press = 0.94 }: {
  onClick: () => void
  onLongPress?: () => void
  children?: ReactNode
  className?: string
  style?: MotionStyle
  label?: string
  disabled?: boolean
  press?: number
}) {
  const [pressed, setPressed] = useState(false)
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null)
  const longFired = useRef(false)
  const start = useRef({ x: 0, y: 0 })
  const stop = () => {
    if (timer.current) clearTimeout(timer.current)
    timer.current = null
    setPressed(false)
  }
  return (
    <motion.div
      role="button"
      tabIndex={disabled ? -1 : 0}
      aria-label={label}
      className={className}
      style={{ cursor: 'pointer', ...style }}
      animate={{ scale: pressed ? press : 1 }}
      transition={pressed ? spring(1, 900) : spring(0.42, 380)}
      onPointerDown={(e) => {
        // The innermost pressable takes the touch, like Compose consumes it.
        e.stopPropagation()
        if (e.button !== 0 || disabled) return
        start.current = { x: e.clientX, y: e.clientY }
        longFired.current = false
        setPressed(true)
        if (onLongPress) {
          timer.current = setTimeout(() => {
            longFired.current = true
            try { navigator.vibrate?.(25) } catch { /* not supported */ }
            onLongPress()
          }, LONG_PRESS_MS)
        }
      }}
      onPointerMove={(e) => {
        if (pressed && Math.hypot(e.clientX - start.current.x, e.clientY - start.current.y) > 8) stop()
      }}
      onPointerUp={(e) => {
        e.stopPropagation()
        const fire = pressed && !longFired.current
        stop()
        if (fire) onClick()
      }}
      onPointerCancel={stop}
      onPointerLeave={stop}
      onContextMenu={(e) => { if (onLongPress) e.preventDefault() }}
      onKeyDown={(e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault()
          onClick()
        }
      }}
    >
      {children}
    </motion.div>
  )
}

/** Sets the accent of chips, buttons and pills inside (styles.css). */
const withAccent = (accent?: string) => (accent ? { ['--accent' as string]: accent } : {})

export function IconBtn({ icon, label, color = DF.text, size = 44, onClick }: { icon: IconName; label: string; color?: string; size?: number; onClick: () => void }) {
  return (
    <Bouncy onClick={onClick} label={label} press={0.92} className="center" style={{ width: size, height: size, borderRadius: '50%', flexShrink: 0 }}>
      <Icon name={icon} size={size * 0.56} color={color} />
    </Bouncy>
  )
}

export function Chip({ text, active, icon, accent, onClick }: { text: string; active: boolean; icon?: IconName; accent?: string; onClick: () => void }) {
  return (
    <Bouncy onClick={onClick} press={0.92} className={`chip t-label-l ${active ? 'on' : ''}`} style={withAccent(accent)}>
      {icon && <Icon name={icon} size={16} />}
      {text}
    </Bouncy>
  )
}

export function GoldButton({ text, icon, filled = true, dense, accent, style, onClick }: {
  text: string; icon?: IconName; filled?: boolean; dense?: boolean; accent?: string; style?: MotionStyle; onClick: () => void
}) {
  return (
    <Bouncy onClick={onClick} press={0.95} className={`btn ${filled ? '' : 'ghost'} ${dense ? 'small' : ''}`} style={{ ...withAccent(accent), ...style }}>
      {icon && <Icon name={icon} size={20} />}
      {text}
    </Bouncy>
  )
}

export const Pill = ({ text, accent }: { text: string; accent?: string }) => <div className="pill t-label-s" style={withAccent(accent)}>{text}</div>

export function SectionHeader({ title, subtitle, children }: { title: string; subtitle?: string; children?: ReactNode }) {
  return (
    <div className="row" style={{ gap: 12, textAlign: 'left' }}>
      <div className="grow">
        <div className="t-headline-s">{title}</div>
        {subtitle && <div className="t-body-m">{subtitle}</div>}
      </div>
      {children}
    </div>
  )
}

export function ProgressLine({ value, accent = DF.primary, style }: { value: number; accent?: string; style?: CSSProperties }) {
  return (
    <div style={{ width: '100%', height: 4, borderRadius: 2, background: 'var(--surface-higher)', overflow: 'hidden', ...style }}>
      <div style={{ width: `${Math.min(Math.max(value, 0), 1) * 100}%`, height: 4, borderRadius: 2, background: accent }} />
    </div>
  )
}

/** Round play/pause button, full of accent, with a ring that breathes while it plays (Ui.kt PlayButton). */
export function PlayButton({ playing, accent = DF.primary, size, onClick }: { playing: boolean; accent?: string; size: number; onClick: () => void }) {
  const breath = pingPong(useClock(playing), 3200, 0, 1)
  return (
    <Bouncy onClick={onClick} press={0.92} label={playing ? 'Pausa' : 'Riproduci'} className="center" style={{ width: size, height: size, position: 'relative', flexShrink: 0 }}>
      {playing && <div className="fill" style={{ borderRadius: '50%', background: alpha(accent, 0.1 + 0.14 * breath), transform: `scale(${1.1 + 0.1 * breath})` }} />}
      <div className="fill" style={{ borderRadius: '50%', background: `linear-gradient(135deg, ${accent}, color-mix(in srgb, ${accent} 65%, ${DF.primaryStrong}))` }} />
      <AnimatePresence initial={false}>
        <motion.div
          key={playing ? 'pause' : 'play'}
          className="fill center"
          initial={{ scale: 0.4, opacity: 0 }}
          animate={{ scale: 1, opacity: 1, transition: { scale: spring(0.42, 380), opacity: enterDefault } }}
          exit={{ scale: 0.4, opacity: 0, transition: enterDefault }}
        >
          <Icon name={playing ? 'pause' : 'play_arrow'} size={size * 0.5} color={DF.onPrimary} />
        </motion.div>
      </AnimatePresence>
    </Bouncy>
  )
}

/** Bars that dance next to the playing track (Ui.kt EqBars). */
export function EqBars({ playing, color }: { playing: boolean; color: string }) {
  const t = useClock()
  const [calm, setCalm] = useState(playing ? 1 : 0)
  const calmRef = useRef(calm)
  useEffect(() => {
    const c = animate(calmRef.current, playing ? 1 : 0, { ...tween(300), onUpdate: (v) => { calmRef.current = v; setCalm(v) } })
    return () => c.stop()
  }, [playing])
  const W = 18
  const H = 16
  const w = W / 5
  return (
    <svg width={W} height={H} style={{ overflow: 'visible', display: 'block', flexShrink: 0 }} aria-hidden>
      {[420, 560, 380].map((d, i) => {
        const l = pingPong(t, d, 0.25, 1)
        const h = H * (0.3 + (l - 0.3) * calm)
        const x = w * (i * 2 + 0.5)
        return <line key={d} x1={x} y1={H} x2={x} y2={H - h} stroke={color} strokeWidth={w} strokeLinecap="round" />
      })}
    </svg>
  )
}

const seen = new WeakSet<Element>()
let observer: IntersectionObserver | null = null

function appearObserver() {
  observer ??= new IntersectionObserver((entries) => {
    for (const e of entries) {
      if (!e.isIntersecting) continue
      const el = e.target as HTMLElement
      observer!.unobserve(el)
      seen.add(el)
      el.style.animation = `appear 620ms var(--ease-letter) ${el.dataset.delay ?? 0}ms both`
    }
  })
  return observer
}

/** Modifier.reveal: the first rows come in one after the other from below, when they first reach the screen. */
export function Appear({ index, children, className, style }: { index: number; children: ReactNode; className?: string; style?: CSSProperties }) {
  const ref = useRef<HTMLDivElement>(null)
  const animated = index <= 14 && !still
  useEffect(() => {
    const el = ref.current!
    if (!animated || seen.has(el)) return
    const o = appearObserver()
    o.observe(el)
    return () => o.unobserve(el)
  }, [animated])
  return (
    <div ref={ref} data-delay={Math.min(index, 10) * 55} className={`${animated ? 'appear' : ''} ${className ?? ''}`} style={style}>
      {children}
    </div>
  )
}

const headlinesSeen = new Set<string>()

/** Page title: the words rise one at a time, then the golden one gets its hand-drawn underline (Ui.kt AnimatedHeadline). */
export function AnimatedHeadline({ text, gold }: { text: string; gold: string }) {
  const go = useStore((s) => s.splashDone)
  const [known] = useState(() => headlinesSeen.has(text))
  useEffect(() => { if (go) headlinesSeen.add(text) }, [go, text])
  const words = text.split(' ')
  return (
    <h1 className="t-display-m" aria-label={text} style={{ display: 'flex', flexWrap: 'wrap', columnGap: '.24em', perspective: 600 }}>
      {words.map((word, i) => (
        <motion.span
          key={i}
          aria-hidden
          initial={known ? false : { opacity: 0, y: 28, rotateX: -50 }}
          animate={go || known ? { opacity: 1, y: 0, rotateX: 0 } : undefined}
          transition={{ ...spring(0.62, 260), delay: still ? 0 : i * 0.07 }}
          style={{ position: 'relative', color: word === gold ? DF.primary : DF.text }}
        >
          {word}
          {word === gold && (
            <motion.svg
              viewBox="0 0 100 10" preserveAspectRatio="none"
              initial={known ? false : { clipPath: 'inset(-6px 102% -6px -2%)' }}
              animate={go || known ? { clipPath: 'inset(-6px -2% -6px -2%)' } : undefined}
              transition={tween(700, ease.reveal, words.length * 70 + 250)}
              style={{ position: 'absolute', left: 0, bottom: -7, width: '96%', height: 10, overflow: 'visible' }}
            >
              <path d="M0 6 C 14 10, 30 9, 45 5 S 78 0, 100 4" fill="none" stroke={DF.primaryStrong} strokeWidth={3.5} strokeLinecap="round" vectorEffect="non-scaling-stroke" />
            </motion.svg>
          )}
        </motion.span>
      ))}
    </h1>
  )
}

/** Modifier.basicMarquee(): after 1.2 s the text scrolls at 30 dp/s, three times, a third of the width apart. */
export function Marquee({ children, className, style }: { children: string; className?: string; style?: CSSProperties }) {
  const box = useRef<HTMLDivElement>(null)
  const text = useRef<HTMLSpanElement>(null)
  const x = useMotionValue(0)
  const [gap, setGap] = useState<number | null>(null)
  useEffect(() => {
    const b = box.current!
    const t = text.current!
    x.set(0)
    const overflow = t.offsetWidth > b.clientWidth + 1
    setGap(overflow ? b.clientWidth / 3 : null)
    if (!overflow) return
    const distance = t.offsetWidth + b.clientWidth / 3
    let stopped = false
    let current: { stop: () => void } | null = null
    ;(async () => {
      for (let i = 0; i < 3 && !stopped; i++) {
        await new Promise((r) => setTimeout(r, 1200))
        if (stopped) return
        current = animate(x, -distance, { duration: distance / 30, ease: 'linear' })
        await current
        x.set(0)
      }
    })()
    return () => {
      stopped = true
      current?.stop()
    }
  }, [children, x])
  return (
    <div ref={box} className={className} style={{ overflow: 'hidden', whiteSpace: 'nowrap', ...style }}>
      <motion.div style={{ x, display: 'inline-flex', whiteSpace: 'nowrap' }}>
        <span ref={text}>{children}</span>
        {gap != null && <span style={{ paddingLeft: gap }}>{children}</span>}
      </motion.div>
    </div>
  )
}

/** Placeholders with a sheen while the library loads. */
export function Loading() {
  return (
    <div className="column" style={{ padding: '0 20px', gap: 12 }} aria-label="Caricamento">
      <div className="shimmer" style={{ width: '70%', height: 40, borderRadius: 14 }} />
      <div className="shimmer" style={{ height: 52, borderRadius: 16 }} />
      {[0, 1, 2, 3, 4, 5].map((i) => <div key={i} className="shimmer" style={{ height: 66, borderRadius: 20 }} />)}
    </div>
  )
}

export function EmptyState({ icon, title, text, children }: { icon: IconName; title: string; text: string; children?: ReactNode }) {
  const t = useClock()
  return (
    <div className="center column grow" style={{ padding: '0 36px 110px', textAlign: 'center' }}>
      <div className="center card" style={{ width: 96, height: 96, transform: `translateY(${pingPong(t, 3200, -4, 4)}px)` }}>
        <Icon name={icon} size={44} color={DF.primary} />
      </div>
      <div style={{ height: 22 }} />
      <div className="t-headline-s">{title}</div>
      <div style={{ height: 8 }} />
      <div className="t-body-m">{text}</div>
      {children}
    </div>
  )
}

export function Toast({ text, bottom }: { text: string | null; bottom: number }) {
  const last = useRef('')
  if (text != null) last.current = text
  return (
    <div className="toast-anchor" role="status" style={{ padding: `0 20px calc(env(safe-area-inset-bottom) + ${bottom}px)` }}>
      <AnimatePresence>
        {text != null && (
          <motion.div
            className="t-label-l"
            initial={{ y: 60, opacity: 0 }}
            animate={{ y: 0, opacity: 1, transition: { y: spring(0.42, 380), opacity: enterDefault } }}
            exit={{ y: 60, opacity: 0, transition: enterDefault }}
            style={{ background: 'var(--surface-higher)', border: '1px solid var(--line-strong)', borderRadius: 18, padding: '12px 18px', textAlign: 'center' }}
          >
            {last.current}
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  )
}

/** Text field: golden border on focus; with [icon] it is a search field and the X empties it. */
export function Field({ value, onChange, placeholder, type = 'text', autoComplete = 'off', icon, onDone }: {
  value: string; onChange: (v: string) => void; placeholder: string; type?: string; autoComplete?: string; icon?: IconName; onDone?: () => void
}) {
  return (
    <div className="field">
      {icon && <Icon name={icon} size={22} />}
      <input
        value={value}
        onChange={(e) => onChange(e.target.value)}
        onKeyDown={(e) => {
          if (e.key !== 'Enter' || !onDone) return
          e.preventDefault()
          onDone()
        }}
        placeholder={placeholder}
        aria-label={placeholder}
        type={type}
        autoComplete={autoComplete}
        autoCapitalize="none"
        spellCheck={false}
        enterKeyHint={icon ? 'search' : 'done'}
      />
      <AnimatePresence>
        {icon && value !== '' && (
          <motion.div initial={{ scale: 0, opacity: 0 }} animate={{ scale: 1, opacity: 1 }} exit={{ scale: 0, opacity: 0 }} transition={enterDefault} style={{ marginRight: -8 }}>
            <IconBtn icon="close" label="Cancella" color={DF.muted} size={40} onClick={() => onChange('')} />
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  )
}

export const Gap = ({ h = 0, w = 0 }: { h?: number; w?: number }) => <div style={{ height: h, width: w, flexShrink: 0 }} />
