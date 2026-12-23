import { AnimatePresence, motion } from 'framer-motion'
import { bookByKey, lastBook, moveToMusic, open, useStore } from '../lib/store.ts'
import { currentTrack, playBook, progress, toggle, usePlayer } from '../lib/player.ts'
import { formatLong } from '../../../shared/format.ts'
import type { Album } from '../../../shared/library.ts'
import { Artwork } from '../components/Artwork.tsx'
import { AnimatedHeadline, Appear, Bouncy, EmptyState, Gap, Loading, Pill, PlayButton, ProgressLine, SectionHeader } from '../components/ui.tsx'
import { ease, tween } from '../components/motion.ts'
import { Header } from './Chrome.tsx'
import { AlbumDetail } from './AlbumDetail.tsx'
import { listBottom } from './Music.tsx'
import { UploadButtons } from './Upload.tsx'

/** AnimatedContent(openBook): the book rises a little, the shelf comes back from behind (Screens.kt BooksScreen). */
export function BooksScreen() {
  const key = useStore((s) => s.openBook)
  const book = useStore((s) => bookByKey(s.openBook))
  return (
    <div className="fill" style={{ overflow: 'clip' }}>
      <AnimatePresence initial={false} custom={key != null}>
        <motion.div
          key={book?.key ?? 'home'}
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
          {book ? <AlbumDetail album={book} book /> : <BooksHome />}
        </motion.div>
      </AnimatePresence>
    </div>
  )
}

function BooksHome() {
  const books = useStore((s) => s.library.books)
  const loaded = useStore((s) => s.loaded)
  const scanning = useStore((s) => s.scanning)
  const lastKey = useStore(() => lastBook())
  // Progress bars follow the book that is playing.
  usePlayer((p) => (p.isBook ? Math.floor(p.position / 1000) : 0))
  if (!loaded || (scanning && books.length === 0)) return <div className="fill status-pad"><Header /><Loading /></div>
  if (books.length === 0) {
    return (
      <div className="fill column status-pad scroll">
      <Header />
      <EmptyState icon="auto_stories" title="Nessun audiolibro, per ora" text="Metti i libri nella cartella Audiobooks o Audiolibri della tua cartella del server, o caricali da qui. Oppure apri un album nella sezione Musica e tocca «È un audiolibro».">
        <UploadButtons only="book" />
      </EmptyState>
      </div>
    )
  }
  const last = books.find((bk) => bk.key === lastKey)
  const total = books.reduce((s, bk) => s + bk.durationMs, 0)
  return (
    <div className="fill column status-pad">
      <div className="scroll grow" style={{ paddingBottom: listBottom }}>
        <Header />
        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 14, padding: '0 20px' }}>
          <div style={{ gridColumn: 'span 2' }}>
            <AnimatedHeadline text="I tuoi audiolibri" gold="audiolibri" />
            <Gap h={8} />
            <div className="t-body-m">{books.length} {books.length === 1 ? 'libro' : 'libri'} · {formatLong(total)} di ascolto</div>
          </div>
          {last && <div style={{ gridColumn: 'span 2' }}><ContinueCard book={last} /></div>}
          <div style={{ gridColumn: 'span 2', paddingTop: 8 }}><SectionHeader title="Libreria" subtitle="Tieni premuto un libro per spostarlo nella musica" /></div>
          {books.map((book, i) => {
            const [, done] = progress(book)
            return (
              <Appear key={book.key} index={i} style={{ minWidth: 0 }}>
                <Bouncy press={0.95} onLongPress={() => moveToMusic(book)} onClick={() => open({ openBook: book.key })} className="card" style={{ borderRadius: 20, padding: 10 }}>
                  <Artwork track={book.tracks[0]} seed={book.title} radius={14} style={{ aspectRatio: '0.82' }} />
                  <Gap h={10} />
                  {/* Room for two lines of title and the author: the cards of a row stay the same height. */}
                  <div style={{ height: 58 }}>
                    <div className="t-title-m clamp2">{book.title}</div>
                    <div className="t-body-s ellipsis">{book.artist}</div>
                  </div>
                  <Gap h={8} />
                  <div className="row" style={{ height: 16 }}>{done > 0 ? <ProgressLine value={done} /> : <div className="t-body-s">{formatLong(book.durationMs)}</div>}</div>
                </Bouncy>
              </Appear>
            )
          })}
        </div>
      </div>
    </div>
  )
}

function ContinueCard({ book }: { book: Album }) {
  const [chapter, done] = progress(book)
  const live = usePlayer((p) => p.isBook && p.isPlaying && String(currentTrack(p)?.albumId) === book.key)
  return (
    <Bouncy press={0.97} onClick={() => open({ openBook: book.key })} className="row card" style={{ padding: 14 }}>
      <Artwork track={book.tracks[0]} seed={book.title} radius={16} style={{ width: 92, height: 116 }} />
      <Gap w={16} />
      <div className="grow">
        <Pill text="Continua ad ascoltare" />
        <Gap h={8} />
        <div className="t-title-l clamp2">{book.title}</div>
        <div className="t-body-m">Capitolo {chapter + 1} di {book.tracks.length}</div>
        <Gap h={10} />
        <ProgressLine value={done} />
      </div>
      <Gap w={14} />
      <PlayButton playing={live} size={52} onClick={() => (live ? toggle() : playBook(book))} />
    </Bouncy>
  )
}
