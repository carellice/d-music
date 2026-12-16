import { useEffect, useRef, useState } from 'react'
import { AnimatePresence, motion } from 'framer-motion'
import { alpha, Palette, type Section } from '../lib/colors.ts'
import { open, set, useStore } from '../lib/store.ts'
import { Logo } from '../components/Logo.tsx'
import { Bouncy, Gap, Icon, IconBtn } from '../components/ui.tsx'
import { enterDefault, spring } from '../components/motion.ts'

/** Top bar: logo, name, the info button with a dot when there's an update (Screens.kt Header). */
export function Header() {
  const update = useStore((s) => s.update)
  return (
    <div className="row" style={{ padding: '8px 10px 10px 20px' }}>
      <Logo progress={1} size={30} />
      <Gap w={10} />
      <div className="t-title">D Music</div>
      <div className="grow" />
      <div style={{ position: 'relative' }}>
        <IconBtn icon="tune" label="Info e aggiornamenti" onClick={() => open({ infoOpen: true })} />
        {update && <div style={{ position: 'absolute', top: 8, right: 8, width: 9, height: 9, borderRadius: '50%', background: Palette.amber, pointerEvents: 'none' }} />}
      </div>
    </div>
  )
}

export function UpdateBanner() {
  const version = useStore((s) => s.update)
  return (
    <AnimatePresence initial={false}>
      {version && (
        <motion.div
          initial={{ height: 0, opacity: 0 }}
          animate={{ height: 'auto', opacity: 1, transition: enterDefault }}
          exit={{ height: 0, opacity: 0, transition: enterDefault }}
          style={{ overflow: 'hidden' }}
        >
          <div style={{ padding: '0 20px 12px' }}>
            <div style={{ borderRadius: 18, background: `linear-gradient(90deg, ${alpha(Palette.amber, 0.25)}, ${alpha(Palette.coral, 0.2)})` }}>
              <Bouncy onClick={() => open({ infoOpen: true })} className="row" style={{ padding: '12px 16px' }}>
                <Icon name="download" color={Palette.amber} />
                <Gap w={12} />
                <div className="t-name grow">È uscita la versione {version}</div>
                <div className="t-label" style={{ color: Palette.amber }}>AGGIORNA</div>
              </Bouncy>
            </div>
          </div>
        </motion.div>
      )}
    </AnimatePresence>
  )
}

/** The pill that slides between Musica and Audiolibri (Screens.kt SectionSwitch). */
export function SectionSwitch({ a, b }: { a: string; b: string }) {
  const section = useStore((s) => s.section)
  const box = useRef<HTMLDivElement>(null)
  const [half, setHalf] = useState(0)
  useEffect(() => {
    const el = box.current!
    const ro = new ResizeObserver(() => setHalf(el.clientWidth / 2))
    ro.observe(el)
    return () => ro.disconnect()
  }, [])
  const tabs: [Section, 'graphic_eq' | 'auto_stories', string][] = [['music', 'graphic_eq', 'Musica'], ['books', 'auto_stories', 'Audiolibri']]
  return (
    <div style={{ padding: '0 20px' }}>
      <div style={{ height: 54, borderRadius: 999, background: alpha(Palette.panel, 0.75), border: `1px solid ${Palette.line}`, padding: 5 }}>
        <div ref={box} style={{ position: 'relative', height: '100%' }}>
          <motion.div
            initial={false}
            animate={{ x: section === 'music' ? 0 : half }}
            transition={spring(0.72, 380)}
            style={{ position: 'absolute', top: 0, bottom: 0, width: half, borderRadius: 999, background: `linear-gradient(90deg, ${a}, ${b})` }}
          />
          <div className="row" style={{ position: 'absolute', inset: 0 }}>
            {tabs.map(([s, icon, label]) => {
              const on = section === s
              return (
                <Bouncy key={s} onClick={() => set({ section: s })} className="row grow" style={{ height: '100%', justifyContent: 'center', borderRadius: 999 }}>
                  <motion.div className="row" initial={false} animate={{ color: on ? '#FFFFFF' : Palette.muted }} transition={spring()}>
                    <Icon name={icon} size={20} />
                    <Gap w={8} />
                    <div className="t-name" style={{ color: 'inherit', fontWeight: 700 }}>{label}</div>
                  </motion.div>
                </Bouncy>
              )
            })}
          </div>
        </div>
      </div>
    </div>
  )
}
