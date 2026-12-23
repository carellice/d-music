import { useEffect, useState, type CSSProperties } from 'react'
import { motion } from 'framer-motion'
import { DF, dominantColor, monogram } from '../lib/colors.ts'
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

/** The track's cover, or a monogram on a gradient from its name (Ui.kt Artwork). [radius] is the shape. */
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
    <div className={className} style={{ position: 'relative', overflow: 'hidden', borderRadius: radius, flexShrink: 0, containerType: 'size', ...style }}>
      <div className="fill center" aria-hidden style={{ background: monogram(seed), font: '800 46cqmin/1 var(--display)', color: DF.text }}>{letterOf(seed)}</div>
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
      <div className="fill" style={{ borderRadius: 'inherit', border: '1px solid var(--line)' }} />
    </div>
  )
}

const accents = new Map<number, string>()

/** The accent of the cover, only for the player and the detail page; gold without a cover (Ui.kt rememberAccent). */
export function useAccent(track: Track | null | undefined): string {
  const id = track?.id ?? null
  const [accent, setAccent] = useState(() => (id != null && accents.get(id)) || DF.primary)
  useEffect(() => {
    if (id == null) return setAccent(DF.primary)
    const known = accents.get(id)
    if (known) return setAccent(known)
    let on = true
    const done = (c: string | null) => {
      accents.set(id, c ?? DF.primary)
      if (on) setAccent(c ?? DF.primary)
    }
    const img = new Image()
    img.onload = () => {
      const canvas = document.createElement('canvas')
      canvas.width = canvas.height = 32
      const ctx = canvas.getContext('2d', { willReadFrequently: true })!
      ctx.drawImage(img, 0, 0, 32, 32)
      done(dominantColor(ctx.getImageData(0, 0, 32, 32).data))
    }
    // No cover, or no connection: gold for now, asked again next time.
    img.onerror = () => { if (on) setAccent(DF.primary) }
    img.src = `/api/cover/${id}`
    return () => { on = false }
  }, [id])
  return accent
}

/** The blurred cover with a halo of the accent, fading into the background (Screens.kt HeroBackdrop). */
export function HeroBackdrop({ track, seed, accent }: { track: Track | null; seed: string; accent: string }) {
  const fade = 'linear-gradient(180deg, #000 60%, transparent)'
  return (
    <div className="fill" style={{ overflow: 'hidden', pointerEvents: 'none', maskImage: fade, WebkitMaskImage: fade }}>
      {track && <Artwork track={track} seed={seed} radius={0} style={{ position: 'absolute', inset: -40, opacity: 0.55, filter: 'blur(60px)' }} />}
      <div className="fill" style={{ background: `linear-gradient(180deg, #05050559, #050505cc), radial-gradient(circle at 50% 30%, ${accent}38, transparent 90%)` }} />
    </div>
  )
}
