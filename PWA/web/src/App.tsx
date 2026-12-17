import { useEffect, useRef, useState, type ReactNode } from 'react'
import { AnimatePresence, motion } from 'framer-motion'
import { accents } from './lib/colors.ts'
import { api, authEvents } from './lib/api.ts'
import { currentUser, getStore, refresh, set, setUser, useStore } from './lib/store.ts'
import { restoreQueue, stopAll, usePlayer } from './lib/player.ts'
import { registerServiceWorker } from './lib/update.ts'
import { Aurora } from './components/Aurora.tsx'
import { Toast } from './components/ui.tsx'
import { enterDefault, spring, Stiffness, tween } from './components/motion.ts'
import { Header, SectionSwitch, UpdateBanner } from './screens/Chrome.tsx'
import { MusicScreen } from './screens/Music.tsx'
import { BooksScreen } from './screens/Books.tsx'
import { MiniPlayer } from './screens/MiniPlayer.tsx'
import { FullPlayer } from './screens/FullPlayer.tsx'
import { InfoSheet } from './screens/InfoSheet.tsx'
import { QueueSheet, TrackMenu } from './screens/Queue.tsx'
import { Intro } from './screens/Intro.tsx'
import { Login } from './screens/Login.tsx'

registerServiceWorker(() => getStore().version)

// Manifest shortcut "Audiolibri": /?route=books
if (new URLSearchParams(location.search).get('route') === 'books') {
  set({ section: 'books' })
  history.replaceState(null, '', '/')
}

/** MainActivity Root: the intro for 1.5 s over the app, or over the login when nobody is logged in. */
export function App() {
  const session = useStore((s) => s.session)
  const [intro, setIntro] = useState(true)
  useEffect(() => {
    const id = setTimeout(() => setIntro(false), 1500)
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
      clearTimeout(id)
      authEvents.removeEventListener('logout', logout)
    }
  }, [])
  return (
    <div className="app">
      {session === null ? <Login /> : session ? <Main /> : null}
      <AnimatePresence>
        {intro && (
          <motion.div
            key="intro"
            className="fill"
            style={{ zIndex: 100 }}
            exit={{ opacity: 0, scale: 1.15, transition: { opacity: tween(500), scale: enterDefault } }}
          >
            <Intro />
          </motion.div>
        )}
      </AnimatePresence>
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
  const [a, b] = accents(section)
  // AnimatedContent(section): the direction follows the order of the tabs.
  const prev = useRef(section)
  const dir = section === prev.current ? 0 : section === 'books' ? 1 : -1
  useEffect(() => { prev.current = section }, [section])
  useEffect(() => {
    if (!toast) return
    const id = setTimeout(() => set({ toast: null }), 2200)
    return () => clearTimeout(id)
  }, [toast])
  useEffect(() => { if (loaded) restoreQueue() }, [loaded])
  return (
    <div className="fill">
      <Aurora a={a} b={b} />
      <div className="fill column status-pad">
        <Header />
        <UpdateBanner />
        <SectionSwitch a={a} b={b} />
        <div style={{ position: 'relative', flex: 1, minHeight: 0, overflow: 'clip' }}>
          <AnimatePresence initial={false} custom={dir}>
            <motion.div
              key={section}
              className="fill"
              custom={dir}
              variants={{
                enter: (d: number) => ({ x: `${d * 50}%`, opacity: 0 }),
                center: { x: 0, opacity: 1, transition: { x: spring(0.85, Stiffness.Low), opacity: tween(350) } },
                exit: (d: number) => ({ x: `${(-d * 100) / 3}%`, opacity: 0, transition: { x: tween(300), opacity: tween(200) } }),
              }}
              initial="enter"
              animate="center"
              exit="exit"
            >
              {section === 'music' ? <MusicScreen /> : <BooksScreen />}
            </motion.div>
          </AnimatePresence>
        </div>
      </div>
      <div className="layer" style={{ display: 'flex', flexDirection: 'column', justifyContent: 'flex-end' }}>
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
      </div>
      <AnimatePresence>
        {playerOpen && (
          <motion.div
            key="player"
            className="fill"
            initial={{ y: '100%', opacity: 0 }}
            animate={{ y: 0, opacity: 1, transition: { y: spring(0.82, Stiffness.Low), opacity: enterDefault } }}
            exit={{ y: '100%', opacity: 0, transition: { y: tween(320), opacity: tween(320) } }}
          >
            <FullPlayer />
          </motion.div>
        )}
      </AnimatePresence>
      <AnimatePresence>
        {infoOpen && (
          <motion.div
            key="info"
            className="fill"
            initial={{ y: '33.3%', opacity: 0 }}
            animate={{ y: 0, opacity: 1, transition: enterDefault }}
            exit={{ y: '33.3%', opacity: 0, transition: enterDefault }}
          >
            <InfoSheet />
          </motion.div>
        )}
      </AnimatePresence>
      <Sheet on={queueOpen}><QueueSheet /></Sheet>
      <Sheet on={menuOpen}><TrackMenu /></Sheet>
      <Toast text={toast} />
    </div>
  )
}

/** A sheet that rises from the bottom, like the Info sheet. */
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
