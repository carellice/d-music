import { useEffect, useRef, useState, type CSSProperties, type ReactNode } from 'react'
import { animate, AnimatePresence, motion, useMotionValue, type MotionStyle } from 'framer-motion'
import { uiIcons } from '../lib/icons.gen.ts'
import { alpha, Palette } from '../lib/colors.ts'
import { Logo } from './Logo.tsx'
import { useClock } from './clock.ts'
import { cssSpring, Damping, enterDefault, pingPong, PX, spring, Stiffness, tween } from './motion.ts'

export type IconName = keyof typeof uiIcons

export function Icon({ name, size = 24, color, style }: { name: IconName; size?: number; color?: string; style?: CSSProperties }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" fill={color ?? 'currentColor'} style={{ display: 'block', flexShrink: 0, ...style }}
      aria-hidden dangerouslySetInnerHTML={{ __html: uiIcons[name] }} />
  )
}

/** Compose's default long press timeout. */
const LONG_PRESS_MS = 400

/**
 * Modifier.bouncy (Ui.kt): shrinks to 0.94 under the finger and comes back with a bounce,
 * spring(MediumBouncy, Medium). Optional long press, like detectTapGestures.
 */
export function Bouncy({ onClick, onLongPress, children, className, style, label, disabled }: {
  onClick: () => void
  onLongPress?: () => void
  children?: ReactNode
  className?: string
  style?: MotionStyle
  label?: string
  disabled?: boolean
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
      animate={{ scale: pressed ? 0.94 : 1 }}
      transition={spring(Damping.MediumBouncy, Stiffness.Medium)}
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

export function IconBtn({ icon, label, color = Palette.text, size = 44, onClick }: { icon: IconName; label: string; color?: string; size?: number; onClick: () => void }) {
  return (
    <Bouncy onClick={onClick} label={label} className="center" style={{ width: size, height: size, borderRadius: '50%', flexShrink: 0 }}>
      <Icon name={icon} size={size * 0.56} color={color} />
    </Bouncy>
  )
}

export function Chip({ text, active, color, onClick }: { text: string; active: boolean; color: string; onClick: () => void }) {
  // clip.background.bouncy.padding: the background stays still, the text shrinks.
  return (
    <motion.div
      initial={false}
      animate={{ backgroundColor: active ? alpha(color, 0.22) : Palette.line }}
      transition={spring()}
      style={{ borderRadius: 999, flexShrink: 0, overflow: 'hidden' }}
    >
      <Bouncy onClick={onClick} className="t-small" style={{ padding: '8px 14px', fontWeight: 700, color: active ? color : Palette.text, whiteSpace: 'nowrap' }}>
        {text}
      </Bouncy>
    </motion.div>
  )
}

export function ProgressLine({ value, a, b, style }: { value: number; a: string; b: string; style?: CSSProperties }) {
  return (
    <div style={{ width: '100%', height: 4, borderRadius: 2, background: Palette.line, overflow: 'hidden', ...style }}>
      <div style={{ width: `${Math.min(Math.max(value, 0), 1) * 100}%`, height: 4, borderRadius: 2, background: `linear-gradient(90deg, ${a}, ${b})` }} />
    </div>
  )
}

/**
 * Round play/pause button with the section gradient (Ui.kt PlayButton). The native "glow" is a radial
 * gradient whose default radius is half the button, so it stays hidden under the button: not drawn here.
 */
export function PlayButton({ playing, a, b, size, onClick }: { playing: boolean; a: string; b: string; size: number; onClick: () => void }) {
  return (
    <Bouncy onClick={onClick} label={playing ? 'Pausa' : 'Riproduci'} className="center" style={{ width: size, height: size, position: 'relative', flexShrink: 0 }}>
      <div className="fill" style={{ borderRadius: '50%', background: `linear-gradient(135deg, ${a}, ${b})` }} />
      <AnimatePresence initial={false}>
        <motion.div
          key={playing ? 'pause' : 'play'}
          className="fill center"
          initial={{ scale: 0.4, opacity: 0 }}
          animate={{ scale: 1, opacity: 1, transition: { scale: spring(Damping.MediumBouncy), opacity: enterDefault } }}
          exit={{ scale: 0.4, opacity: 0, transition: enterDefault }}
        >
          <Icon name={playing ? 'pause' : 'play_arrow'} size={size * 0.48} color="#fff" />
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

const appearSpring = cssSpring(Damping.LowBouncy, Stiffness.Low)
const seen = new WeakSet<Element>()
let observer: IntersectionObserver | null = null

function appearObserver() {
  observer ??= new IntersectionObserver((entries) => {
    for (const e of entries) {
      if (!e.isIntersecting) continue
      const el = e.target as HTMLElement
      observer!.unobserve(el)
      seen.add(el)
      el.style.animation = `appear ${appearSpring.ms}ms ${appearSpring.easing} ${el.dataset.delay ?? 0}ms both`
    }
  })
  return observer
}

/**
 * Modifier.appear: rows come in one after the other from below, when they first reach the screen
 * (the lazy lists of Compose create them at that moment).
 */
export function Appear({ index, children, className, style }: { index: number; children: ReactNode; className?: string; style?: CSSProperties }) {
  const ref = useRef<HTMLDivElement>(null)
  useEffect(() => {
    const el = ref.current!
    if (seen.has(el)) return
    const o = appearObserver()
    o.observe(el)
    return () => o.unobserve(el)
  }, [])
  return (
    <div ref={ref} data-delay={index < 14 ? index * 35 : 0} className={'appear ' + (className ?? '')} style={{ ['--rise' as string]: `${60 * PX}px`, ...style }}>
      {children}
    </div>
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

export function Loading() {
  const t = useClock()
  return (
    <div className="fill center">
      <Logo progress={pingPong(t, 1400, 0, 1)} size={70} />
    </div>
  )
}

export function EmptyState({ icon, title, text, children }: { icon: IconName; title: string; text: string; children?: ReactNode }) {
  const t = useClock()
  return (
    <div className="fill center column" style={{ padding: 36, textAlign: 'center' }}>
      <div className="center" style={{
        width: 96, height: 96, borderRadius: 30, background: Palette.panel, border: `1px solid ${Palette.line}`,
        transform: `translateY(${pingPong(t, 2200, -8, 8) * PX}px)`,
      }}>
        <Icon name={icon} size={44} color={Palette.muted} />
      </div>
      <div style={{ height: 22 }} />
      <div className="t-title">{title}</div>
      <div style={{ height: 8 }} />
      <div className="t-body">{text}</div>
      {children}
    </div>
  )
}

export function Toast({ text }: { text: string | null }) {
  const last = useRef('')
  if (text != null) last.current = text
  return (
    <div className="toast-anchor">
      <AnimatePresence>
        {text != null && (
          <motion.div
            className="t-name status-pad"
            initial={{ y: '-100%', opacity: 0 }}
            animate={{ y: 0, opacity: 1, transition: enterDefault }}
            exit={{ y: '-100%', opacity: 0, transition: enterDefault }}
            style={{ paddingTop: 'calc(env(safe-area-inset-top) + 10px)' }}
          >
            <div style={{ fontSize: 14, background: Palette.panel, border: `1px solid ${Palette.line}`, borderRadius: 999, padding: '10px 18px' }}>{last.current}</div>
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  )
}

export function SearchField({ value, hint, onChange }: { value: string; hint: string; onChange: (v: string) => void }) {
  return (
    <div className="row" style={{ height: 50, borderRadius: 16, background: alpha(Palette.panel, 0.8), border: `1px solid ${Palette.line}`, padding: '0 14px' }}>
      <Icon name="search" color={Palette.muted} />
      <div style={{ width: 10 }} />
      <div style={{ flex: 1, position: 'relative', minWidth: 0 }}>
        {value === '' && <div className="t-body" style={{ position: 'absolute', top: '50%', transform: 'translateY(-50%)', pointerEvents: 'none', whiteSpace: 'nowrap' }}>{hint}</div>}
        <input
          value={value}
          onChange={(e) => onChange(e.target.value)}
          className="t-name"
          style={{ fontWeight: 400, width: '100%', caretColor: Palette.coral }}
          enterKeyHint="search"
          aria-label={hint}
        />
      </div>
      <AnimatePresence>
        {value !== '' && (
          <motion.div initial={{ scale: 0, opacity: 0 }} animate={{ scale: 1, opacity: 1 }} exit={{ scale: 0, opacity: 0 }} transition={enterDefault}>
            <IconBtn icon="close" label="Cancella" color={Palette.muted} size={34} onClick={() => onChange('')} />
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  )
}

export const Gap = ({ h = 0, w = 0 }: { h?: number; w?: number }) => <div style={{ height: h, width: w, flexShrink: 0 }} />
