import { useEffect, useRef } from 'react'
import { fromOklab, Palette, toOklab } from '../lib/colors.ts'
import { onFrame } from './clock.ts'
import { easeFastOutSlowIn } from './motion.ts'

/** Living background: three nebulas that move slowly and change color with the section (Ui.kt Aurora). */
export function Aurora({ a, b }: { a: string; b: string }) {
  const canvas = useRef<HTMLCanvasElement>(null)
  // Colors animate like animateColorAsState(tween(900)), in Oklab.
  const colors = useRef({ from: [toOklab(a), toOklab(b)], to: [toOklab(a), toOklab(b)], since: 0, current: [toOklab(a), toOklab(b)] })
  useEffect(() => {
    const c = colors.current
    c.from = c.current
    c.to = [toOklab(a), toOklab(b)]
    c.since = performance.now()
  }, [a, b])
  useEffect(() => {
    const el = canvas.current!
    const ctx = el.getContext('2d')!
    let start = -1
    return onFrame((now) => {
      if (start < 0) start = now
      const dpr = window.devicePixelRatio || 1
      const w = el.clientWidth * dpr
      const h = el.clientHeight * dpr
      if (!w || !h) return
      if (el.width !== Math.round(w) || el.height !== Math.round(h)) {
        el.width = Math.round(w)
        el.height = Math.round(h)
      }
      const c = colors.current
      const f = easeFastOutSlowIn(Math.min(1, (now - c.since) / 900))
      c.current = c.from.map((from, i) => from.map((v, k) => v + (c.to[i][k] - v) * f)) as typeof c.current
      const [ca, cb] = c.current.map(fromOklab)
      const phase = (((now - start) % 22000) / 22000) * 2 * Math.PI
      ctx.fillStyle = Palette.ink
      ctx.fillRect(0, 0, w, h)
      const blob = ([r, g, bl]: number[], alpha: number, cx: number, cy: number, rad: number) => {
        const grad = ctx.createRadialGradient(cx, cy, 0, cx, cy, rad)
        grad.addColorStop(0, `rgba(${r},${g},${bl},${0.38 * alpha})`)
        grad.addColorStop(1, `rgba(${r},${g},${bl},0)`)
        ctx.fillStyle = grad
        ctx.beginPath()
        ctx.arc(cx, cy, rad, 0, Math.PI * 2)
        ctx.fill()
      }
      blob(ca, 1, w * (0.2 + 0.15 * Math.sin(phase)), h * (0.12 + 0.06 * Math.cos(phase * 2)), w * 0.85)
      blob(cb, 1, w * (0.9 + 0.1 * Math.cos(phase)), h * (0.38 + 0.08 * Math.sin(phase)), w * 0.75)
      blob(ca, 0.6, w * (0.4 + 0.2 * Math.cos(phase + 1)), h * (0.95 + 0.04 * Math.sin(phase * 2)), w * 0.9)
      const fade = ctx.createLinearGradient(0, 0, 0, h)
      fade.addColorStop(0, 'rgba(11,9,24,0)')
      fade.addColorStop(0.5, 'rgba(11,9,24,0.55)')
      fade.addColorStop(1, 'rgba(11,9,24,1)')
      ctx.fillStyle = fade
      ctx.fillRect(0, 0, w, h)
    })
  }, [])
  return <canvas ref={canvas} className="fill" style={{ display: 'block', width: '100%', height: '100%' }} aria-hidden />
}
