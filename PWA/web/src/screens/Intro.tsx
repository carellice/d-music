import { useEffect, useState } from 'react'
import { animate, motion } from 'framer-motion'
import { DF } from '../lib/colors.ts'
import { Logo } from '../components/Logo.tsx'
import { still } from '../components/clock.ts'
import { ease, spring, tween } from '../components/motion.ts'

/** Opening: the D draws itself, the name rises, then a round hole widens and uncovers the app (MainActivity.kt Splash). */
export function Intro({ onDone }: { onDone: () => void }) {
  const [draw, setDraw] = useState(0)
  const [hole, setHole] = useState(0)
  useEffect(() => {
    const first = animate(0, 1, { ...tween(900), onUpdate: setDraw })
    let second: { stop: () => void } | null = null
    const id = setTimeout(() => {
      if (still) return onDone()
      second = animate(0, 1, { ...tween(420, ease.reveal), onUpdate: setHole, onComplete: onDone })
    }, still ? 500 : 1250)
    return () => {
      first.stop()
      second?.stop()
      clearTimeout(id)
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])
  // 75% of the longer side covers the corners.
  const mask = hole > 0 ? `radial-gradient(circle at center, transparent ${hole * 75}vmax, #000 calc(${hole * 75}vmax + 1px))` : undefined
  return (
    <div className="fill center" style={{ zIndex: 100, background: `radial-gradient(circle at center, ${DF.primaryStrong}47, transparent 70vmin), ${DF.bg}`, maskImage: mask, WebkitMaskImage: mask }}>
      <div className="column" role="img" aria-label="D Music" style={{ alignItems: 'center', gap: 14, opacity: 1 - Math.min(hole * 3, 1) }}>
        <Logo progress={draw} size={124} />
        <div className="t-display-m row" aria-hidden style={{ fontSize: 44, lineHeight: '50px' }}>
          {[...'DMusic'].map((ch, i) => (
            <motion.span
              key={i}
              initial={{ opacity: 0, y: 30, rotate: 5 }}
              animate={{ opacity: 1, y: 0, rotate: 0 }}
              transition={{ ...spring(0.45, 900), delay: still ? 0 : 0.42 + i * 0.045 }}
              style={{ color: i === 0 ? DF.text : DF.primary, marginRight: i === 0 ? 12 : 0 }}
            >
              {ch}
            </motion.span>
          ))}
        </div>
      </div>
    </div>
  )
}
