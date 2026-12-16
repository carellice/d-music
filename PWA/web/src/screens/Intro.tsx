import { useEffect, useState } from 'react'
import { animate } from 'framer-motion'
import { Palette } from '../lib/colors.ts'
import { Aurora } from '../components/Aurora.tsx'
import { Logo } from '../components/Logo.tsx'
import { Gap } from '../components/ui.tsx'
import { Damping, PX, spring, Stiffness, tween } from '../components/motion.ts'

/** Opening: the D draws itself wave after wave, then the name (MainActivity.kt Intro). */
export function Intro() {
  const [draw, setDraw] = useState(0)
  const [word, setWord] = useState(0)
  useEffect(() => {
    let second: { stop: () => void } | null = null
    const first = animate(0, 1, {
      ...tween(950),
      onUpdate: setDraw,
      onComplete: () => { second = animate(0, 1, { ...spring(Damping.MediumBouncy, Stiffness.Low), onUpdate: setWord }) },
    })
    return () => {
      first.stop()
      second?.stop()
    }
  }, [])
  return (
    <div className="fill center" style={{ background: Palette.ink }}>
      <Aurora a={Palette.coral} b={Palette.magenta} />
      <div className="column" style={{ alignItems: 'center', position: 'relative' }}>
        <Logo progress={draw} size={120} />
        <Gap h={18} />
        <div className="t-hero" style={{ fontSize: 40, opacity: Math.min(Math.max(word, 0), 1), transform: `translateY(${(1 - word) * 40 * PX}px)` }}>D Music</div>
      </div>
    </div>
  )
}
