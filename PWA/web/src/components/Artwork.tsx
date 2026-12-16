import { useEffect, useId, useRef, useState, type CSSProperties } from 'react'
import { motion } from 'framer-motion'
import { seedColors } from '../lib/colors.ts'
import type { Track } from '../../../shared/library.ts'
import { tween } from './motion.ts'

/** Tracks without a cover: not asked again during this visit. */
const missing = new Set<number>()

const articles = new Set(['il', 'lo', 'la', 'i', 'gli', 'le', 'un', 'una', 'uno', 'the', 'a', 'an'])
const letterOrDigit = /[\p{L}\p{N}]/u

function letterOf(seed: string): string {
  const words = seed.split(/[ '’]/).filter((w) => letterOrDigit.test(w))
  const word = words.find((w) => !articles.has(w.toLowerCase())) ?? words[0]
  const ch = word ? [...word].find((c) => letterOrDigit.test(c)) : undefined
  return ch ? ch.toUpperCase() : '♪'
}

function useSize<T extends HTMLElement>(): [React.RefObject<T>, { w: number; h: number }] {
  const ref = useRef<T>(null)
  const [size, setSize] = useState({ w: 0, h: 0 })
  useEffect(() => {
    const el = ref.current
    if (!el) return
    const ro = new ResizeObserver(() => setSize({ w: el.clientWidth, h: el.clientHeight }))
    ro.observe(el)
    return () => ro.disconnect()
  }, [])
  return [ref, size]
}

/** A cover drawn with the album colors: gradient, rings and the first letter (Ui.kt GeneratedArt). */
function GeneratedArt({ seed }: { seed: string }) {
  const [a, b] = seedColors(seed)
  const [ref, { w, h }] = useSize<HTMLDivElement>()
  const gid = useId()
  const m = Math.min(w, h)
  return (
    <div ref={ref} className="fill">
      {w > 0 && (
        <svg width={w} height={h} style={{ display: 'block', position: 'absolute', inset: 0 }} aria-hidden>
          <defs>
            <linearGradient id={gid} gradientUnits="userSpaceOnUse" x1="0" y1="0" x2={w} y2={h}>
              <stop offset="0" stopColor={a} />
              <stop offset="1" stopColor={b} />
            </linearGradient>
          </defs>
          <rect width={w} height={h} fill={`url(#${gid})`} />
          {[1, 2, 3, 4, 5].map((i) => (
            <circle key={i} cx={w * 0.82} cy={h * 0.85} r={m * 0.18 * i} fill="none" stroke="rgba(255,255,255,0.10)" strokeWidth={m * 0.025} />
          ))}
        </svg>
      )}
      <div style={{ position: 'absolute', left: 10, top: 4, color: 'rgba(255,255,255,0.92)', fontWeight: 900, fontSize: 30, lineHeight: 'normal' }}>{letterOf(seed)}</div>
    </div>
  )
}

/** The track's cover, or one drawn with the album colors (Ui.kt Artwork). [radius] is the shape. */
export function Artwork({ track, seed, style, radius, className }: {
  track: Track | null
  seed: string
  style?: CSSProperties
  radius: string | number
  className?: string
}) {
  const id = track?.id ?? null
  const [loaded, setLoaded] = useState<number | null>(null)
  const show = id != null && !missing.has(id)
  return (
    <div className={className} style={{ position: 'relative', overflow: 'hidden', borderRadius: radius, flexShrink: 0, ...style }}>
      <GeneratedArt seed={seed} />
      {show && (
        <motion.img
          key={id}
          src={`/api/cover/${id}`}
          alt=""
          draggable={false}
          loading="lazy"
          decoding="async"
          initial={{ opacity: 0 }}
          animate={{ opacity: loaded === id ? 1 : 0 }}
          transition={tween(400)}
          onLoad={() => setLoaded(id)}
          onError={() => {
            missing.add(id)
            setLoaded(null)
          }}
          className="fill"
          style={{ objectFit: 'cover', width: '100%', height: '100%' }}
        />
      )}
    </div>
  )
}
