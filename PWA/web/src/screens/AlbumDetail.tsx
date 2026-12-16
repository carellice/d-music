import { useEffect } from 'react'
import { animate, motion, useMotionValue, useTransform } from 'framer-motion'
import { accents, alpha, Palette } from '../lib/colors.ts'
import { back, moveToBooks, moveToMusic } from '../lib/store.ts'
import { currentTrack, playBook, playSongs, progress, usePlayer } from '../lib/player.ts'
import { formatLong, formatTime } from '../../../shared/format.ts'
import type { Album } from '../../../shared/library.ts'
import { Artwork } from '../components/Artwork.tsx'
import { Appear, Bouncy, Chip, EqBars, Gap, Icon, IconBtn, ProgressLine } from '../components/ui.tsx'
import { Damping, spring, Stiffness } from '../components/motion.ts'
import { listBottom } from './Music.tsx'

/** Album or audiobook: big cover that pops in, play button, the tracks (Screens.kt AlbumDetail). */
export function AlbumDetail({ album, book }: { album: Album; book: boolean }) {
  const [a, b] = accents(book ? 'books' : 'music')
  const playingId = usePlayer((p) => currentTrack(p)?.id)
  const isPlaying = usePlayer((p) => p.isPlaying)
  // progress() reads the live position of the book that is playing.
  usePlayer((p) => (p.isBook ? Math.floor(p.position / 1000) : 0))
  const [chapter, done] = book ? progress(album) : [0, 0]
  const pop = useMotionValue(0.7)
  const popAlpha = useTransform(pop, (v) => Math.min(Math.max((v - 0.7) / 0.3, 0), 1))
  useEffect(() => {
    const c = animate(pop, 1, spring(Damping.MediumBouncy, Stiffness.Low))
    return () => c.stop()
  }, [album.key, pop])
  return (
    <div className="fill scroll" style={{ paddingBottom: listBottom }}>
      <div className="row" style={{ padding: '6px 10px' }}>
        <IconBtn icon="arrow_back" label="Indietro" onClick={back} />
        <div className="grow" />
        <Chip text={book ? 'Sposta nella musica' : 'È un audiolibro'} active={false} color={a} onClick={() => (book ? moveToMusic(album) : moveToBooks(album))} />
      </div>
      <div className="column" style={{ padding: '0 20px', alignItems: 'center', textAlign: 'center' }}>
        <motion.div style={{ marginTop: 8, width: 230, height: 230, scale: pop, opacity: popAlpha }}>
          <Artwork track={album.tracks[0]} seed={album.title} radius={book ? 18 : 30} style={{ width: '100%', height: '100%' }} />
        </motion.div>
        <Gap h={22} />
        <div className="t-hero clamp2" style={{ fontSize: 28 }}>{album.title}</div>
        <Gap h={4} />
        <div className="t-name" style={{ color: a }}>{album.artist}</div>
        <Gap h={4} />
        <div className="t-body">{album.tracks.length} {book ? 'capitoli' : 'brani'} · {formatLong(album.durationMs)}</div>
        {book && done > 0 && (
          <>
            <Gap h={16} />
            <ProgressLine value={done} a={a} b={b} />
            <Gap h={6} />
            <div className="t-small">{Math.round(done * 100)}% ascoltato</div>
          </>
        )}
        <Gap h={18} />
        <div className="row" style={{ gap: 12 }}>
          <div style={{ borderRadius: 999, background: `linear-gradient(90deg, ${a}, ${b})` }}>
            <Bouncy onClick={() => (book ? playBook(album) : playSongs(album.tracks, 0))} className="row" style={{ padding: '14px 26px' }}>
              <Icon name="play_arrow" color="#fff" />
              <Gap w={6} />
              <div className="t-name" style={{ color: '#fff', fontWeight: 700 }}>
                {!book ? 'Riproduci' : done > 0 ? `Riprendi · cap. ${chapter + 1}` : 'Inizia ad ascoltare'}
              </div>
            </Bouncy>
          </div>
          {!book && <Chip text="Casuale" active={false} color={a} onClick={() => playSongs(album.tracks, Math.floor(Math.random() * album.tracks.length), true)} />}
        </div>
        <Gap h={18} />
      </div>
      {album.tracks.map((t, i) => {
        const current = t.id === playingId
        return (
          <Appear key={t.id} index={i} className="lazy-row" style={{ padding: '0 10px' }}>
            <div style={{ borderRadius: 14, background: current ? alpha(a, 0.13) : 'transparent' }}>
              <Bouncy onClick={() => (book ? playBook(album, i) : playSongs(album.tracks, i))} className="row" style={{ padding: '12px 14px' }}>
                <div className="row" style={{ width: 30, flexShrink: 0 }}>
                  {current ? <EqBars playing={isPlaying} color={a} />
                    : book && done > 0 && i < chapter ? <Icon name="check" size={18} color={a} />
                    : <div className="t-small">{i + 1}</div>}
                </div>
                <div className="grow">
                  <div className="t-name ellipsis" style={{ color: current ? a : Palette.text }}>{t.title}</div>
                  {!book && t.artist !== album.artist && <div className="t-small ellipsis">{t.artist}</div>}
                </div>
                <div className="t-small">{formatTime(t.durationMs)}</div>
              </Bouncy>
            </div>
          </Appear>
        )
      })}
    </div>
  )
}
