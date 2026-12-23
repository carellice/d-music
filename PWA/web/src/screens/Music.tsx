import { useMemo, useState } from 'react'
import { AnimatePresence, motion } from 'framer-motion'
import { alpha, DF } from '../lib/colors.ts'
import { albumByKey, moveToBooks, musicTabs, open, set, useStore, type MusicTab } from '../lib/store.ts'
import { currentTrack, playSongs, usePlayer } from '../lib/player.ts'
import { formatTime } from '../../../shared/format.ts'
import { isAlbum, playlistsOf, type Album, type Track } from '../../../shared/library.ts'
import { Artwork } from '../components/Artwork.tsx'
import { AnimatedHeadline, Appear, Bouncy, Chip, EmptyState, EqBars, Field, Gap, GoldButton, Icon, Loading, SectionHeader, type IconName } from '../components/ui.tsx'
import { NewPlaylistRow, openTrackMenu, SwipeToPlayNext } from './Queue.tsx'
import { ease, tween } from '../components/motion.ts'
import { Header } from './Chrome.tsx'
import { AlbumDetail } from './AlbumDetail.tsx'
import { UploadButtons } from './Upload.tsx'

/** LazyColumn contentPadding bottom: room for the bar and the mini player. */
export const listBottom = 230

/** AnimatedContent(openAlbum): the album rises a little, the list comes back from behind (Screens.kt MusicScreen). */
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
            enter: (opening: boolean) => (opening ? { y: '7%', opacity: 0 } : { scale: 0.97, opacity: 0 }),
            center: { y: 0, scale: 1, opacity: 1, transition: { y: tween(520, ease.reveal), scale: tween(460, ease.reveal), opacity: tween(360) } },
            exit: (opening: boolean) => (opening ? { opacity: 0, transition: tween(200) } : { y: '7%', opacity: 0, transition: tween(300) }),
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
  if (!loaded || (scanning && lib.songs.length === 0 && lib.books.length === 0)) return <div className="fill status-pad"><Header /><Loading /></div>
  if (lib.songs.length === 0) {
    return (
      <div className="fill column status-pad scroll">
      <Header />
      <EmptyState icon="library_music" title="Nessun brano trovato" text="Copia la tua musica nella tua cartella del server, oppure caricala da qui: D Music la trova da sola.">
        <UploadButtons only="music" />
      </EmptyState>
      </div>
    )
  }
  const tabLabel = musicTabs.find(([t]) => t === tab)![1]
  return (
    <div className="fill column status-pad">
    <div className="scroll grow" style={{ paddingBottom: listBottom }}>
      <Header />
      <div style={{ padding: '0 20px' }}>
        <AnimatedHeadline text="La tua musica" gold="musica" />
        <Gap h={8} />
        <div className="t-body-m">{lib.songs.length} brani · {lib.artists.length} artisti · {lib.albums.length} album</div>
        <Gap h={18} />
        <Field icon="search" value={query} placeholder={`Cerca in ${tabLabel.toLowerCase()}`} onChange={setQuery} />
      </div>
      <div className="hscroll" style={{ display: 'flex', gap: 8, padding: '16px 20px' }}>
        {musicTabs.map(([t, label]) => <Chip key={t} text={label} icon={tabIcon[t]} active={t === tab} onClick={() => set({ musicTab: t })} />)}
        <div style={{ width: 12, flexShrink: 0 }} />
      </div>
      {tab === 'songs' ? (
        <>
          <div style={{ padding: '6px 20px 12px' }}>
            <SectionHeader title="Brani" subtitle="Scorri a destra per riprodurre dopo, tieni premuto per playlist e coda">
              <GoldButton text="Casuale" icon="shuffle" dense onClick={() => { if (songs.length) playSongs(songs, Math.floor(Math.random() * songs.length), true) }} />
            </SectionHeader>
          </div>
          {songs.map((t, i) => (
            <SongRow key={t.id} track={t} index={i} current={t.id === playingId} playing={isPlaying} onClick={() => playSongs(songs, i)} />
          ))}
        </>
      ) : (
        <>
          {tab === 'playlists' && <div style={{ padding: '0 20px 12px' }}><NewPlaylistRow hint="Nome della nuova playlist" track={null} /></div>}
          {groups.map((g, i) => <GroupRow key={g.key} group={g} index={i} tab={tab} />)}
                  </>
      )}
      {(tab === 'songs' ? songs : groups).length === 0 && tab !== 'playlists' && <div className="t-body-m" style={{ padding: 20 }}>Niente da mostrare</div>}
    </div>
    </div>
  )
}

const tabIcon: Record<MusicTab, IconName> = { songs: 'music_note', artists: 'person', albums: 'album', folders: 'folder', playlists: 'queue_music' }

/** A row of artist, album, folder or playlist. */
function GroupRow({ group: g, index, tab }: { group: Album; index: number; tab: MusicTab }) {
  return (
    <Appear index={index} className="lazy-row" style={{ padding: '5px 20px' }}>
      <Bouncy press={0.97} onLongPress={isAlbum(g) ? () => moveToBooks(g) : undefined} onClick={() => open({ openAlbum: g.key })} className="row card" style={{ padding: 10, borderRadius: 20 }}>
        {g.tracks.length === 0
          ? <div className="center" style={{ width: 56, height: 56, borderRadius: 15, background: 'var(--surface-higher)', flexShrink: 0 }}><Icon name={tabIcon[tab]} color={DF.muted} /></div>
          : <Artwork track={g.tracks[0]} seed={g.title} radius={tab === 'artists' ? '50%' : 15} style={{ width: 56, height: 56 }} />}
        <Gap w={14} />
        <div className="grow">
          <div className="t-title-m ellipsis">{g.title}</div>
          <div className="t-body-m ellipsis">{tab === 'albums' ? `${g.artist} · ${g.tracks.length} brani` : g.artist}</div>
        </div>
        <Icon name="keyboard_arrow_right" color={DF.muted} />
      </Bouncy>
    </Appear>
  )
}

function SongRow({ track: t, index, current, playing, onClick }: { track: Track; index: number; current: boolean; playing: boolean; onClick: () => void }) {
  return (
    <Appear index={index} className="lazy-row">
      <SwipeToPlayNext track={t}>
        <div style={{ padding: '0 10px' }}>
          <Bouncy press={0.97} onClick={onClick} onLongPress={() => openTrackMenu(t)} className="row" style={{ padding: '8px 10px', borderRadius: 18, background: current ? alpha(DF.primary, 0.14) : 'transparent', transition: 'background-color 260ms' }}>
            <Artwork track={t} seed={t.album} radius={14} style={{ width: 50, height: 50 }} />
            <Gap w={14} />
            <div className="grow">
              <div className="t-title-m ellipsis" style={{ color: current ? DF.primary : DF.text }}>{t.title}</div>
              <div className="t-body-m ellipsis">{t.artist}</div>
            </div>
            <Gap w={10} />
            {current ? <EqBars playing={playing} color={DF.primary} /> : <div className="t-body-s">{formatTime(t.durationMs)}</div>}
          </Bouncy>
        </div>
      </SwipeToPlayNext>
    </Appear>
  )
}
