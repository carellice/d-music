import { useMemo, useState } from 'react'
import { AnimatePresence, motion } from 'framer-motion'
import { accents, alpha, Palette } from '../lib/colors.ts'
import { addToPlaylist, albumByKey, moveToBooks, musicTabs, open, set, useStore, type MusicTab } from '../lib/store.ts'
import { currentTrack, playSongs, usePlayer } from '../lib/player.ts'
import { formatTime } from '../../../shared/format.ts'
import { isAlbum, playlistsOf, type Album, type Track } from '../../../shared/library.ts'
import { Artwork } from '../components/Artwork.tsx'
import { Appear, Bouncy, Chip, EmptyState, EqBars, Gap, Icon, Loading, SearchField, type IconName } from '../components/ui.tsx'
import { NameField, openTrackMenu, SwipeToPlayNext } from './Queue.tsx'
import { enterDefault, spring } from '../components/motion.ts'
import { AlbumDetail } from './AlbumDetail.tsx'
import { UploadButtons } from './Upload.tsx'

/** LazyColumn contentPadding bottom: room for the mini player. */
export const listBottom = 150

/** AnimatedContent(openAlbum): the album slides in from the right, the list shrinks away (Screens.kt MusicScreen). */
export function MusicScreen() {
  const key = useStore((s) => s.openAlbum)
  const lib = useStore((s) => s.library)
  const lists = useStore((s) => s.prefs.playlists)
  // A playlist is built again on every read: look it up only when what it comes from changes.
  const album = useMemo(() => albumByKey(key), [key, lib, lists])
  return (
    <div className="fill" style={{ overflow: 'clip' }}>
      <AnimatePresence initial={false} custom={key != null}>
        <motion.div
          key={album?.key ?? 'home'}
          className="fill"
          custom={key != null}
          variants={{
            enter: (opening: boolean) => (opening ? { x: '33.3%', opacity: 0 } : { scale: 0.94, opacity: 0 }),
            center: { x: 0, scale: 1, opacity: 1, transition: enterDefault },
            exit: (opening: boolean) => (opening ? { scale: 0.94, opacity: 0, transition: enterDefault } : { x: '33.3%', opacity: 0, transition: enterDefault }),
          }}
          initial="enter"
          animate="center"
          exit="exit"
        >
          {album ? <AlbumDetail album={album} book={false} /> : <MusicHome />}
        </motion.div>
      </AnimatePresence>
    </div>
  )
}

/** rememberSaveable: the search survives opening an album. */
let savedQuery = ''

function MusicHome() {
  const [a] = accents('music')
  const lib = useStore((s) => s.library)
  const prefs = useStore((s) => s.prefs)
  const tab = useStore((s) => s.musicTab)
  const loaded = useStore((s) => s.loaded)
  const scanning = useStore((s) => s.scanning)
  const [query, setQueryState] = useState(savedQuery)
  const setQuery = (q: string) => {
    savedQuery = q
    setQueryState(q)
  }
  const q = query.trim().toLowerCase()
  const songs = useMemo(() => (q ? lib.songs.filter((t) => [t.title, t.artist, t.album].some((s) => s.toLowerCase().includes(q))) : lib.songs), [lib, q])
  const playlists = useMemo(() => playlistsOf(prefs.playlists, lib.byId), [prefs.playlists, lib])
  const groups = useMemo(() => {
    const all = tab === 'artists' ? lib.artists : tab === 'albums' ? lib.albums : tab === 'folders' ? lib.folders : tab === 'playlists' ? playlists : []
    return q ? all.filter((g) => g.title.toLowerCase().includes(q) || g.artist.toLowerCase().includes(q)) : all
  }, [lib, playlists, tab, q])
  const playingId = usePlayer((p) => currentTrack(p)?.id)
  const isPlaying = usePlayer((p) => p.isPlaying)
  if (!loaded || (scanning && lib.songs.length === 0 && lib.books.length === 0)) return <Loading />
  if (lib.songs.length === 0) {
    return (
      <EmptyState icon="library_music" title="Nessun brano trovato" text="Copia la tua musica nella tua cartella del server, oppure caricala da qui: D Music la trova da sola.">
        <UploadButtons only="music" />
      </EmptyState>
    )
  }
  const tabLabel = musicTabs.find(([t]) => t === tab)![1]
  return (
    <div className="fill scroll" style={{ paddingBottom: listBottom }}>
      <div style={{ padding: '22px 20px 0' }}>
        <div className="t-hero">La tua musica</div>
        <div className="t-body">{lib.songs.length} brani · {lib.artists.length} artisti · {lib.albums.length} album</div>
        <Gap h={16} />
        <SearchField value={query} hint={`Cerca in ${tabLabel.toLowerCase()}`} onChange={setQuery} />
      </div>
      <div className="hscroll" style={{ display: 'flex', gap: 8, padding: '16px 20px' }}>
        {musicTabs.map(([t, label]) => <Chip key={t} text={label} active={t === tab} color={a} onClick={() => set({ musicTab: t })} />)}
        <div style={{ width: 12, flexShrink: 0 }} />
      </div>
      {tab === 'songs' ? (
        <>
          <div className="row" style={{ padding: '0 20px 8px' }}>
            <div className="grow">
              <div className="t-label">BRANI</div>
              <div className="t-small">Scorri a destra: riproduci dopo · Tieni premuto: playlist e coda</div>
            </div>
            <Gap w={10} />
            <Chip text="Casuale" active color={a} onClick={() => { if (songs.length) playSongs(songs, Math.floor(Math.random() * songs.length), true) }} />
          </div>
          {songs.map((t, i) => (
            <SongRow key={t.id} track={t} index={i} current={t.id === playingId} playing={isPlaying} accent={a} onClick={() => playSongs(songs, i)} />
          ))}
        </>
      ) : (
        <>
          {tab === 'playlists' && <NewPlaylistRow accent={a} />}
          {groups.map((g, i) => <GroupRow key={g.key} group={g} index={i} tab={tab} />)}
          {groups.length === 0 && tab !== 'playlists' && <div className="t-body" style={{ padding: 20 }}>Niente da mostrare</div>}
        </>
      )}
    </div>
  )
}

const tabIcon: Partial<Record<MusicTab, IconName>> = { artists: 'person', folders: 'folder', playlists: 'queue_music' }

/** A row of artist, album, folder or playlist. */
function GroupRow({ group: g, index, tab }: { group: Album; index: number; tab: MusicTab }) {
  const icon = tabIcon[tab]
  return (
    <Appear index={index} className="lazy-row" style={{ padding: '0 10px' }}>
      <Bouncy onLongPress={isAlbum(g) ? () => moveToBooks(g) : undefined} onClick={() => open({ openAlbum: g.key })} className="row" style={{ padding: '8px 10px', borderRadius: 16 }}>
        <div className="center" style={{ position: 'relative', flexShrink: 0 }}>
          <Artwork track={g.tracks[0]} seed={g.title} radius={tab === 'artists' ? 28 : 14} style={{ width: 56, height: 56 }} />
          {icon && g.tracks.length === 0 && <div className="center fill"><Icon name={icon} color="#fff" /></div>}
        </div>
        <Gap w={14} />
        <div className="grow">
          <div className="t-name ellipsis">{g.title}</div>
          <div className="t-body ellipsis">{tab === 'albums' ? `${g.artist} · ${g.tracks.length} brani` : g.artist}</div>
        </div>
        {icon && <Icon name={icon} size={18} color={Palette.muted} />}
      </Bouncy>
    </Appear>
  )
}

function NewPlaylistRow({ accent }: { accent: string }) {
  const [name, setName] = useState('')
  const create = () => { if (addToPlaylist(name, null)) setName('') }
  return (
    <div className="row" style={{ padding: '0 20px 10px', gap: 10 }}>
      <NameField value={name} hint="Nome della nuova playlist" onChange={setName} onDone={create} />
      <Chip text="Crea" active={name.trim() !== ''} color={accent} onClick={create} />
    </div>
  )
}

function SongRow({ track: t, index, current, playing, accent, onClick }: { track: Track; index: number; current: boolean; playing: boolean; accent: string; onClick: () => void }) {
  return (
    <Appear index={index} className="lazy-row">
      <SwipeToPlayNext track={t} accent={accent}>
        <div style={{ padding: '0 10px' }}>
          <motion.div initial={false} animate={{ backgroundColor: current ? alpha(accent, 0.13) : alpha(accent, 0) }} transition={spring()} style={{ borderRadius: 16 }}>
            <Bouncy onClick={onClick} onLongPress={() => openTrackMenu(t)} className="row" style={{ padding: '8px 10px' }}>
              <Artwork track={t} seed={t.album} radius={12} style={{ width: 50, height: 50 }} />
              <Gap w={14} />
              <div className="grow">
                <div className="t-name ellipsis" style={{ color: current ? accent : Palette.text }}>{t.title}</div>
                <div className="t-body ellipsis">{t.artist}</div>
              </div>
              <Gap w={10} />
              {current ? <EqBars playing={playing} color={accent} /> : <div className="t-small">{formatTime(t.durationMs)}</div>}
            </Bouncy>
          </motion.div>
        </div>
      </SwipeToPlayNext>
    </Appear>
  )
}
