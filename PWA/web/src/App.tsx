import { useEffect, useRef, type ReactNode } from 'react'
import { AnimatePresence, motion } from 'framer-motion'
import { api, authEvents } from './lib/api.ts'
import { currentUser, getStore, refresh, set, setUser, useStore } from './lib/store.ts'
import { restoreQueue, stopAll, usePlayer } from './lib/player.ts'
import { registerServiceWorker } from './lib/update.ts'
import { Aurora } from './components/Aurora.tsx'
import { Toast } from './components/ui.tsx'
import { ease, enterDefault, spring, Stiffness, tween } from './components/motion.ts'
import { BottomNav } from './screens/Chrome.tsx'
import { MusicScreen } from './screens/Music.tsx'
import { BooksScreen } from './screens/Books.tsx'
import { MiniPlayer } from './screens/MiniPlayer.tsx'
import { FullPlayer } from './screens/FullPlayer.tsx'
import { InfoScreen } from './screens/Info.tsx'
import { QueueSheet, TrackMenu } from './screens/Queue.tsx'
import { Intro } from './screens/Intro.tsx'
import { Login } from './screens/Login.tsx'

registerServiceWorker(() => getStore().version)

// Manifest shortcut "Audiolibri": /?route=books
if (new URLSearchParams(location.search).get('route') === 'books') {
  set({ section: 'books' })
  history.replaceState(null, '', '/')
}

/** MainActivity Root: the opening over the app, or over the login when nobody is logged in. */
export function App() {
  const session = useStore((s) => s.session)
  const splashDone = useStore((s) => s.splashDone)
  useEffect(() => {
    // Who is logged in; without connection the last account opens with what it saw last time.
    api<{ loggedIn: boolean; username: string | null; version: string; invite: boolean }>('/api/session')
      .then((s) => {
        set({ invite: s.invite, version: s.version })
        if (s.loggedIn && s.username) {
          setUser(s.username, s.version)
          void refresh()
        } else set({ session: null })
      })
      .catch(() => {
        const user = currentUser()
        if (user) setUser(user, getStore().version)
        else set({ session: null })
      })
    const logout = () => {
      stopAll()
      set({ session: null })
    }
    authEvents.addEventListener('logout', logout)
    return () => {
      authEvents.removeEventListener('logout', logout)
    }
  }, [])
  return (
    <div className="app">
      {session === null ? <Login /> : session ? <Main /> : null}
      {!splashDone && <Intro onDone={() => set({ splashDone: true })} />}
    </div>
  )
}

function Main() {
  const section = useStore((s) => s.section)
  const playerOpen = useStore((s) => s.playerOpen)
  const infoOpen = useStore((s) => s.infoOpen)
  const queueOpen = useStore((s) => s.queueOpen && s.playerOpen)
  const menuOpen = useStore((s) => s.trackMenu != null)
  const toast = useStore((s) => s.toast)
  const loaded = useStore((s) => s.loaded)
  const hasTrack = usePlayer((p) => p.items.length > 0)
  // Info is the third tab of the bar: it stays over the section, which is still the one it was opened from.
  const page = infoOpen ? 2 : section === 'music' ? 0 : 1
  const last = useRef({ page, dir: 0 })
  if (last.current.page !== page) last.current = { page, dir: page > last.current.page ? 1 : -1 }
  const { dir } = last.current
  useEffect(() => {
    if (!toast) return
    const id = setTimeout(() => set({ toast: null }), 2200)
    return () => clearTimeout(id)
  }, [toast])
  useEffect(() => { if (loaded) restoreQueue() }, [loaded])
  return (
    <div className="fill">
      <Aurora />
      <div className="fill" style={{ overflow: 'clip' }}>
        <AnimatePresence initial={false} custom={dir}>
          <motion.div
            key={page}
            className="fill"
            custom={dir}
            variants={{
              enter: (d: number) => ({ x: `${d * 8}%`, opacity: 0 }),
              center: { x: 0, opacity: 1, transition: { x: tween(460, ease.reveal), opacity: tween(300) } },
              exit: { opacity: 0, transition: tween(160) },
            }}
            initial="enter"
            animate="center"
            exit="exit"
          >
            {page === 0 ? <MusicScreen /> : page === 1 ? <BooksScreen /> : <InfoScreen />}
          </motion.div>
        </AnimatePresence>
      </div>
      <div className="layer" style={{ display: 'flex', flexDirection: 'column', justifyContent: 'flex-end' }}>
        <div className="nav-pad" style={{ pointerEvents: 'none', paddingTop: 24, background: 'linear-gradient(180deg, transparent, #050505e6 50%, #050505)' }}>
          <div style={{ pointerEvents: 'auto' }}>
            <AnimatePresence>
              {hasTrack && !playerOpen && (
                <motion.div
                  key="mini"
                  initial={{ y: '100%', opacity: 0 }}
                  animate={{ y: 0, opacity: 1, transition: { y: spring(0.7, Stiffness.Low), opacity: enterDefault } }}
                  exit={{ y: '100%', opacity: 0, transition: enterDefault }}
                >
                  <MiniPlayer />
                </motion.div>
              )}
            </AnimatePresence>
            <BottomNav page={page} />
          </div>
        </div>
      </div>
      <AnimatePresence>
        {playerOpen && (
          <motion.div
            key="player"
            className="fill"
            initial={{ y: '100%', opacity: 0 }}
            animate={{ y: 0, opacity: 1, transition: { y: tween(520, ease.reveal), opacity: enterDefault } }}
            exit={{ y: '100%', opacity: 0, transition: { y: tween(320), opacity: tween(320) } }}
          >
            <FullPlayer />
          </motion.div>
        )}
      </AnimatePresence>
      <Sheet on={queueOpen}><QueueSheet /></Sheet>
      <Sheet on={menuOpen}><TrackMenu /></Sheet>
      {/* Above the bar and the mini player; in the open player, above the controls at the bottom. */}
      <Toast text={toast} bottom={hasTrack ? 180 : 104} />
    </div>
  )
}

/** A sheet that rises from the bottom. */
function Sheet({ on, children }: { on: boolean; children: ReactNode }) {
  return (
    <AnimatePresence>
      {on && (
        <motion.div
          key="sheet"
          className="fill"
          initial={{ y: '33.3%', opacity: 0 }}
          animate={{ y: 0, opacity: 1, transition: enterDefault }}
          exit={{ y: '33.3%', opacity: 0, transition: enterDefault }}
        >
          {children}
        </motion.div>
      )}
    </AnimatePresence>
  )
}
