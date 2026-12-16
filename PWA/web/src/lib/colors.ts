import { hashCode } from './kotlinRandom.ts'

// Ui.kt Palette, as CSS colors.
export const Palette = {
  ink: '#0B0918',
  panel: '#17132B',
  line: 'rgba(255,255,255,0.122)',
  text: '#F5F2FF',
  muted: '#9D97BA',
  coral: '#FF5E7E',
  magenta: '#C850FF',
  amber: '#FFB347',
  teal: '#3FD8C2',
}

export type Section = 'music' | 'books'

export const accents = (section: Section): [string, string] =>
  section === 'music' ? [Palette.coral, Palette.magenta] : [Palette.amber, Palette.teal]

/** "#RRGGBB" with an alpha, as Compose's color.copy(alpha = a). */
export function alpha(hex: string, a: number): string {
  const n = parseInt(hex.slice(1), 16)
  return `rgba(${(n >> 16) & 255},${(n >> 8) & 255},${n & 255},${a})`
}

/** Compose Color.hsv. */
function hsv(h: number, s: number, v: number): string {
  const f = (n: number) => {
    const k = (n + h / 60) % 6
    return Math.round(255 * (v - v * s * Math.max(0, Math.min(k, 4 - k, 1))))
  }
  return '#' + [f(5), f(3), f(1)].map((x) => x.toString(16).padStart(2, '0')).join('')
}

const seedCache = new Map<string, [string, string]>()

/** Two stable colors per album, from its name: the fallback cover and the player's glow (Ui.kt seedColors). */
export function seedColors(seed: string): [string, string] {
  const known = seedCache.get(seed)
  if (known) return known
  const h = Math.abs(hashCode(seed)) | 0
  const hue = h % 360
  const pair: [string, string] = [hsv(hue, 0.62, 0.95), hsv((hue + 40 + (Math.trunc(h / 360) % 80)) % 360, 0.72, 0.55)]
  seedCache.set(seed, pair)
  return pair
}

// animateColorAsState interpolates in Oklab: the same here, for the aurora that changes with the section.
type Lab = [number, number, number]
const toLinear = (c: number) => (c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4)
const toGamma = (c: number) => (c <= 0.0031308 ? 12.92 * c : 1.055 * c ** (1 / 2.4) - 0.055)

export function toOklab(hex: string): Lab {
  const n = parseInt(hex.slice(1), 16)
  const [r, g, b] = [(n >> 16) & 255, (n >> 8) & 255, n & 255].map((x) => toLinear(x / 255))
  const l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
  const m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
  const s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
  return [0.2104542553 * l + 0.793617785 * m - 0.0040720468 * s, 1.9779984951 * l - 2.428592205 * m + 0.4505937099 * s, 0.0259040371 * l + 0.7827717662 * m - 0.808675766 * s]
}

/** Oklab back to "r,g,b" (0..255) for canvas gradients. */
export function fromOklab([L, A, B]: Lab): [number, number, number] {
  const l = (L + 0.3963377774 * A + 0.2158037573 * B) ** 3
  const m = (L - 0.1055613458 * A - 0.0638541728 * B) ** 3
  const s = (L - 0.0894841775 * A - 1.291485548 * B) ** 3
  const rgb = [4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s, -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s, -0.0041960863 * l - 0.7034186147 * m + 1.707614701 * s]
  return rgb.map((c) => Math.round(255 * Math.min(1, Math.max(0, toGamma(c))))) as [number, number, number]
}
