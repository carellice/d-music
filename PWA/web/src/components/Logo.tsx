import { useId } from 'react'
import { Palette } from '../lib/colors.ts'

/** The brand: a D made of waves that draws itself (Ui.kt Logo). [progress] 0..1. */
export function Logo({ progress, size, a = Palette.coral, b = Palette.magenta }: { progress: number; size: number; a?: string; b?: string }) {
  const id = useId()
  const s = size
  const stroke = s * 0.085
  const left = s * 0.22
  const top = s * 0.14
  const bottom = s * 0.86
  const stem = Math.min(Math.max(progress * 3, 0), 1)
  const arcs = [0, 1, 2].map((i) => {
    const p = Math.min(Math.max(progress * 3 - 0.5 - i * 0.5, 0), 1)
    if (p <= 0) return null
    // Right half of an ellipse centred on the stem: the waves leave and come back to the stem, like the icon.
    const inset = i * s * 0.14
    const h = bottom - top - inset * 2
    const rx = s * 0.56 - inset * 1.1
    const ry = h / 2
    const cy = top + inset + ry
    const end = ((-90 + 180 * p) * Math.PI) / 180
    const x1 = left + rx * Math.cos(end)
    const y1 = cy + ry * Math.sin(end)
    return <path key={i} d={`M ${left} ${top + inset} A ${rx} ${ry} 0 0 1 ${x1} ${y1}`} fill="none" stroke={`url(#${id})`} strokeWidth={stroke * (1 - i * 0.22)} strokeLinecap="round" />
  })
  return (
    <svg width={s} height={s} viewBox={`0 0 ${s} ${s}`} style={{ overflow: 'visible', display: 'block', flexShrink: 0 }} aria-hidden>
      <defs>
        <linearGradient id={id} gradientUnits="userSpaceOnUse" x1="0" y1="0" x2={s} y2={s}>
          <stop offset="0" stopColor={a} />
          <stop offset="0.5" stopColor={b} />
          <stop offset="1" stopColor={Palette.amber} />
        </linearGradient>
      </defs>
      <line x1={left} y1={bottom} x2={left} y2={bottom - (bottom - top) * stem} stroke={`url(#${id})`} strokeWidth={stroke} strokeLinecap="round" />
      {arcs}
    </svg>
  )
}
