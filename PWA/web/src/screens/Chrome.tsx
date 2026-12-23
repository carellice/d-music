import { useRef } from 'react'
import { AnimatePresence, motion } from 'framer-motion'
import { DF } from '../lib/colors.ts'
import { goTo, open, useStore } from '../lib/store.ts'
import { Logo } from '../components/Logo.tsx'
import { Gap, Icon, Bouncy, type IconName } from '../components/ui.tsx'
import { ease, enterDefault, spring, tween } from '../components/motion.ts'

/** Top of the first pages: logo, name, and the golden band when an update is out (Screens.kt Header). */
export function Header() {
  return (
    <>
      <div className="row" style={{ padding: '14px 20px 18px', gap: 8 }}>
        <Logo progress={1} size={28} />
        <div className="t-title-l">D Music</div>
      </div>
      <UpdateBanner />
    </>
  )
}

function UpdateBanner() {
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
          <div style={{ padding: '0 20px 18px' }}>
            <Bouncy press={0.97} onClick={() => open({ infoOpen: true })} className="row banner" style={{ padding: '14px 18px' }}>
              <Icon name="download" />
              <Gap w={12} />
              <div className="t-title-m grow">È uscita la versione {version}</div>
              <div className="t-label-l">Aggiorna</div>
            </Bouncy>
          </div>
        </motion.div>
      )}
    </AnimatePresence>
  )
}

const tabs: [IconName, string][] = [['graphic_eq', 'Musica'], ['auto_stories', 'Audiolibri'], ['info', 'Info']]

/** Floating bar with the «liquid» indicator: the edge it moves towards arrives first, the other follows (Screens.kt BottomNav). */
export function BottomNav({ page }: { page: number }) {
  const update = useStore((s) => s.update)
  const last = useRef({ page, forward: true })
  if (last.current.page !== page) last.current = { page, forward: page > last.current.page }
  const { forward } = last.current
  const fast = tween(260, ease.reveal)
  const slow = tween(620, ease.reveal)
  const part = 100 / tabs.length
  return (
    <nav style={{ padding: '12px 20px' }}>
      <div style={{ height: 68, padding: 5, borderRadius: 28, background: 'linear-gradient(180deg, var(--surface-high), var(--bg-elevated))', border: '1px solid var(--line)' }}>
        <div role="tablist" className="row" style={{ position: 'relative', height: '100%' }}>
          <motion.div
            initial={false}
            animate={{ left: `${part * page}%`, right: `${100 - part * (page + 1)}%` }}
            transition={{ left: forward ? slow : fast, right: forward ? fast : slow }}
            style={{ position: 'absolute', top: 0, bottom: 0, borderRadius: 22, background: `linear-gradient(135deg, ${DF.primary}, color-mix(in srgb, ${DF.primary} 65%, ${DF.primaryStrong}))` }}
          />
          {tabs.map(([icon, label], i) => {
            const on = i === page
            return (
              <button
                key={label}
                role="tab"
                aria-selected={on}
                onClick={() => (i < 2 ? goTo(i === 0 ? 'music' : 'books') : on || open({ infoOpen: true }))}
                className="column center"
                style={{ position: 'relative', flex: 1, height: '100%', gap: 2, border: 0, background: 'none', borderRadius: 22, cursor: 'pointer', color: on ? DF.onPrimary : DF.muted, transition: 'color 260ms' }}
              >
                <motion.div key={String(on)} initial={on ? { scale: 0.6, rotate: -14 } : false} animate={{ scale: 1, rotate: 0 }} transition={spring(0.35, 500)} style={{ position: 'relative' }}>
                  <Icon name={icon} />
                  {i === 2 && update && <div style={{ position: 'absolute', top: 0, right: 0, width: 8, height: 8, borderRadius: '50%', background: DF.error }} />}
                </motion.div>
                <div className="t-label-s">{label}</div>
              </button>
            )
          })}
        </div>
      </div>
    </nav>
  )
}
