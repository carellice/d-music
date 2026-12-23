import { useRef } from 'react'
import { AnimatePresence, motion } from 'framer-motion'
import { DF } from '../lib/colors.ts'
import { open } from '../lib/store.ts'
import { currentTrack, next, skip, toggle, usePlayer } from '../lib/player.ts'
import { Artwork } from '../components/Artwork.tsx'
import { Bouncy, Gap, IconBtn, Marquee, PlayButton } from '../components/ui.tsx'
import { enterDefault, PX } from '../components/motion.ts'

/** The floating bar at the bottom: cover, title, play and next (Screens.kt MiniPlayer). Drag up opens the player. */
export function MiniPlayer() {
  const t = usePlayer((p) => currentTrack(p))
  const isBook = usePlayer((p) => p.isBook)
  const isPlaying = usePlayer((p) => p.isPlaying)
  const frac = usePlayer((p) => (p.duration > 0 ? p.position / p.duration : 0))
  const startY = useRef<number | null>(null)
  if (!t) return null
  return (
    <div style={{ padding: '0 20px' }}>
      <div
        className="card"
        style={{ position: 'relative', height: 70, borderRadius: 22, overflow: 'hidden', touchAction: 'none' }}
        onPointerDown={(e) => { startY.current = e.clientY }}
        onPointerMove={(e) => {
          // detectVerticalDragGestures: a drag upwards opens the player.
          if (startY.current != null && e.clientY - startY.current < -12 * PX - 8) {
            startY.current = null
            open({ playerOpen: true })
          }
        }}
        onPointerUp={() => { startY.current = null }}
      >
        <Bouncy press={0.97} onClick={() => open({ playerOpen: true })} className="row" style={{ height: '100%', padding: '0 8px 0 10px' }}>
          <Artwork track={t} seed={t.album} radius={14} style={{ width: 48, height: 48 }} />
          <Gap w={12} />
          <div className="grow" style={{ position: 'relative', height: 40, overflow: 'hidden' }}>
            <AnimatePresence initial={false}>
              <motion.div
                key={t.id}
                className="fill column"
                style={{ justifyContent: 'center' }}
                initial={{ y: '100%', opacity: 0 }}
                animate={{ y: 0, opacity: 1, transition: enterDefault }}
                exit={{ y: '-100%', opacity: 0, transition: enterDefault }}
              >
                <Marquee className="t-title-m">{t.title}</Marquee>
                <div className="t-body-s ellipsis">{isBook ? t.album : t.artist}</div>
              </motion.div>
            </AnimatePresence>
          </div>
          {isBook && <IconBtn icon="replay_30" label="Indietro 30 secondi" size={42} onClick={() => skip(-30000)} />}
          <PlayButton playing={isPlaying} size={44} onClick={toggle} />
          {isBook ? <IconBtn icon="forward_30" label="Avanti 30 secondi" size={42} onClick={() => skip(30000)} />
            : <IconBtn icon="skip_next" label="Successivo" size={44} onClick={next} />}
        </Bouncy>
        <div style={{ position: 'absolute', left: 22, bottom: 0, height: 2, width: `calc((100% - 44px) * ${Math.min(Math.max(frac, 0), 1)})`, borderRadius: 2, background: DF.primary }} />
      </div>
    </div>
  )
}
