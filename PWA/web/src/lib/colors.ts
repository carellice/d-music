import { hashCode } from './kotlinRandom.ts'

/** Tokens of the Dueffe design system used from the code; the others live in styles.css. */
export const DF = {
  bg: '#050505',
  text: '#FFFAF0',
  muted: '#B8AA8D',
  primary: '#FFD84D',
  primaryStrong: '#FFB800',
  secondary: '#FFF0AD',
  onPrimary: '#161006',
  error: '#FF9B85',
}

/** "#RRGGBB" with an alpha, as Compose's color.copy(alpha = a). */
export function alpha(hex: string, a: number): string {
  const n = parseInt(hex.slice(1), 16)
  return `rgba(${(n >> 16) & 255},${(n >> 8) & 255},${n & 255},${a})`
}

type Rgb = [number, number, number]

/** [h] 0..360, [s] and [v] 0..1, to 0..255. */
function hsv(h: number, s: number, v: number): Rgb {
  const f = (n: number) => {
    const k = (n + h / 60) % 6
    return Math.round(255 * (v - v * s * Math.max(0, Math.min(k, 4 - k, 1))))
  }
  return [f(5), f(3), f(1)]
}

/** The fallback cover: two stable colors from the name (Ui.kt Monogram). */
export function monogram(seed: string): string {
  const hue = (Math.abs(hashCode(seed)) | 0) % 360
  return `linear-gradient(135deg, rgb(${hsv(hue, 0.55, 0.55)}), rgb(${hsv((hue + 40) % 360, 0.7, 0.22)}))`
}

/** Accent of a cover (Ui.kt dominantColor), or null when it has no clear color. [data] is RGBA. */
export function dominantColor(data: Uint8ClampedArray): string | null {
  let r = 0, g = 0, b = 0, weight = 0
  for (let i = 0; i < data.length; i += 4) {
    const max = Math.max(data[i], data[i + 1], data[i + 2])
    const s = max ? 1 - Math.min(data[i], data[i + 1], data[i + 2]) / max : 0
    const v = max / 255
    if (s < 0.25 || v < 0.3) continue
    const w = s * v
    r += data[i] * w; g += data[i + 1] * w; b += data[i + 2] * w; weight += w
  }
  if (weight < 6) return null
  r /= weight; g /= weight; b /= weight
  const max = Math.max(r, g, b)
  const d = max - Math.min(r, g, b)
  const hue = d === 0 ? 0 : 60 * (max === r ? ((g - b) / d + 6) % 6 : max === g ? (b - r) / d + 2 : (r - g) / d + 4)
  const c = hsv(hue, Math.min(Math.max(d / max, 0.35), 0.8), Math.max(max / 255, 0.88))
  // Lightened until it reads on black and carries dark text: full blues and violets are too dark.
  const l = (0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]) / 255
  const t = l >= 0.5 ? 0 : (0.5 - l) / (1 - l)
  return '#' + c.map((x) => Math.round(x + (255 - x) * t).toString(16).padStart(2, '0')).join('')
}
