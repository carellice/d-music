import { useState, type ReactNode } from 'react'
import { motion } from 'framer-motion'
import { alpha, DF } from '../lib/colors.ts'
import { back, deletePlaylist, moveToBooks, moveToMusic } from '../lib/store.ts'
import { currentTrack, playBook, playSongs, progress, usePlayer } from '../lib/player.ts'
import { formatLong, formatTime } from '../../../shared/format.ts'
import { folderContents, isAlbum, ownTracks, type Album } from '../../../shared/library.ts'
import { openTrackMenu, SwipeToPlayNext } from './Queue.tsx'
import { Artwork, HeroBackdrop, useAccent } from '../components/Artwork.tsx'
import { Appear, Bouncy, Chip, EqBars, Gap, GoldButton, Icon, ProgressLine } from '../components/ui.tsx'
import { ease, tween } from '../components/motion.ts'
import { GroupRow, listBottom, useKeptScroll } from './Music.tsx'

/** Album or audiobook: cover over its own blur, play button, the tracks (Screens.kt AlbumDetail). */
export function AlbumDetail({ album, book }: { album: Album; book: boolean }) {
  const accent = useAccent(album.tracks[0])
  const playingId = usePlayer((p) => currentTrack(p)?.id)
  const isPlaying = usePlayer((p) => p.isPlaying)
  // progress() reads the live position of the book that is playing.
  usePlayer((p) => (p.isBook ? Math.floor(p.position / 1000) : 0))
  const [chapter, done] = book ? progress(album) : [0, 0]
  const playlist = album.key.startsWith('pl:') ? album.key : null
  const [sure, setSure] = useState(false)
  const kept = useKeptScroll(album.folders ? album.key : null)
  return (
    <div {...kept} className="fill scroll" style={{ paddingBottom: listBottom }}>
      <div style={{ position: 'relative' }}>
        <HeroBackdrop track={album.tracks[0] ?? null} seed={album.title} accent={accent} />
        <div className="column status-pad" style={{ position: 'relative', alignItems: 'center', textAlign: 'center' }}>
          <Bouncy press={0.92} onClick={back} label="Indietro" className="center" style={{ alignSelf: 'flex-start', margin: '8px 0 0 20px', width: 44, height: 44, borderRadius: '50%', background: '#11100dcc', border: '1px solid var(--line)' }}>
            <Icon name="arrow_back" />
          </Bouncy>
          <motion.div key={album.key} initial={{ opacity: 0, scale: 0.86 }} animate={{ opacity: 1, scale: 1 }} transition={tween(620, ease.letter)}>
            <Artwork track={album.tracks[0] ?? null} seed={album.title} radius={26} style={book ? { width: 190, height: 244 } : { width: 230, height: 230 }} />
          </motion.div>
          <div className="column" style={{ alignItems: 'center', width: '100%', padding: '22px 20px' }}>
            <div className="t-display-s clamp2">{album.title}</div>
            <Gap h={6} />
            {/* Artists and playlists have the song count as subtitle, already written below. */}
            {(isAlbum(album) || album.key.startsWith('folder:')) && (
              <>
                <div className="t-title-m" style={{ color: accent }}>{album.artist}</div>
                <Gap h={4} />
              </>
            )}
            <div className="t-body-m">{album.tracks.length} {book ? 'capitoli' : album.tracks.length === 1 ? 'brano' : 'brani'} · {formatLong(album.durationMs)}</div>
            {book && done > 0 && (
              <>
                <Gap h={16} />
                <ProgressLine value={done} accent={accent} />
                <Gap h={6} />
                <div className="t-body-s">{Math.round(done * 100)}% ascoltato</div>
              </>
            )}
            <Gap h={20} />
            {album.tracks.length > 0 && (
              <div className="row" style={{ gap: 10, width: '100%' }}>
                <GoldButton
                  text={!book ? 'Riproduci' : done > 0 ? `Riprendi dal capitolo ${chapter + 1}` : 'Inizia ad ascoltare'}
                  icon="play_arrow" accent={accent} style={{ flex: 1 }}
                  onClick={() => (book ? playBook(album) : playSongs(album.tracks, 0))}
                />
                {!book && <GoldButton text="Casuale" icon="shuffle" filled={false} style={{ flex: 1 }} onClick={() => playSongs(album.tracks, Math.floor(Math.random() * album.tracks.length), true)} />}
              </div>
            )}
            <Gap h={12} />
            {isAlbum(album) && <Chip text={book ? 'Sposta nella musica' : 'È un audiolibro'} icon={book ? 'music_note' : 'auto_stories'} active={false} onClick={() => (book ? moveToMusic(album) : moveToBooks(album))} />}
            {playlist && <Chip text={sure ? 'Tocca di nuovo per eliminare' : 'Elimina playlist'} icon="delete" active={sure} accent={DF.error} onClick={() => (sure ? deletePlaylist(album) : setSure(true))} />}
            {playlist && album.tracks.length === 0 && (
              <>
                <Gap h={18} />
                <div className="t-body-m">Playlist vuota. Tieni premuto un brano e scegli «{album.title}» per aggiungerlo.</div>
              </>
            )}
          </div>
        </div>
      </div>
      {album.folders?.map((f, i) => <GroupRow key={f.key} group={f} index={i} tab="folders" subtitle={folderContents(f)} />)}
      {!!album.folders?.length && <Gap h={12} />}
      {ownTracks(album).map((t, i) => {
        const current = t.id === playingId
        // Music rows: swipe for «Riproduci dopo», hold for the menu. In a playlist the same song can be there twice.
        const wrap = (row: ReactNode) => (book ? row : <SwipeToPlayNext track={t}>{row}</SwipeToPlayNext>)
        return (
          <Appear key={playlist ? i : t.id} index={i} className="lazy-row">
            {wrap(
              <div style={{ padding: '0 10px' }}>
                <Bouncy press={0.97} onClick={() => (book ? playBook(album, i) : playSongs(album.tracks, i))} onLongPress={book ? undefined : () => openTrackMenu(t, playlist)} className="row" style={{ padding: '13px 14px', borderRadius: 18, background: current ? alpha(accent, 0.14) : 'transparent' }}>
                  <div className="row" style={{ width: 34, flexShrink: 0 }}>
                    {current ? <EqBars playing={isPlaying} color={accent} />
                      : book && done > 0 && i < chapter ? <Icon name="check" size={18} color={accent} />
                      : <div className="t-body-m">{i + 1}</div>}
                  </div>
                  <div className="grow">
                    <div className="t-title-m ellipsis" style={{ color: current ? accent : DF.text }}>{t.title}</div>
                    {!book && t.artist !== album.artist && <div className="t-body-s ellipsis">{t.artist}</div>}
                  </div>
                  <Gap w={10} />
                  <div className="t-body-s">{formatTime(t.durationMs)}</div>
                </Bouncy>
              </div>,
            )}
          </Appear>
        )
      })}
    </div>
  )
}
