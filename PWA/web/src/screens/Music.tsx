import { useMemo, useState } from 'react'
import { AnimatePresence, motion } from 'framer-motion'
import { accents, alpha, Palette } from '../lib/colors.ts'
import { albumByKey, moveToBooks, open, useStore } from '../lib/store.ts'
import { currentTrack, playSongs, usePlayer } from '../lib/player.ts'
import { formatTime } from '../../../shared/format.ts'
import type { Track } from '../../../shared/library.ts'
import { Artwork } from '../components/Artwork.tsx'
import { Appear, Bouncy, Chip, EmptyState, EqBars, Gap, Loading, SearchField } from '../components/ui.tsx'
import { enterDefault, spring } from '../components/motion.ts'
import { AlbumDetail } from './AlbumDetail.tsx'
import { UploadButtons } from './Upload.tsx'

/** LazyColumn contentPadding bottom: room for the mini player. */
export const listBottom = 150

/** AnimatedContent(openAlbum): the album slides in from the right, the list shrinks away (Screens.kt MusicScreen). */
export function MusicScreen() {
  const key = useStore((s) => s.openAlbum)
  const album = useStore((s) => albumByKey(s.openAlbum))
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
  const loaded = useStore((s) => s.loaded)
  const scanning = useStore((s) => s.scanning)
  const [query, setQueryState] = useState(savedQuery)
  const setQuery = (q: string) => {
    savedQuery = q
    setQueryState(q)
  }
  const songs = useMemo(() => {
    const q = query.trim().toLowerCase()
    if (!q) return lib.songs
    return lib.songs.filter((t) => [t.title, t.artist, t.album].some((s) => s.toLowerCase().includes(q)))
  }, [lib, query])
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
  return (
    <div className="fill scroll" style={{ paddingBottom: listBottom }}>
      <div style={{ padding: '22px 20px 0' }}>
        <div className="t-hero">La tua musica</div>
        <div className="t-body">{lib.songs.length} brani · {lib.albums.length} album</div>
        <Gap h={16} />
        <SearchField value={query} hint="Cerca brani, artisti, album" onChange={setQuery} />
      </div>
      {query.trim() === '' && lib.albums.length > 1 && (
        <>
          <div className="t-label" style={{ padding: '24px 0 12px 20px' }}>ALBUM</div>
          <div className="hscroll" style={{ display: 'flex', gap: 14, padding: '0 20px' }}>
            {lib.albums.map((album, i) => (
              <Appear key={album.key} index={i} style={{ width: 140, flexShrink: 0 }}>
                <Bouncy onLongPress={() => moveToBooks(album)} onClick={() => open({ openAlbum: album.key })}>
                  <Artwork track={album.tracks[0]} seed={album.title} radius={20} style={{ width: 140, height: 140 }} />
                  <Gap h={8} />
                  <div className="t-name ellipsis" style={{ fontSize: 14 }}>{album.title}</div>
                  <div className="t-small ellipsis">{album.artist}</div>
                </Bouncy>
              </Appear>
            ))}
            <div style={{ width: 6, flexShrink: 0 }} />
          </div>
        </>
      )}
      <div className="row" style={{ padding: '26px 20px 8px' }}>
        <div className="t-label grow">BRANI</div>
        <Chip text="Casuale" active color={a} onClick={() => { if (songs.length) playSongs(songs, Math.floor(Math.random() * songs.length), true) }} />
      </div>
      {songs.map((t, i) => (
        <SongRow key={t.id} track={t} index={i} current={t.id === playingId} playing={isPlaying} accent={a} onClick={() => playSongs(songs, i)} />
      ))}
    </div>
  )
}

function SongRow({ track: t, index, current, playing, accent, onClick }: { track: Track; index: number; current: boolean; playing: boolean; accent: string; onClick: () => void }) {
  return (
    <Appear index={index} className="lazy-row" style={{ padding: '0 10px' }}>
      <motion.div initial={false} animate={{ backgroundColor: current ? alpha(accent, 0.13) : alpha(accent, 0) }} transition={spring()} style={{ borderRadius: 16 }}>
        <Bouncy onClick={onClick} className="row" style={{ padding: '8px 10px' }}>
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
    </Appear>
  )
}
