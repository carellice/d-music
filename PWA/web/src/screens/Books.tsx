import { AnimatePresence, motion } from 'framer-motion'
import { accents, alpha, Palette } from '../lib/colors.ts'
import { bookByKey, lastBook, moveToMusic, open, useStore } from '../lib/store.ts'
import { currentTrack, playBook, progress, toggle, usePlayer } from '../lib/player.ts'
import { formatLong } from '../../../shared/format.ts'
import type { Album } from '../../../shared/library.ts'
import { Artwork } from '../components/Artwork.tsx'
import { Appear, Bouncy, EmptyState, Gap, Loading, PlayButton, ProgressLine } from '../components/ui.tsx'
import { enterDefault } from '../components/motion.ts'
import { AlbumDetail } from './AlbumDetail.tsx'
import { listBottom } from './Music.tsx'
import { UploadButtons } from './Upload.tsx'

/** AnimatedContent(openBook): the book rises from below, the shelf shrinks away (Screens.kt BooksScreen). */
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
            enter: (opening: boolean) => (opening ? { y: '25%', opacity: 0 } : { scale: 0.94, opacity: 0 }),
            center: { y: 0, scale: 1, opacity: 1, transition: enterDefault },
            exit: (opening: boolean) => (opening ? { scale: 0.94, opacity: 0, transition: enterDefault } : { y: '25%', opacity: 0, transition: enterDefault }),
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

/** Dorso del libro: a fold of light on the left side. */
const spine = 'linear-gradient(90deg, rgba(0,0,0,0.35) 0%, rgba(255,255,255,0.12) 6%, transparent 12%)'

function BooksHome() {
  const [a, b] = accents('books')
  const books = useStore((s) => s.library.books)
  const loaded = useStore((s) => s.loaded)
  const scanning = useStore((s) => s.scanning)
  const lastKey = useStore(() => lastBook())
  // Progress bars follow the book that is playing.
  usePlayer((p) => (p.isBook ? Math.floor(p.position / 1000) : 0))
  if (!loaded || (scanning && books.length === 0)) return <Loading />
  if (books.length === 0) {
    return (
      <EmptyState icon="auto_stories" title="Nessun audiolibro, per ora" text="Metti i libri nella cartella Audiobooks o Audiolibri della tua cartella del server, o caricali da qui. Oppure apri un album nella sezione Musica e tocca «È un audiolibro».">
        <UploadButtons only="book" />
      </EmptyState>
    )
  }
  const last = books.find((bk) => bk.key === lastKey)
  const total = books.reduce((s, bk) => s + bk.durationMs, 0)
  return (
    <div className="fill scroll">
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', columnGap: 16, rowGap: 20, padding: `0 20px ${listBottom}px` }}>
        <div style={{ gridColumn: 'span 2', paddingTop: 22 }}>
          <div className="t-hero">I tuoi audiolibri</div>
          <div className="t-body">{books.length} {books.length === 1 ? 'libro' : 'libri'} · {formatLong(total)} di ascolto</div>
        </div>
        {last && <div style={{ gridColumn: 'span 2' }}><ContinueCard book={last} a={a} b={b} /></div>}
        <div className="t-label" style={{ gridColumn: 'span 2' }}>LIBRERIA</div>
        {books.map((book, i) => {
          const [, done] = progress(book)
          return (
            <Appear key={book.key} index={i} style={{ minWidth: 0 }}>
              <Bouncy onLongPress={() => moveToMusic(book)} onClick={() => open({ openBook: book.key })}>
                <div style={{ position: 'relative', aspectRatio: '0.78' }}>
                  <Artwork track={book.tracks[0]} seed={book.title} radius={18} className="fill" style={{ position: 'absolute' }} />
                  <div className="fill" style={{ borderRadius: 18, background: spine }} />
                </div>
                <Gap h={10} />
                <div className="t-name clamp2" style={{ fontSize: 15 }}>{book.title}</div>
                <div className="t-small ellipsis">{book.artist}</div>
                <Gap h={8} />
                {done > 0 ? <ProgressLine value={done} a={a} b={b} /> : <div className="t-small" style={{ color: b }}>{formatLong(book.durationMs)}</div>}
              </Bouncy>
            </Appear>
          )
        })}
      </div>
    </div>
  )
}

function ContinueCard({ book, a, b }: { book: Album; a: string; b: string }) {
  const [chapter, done] = progress(book)
  const live = usePlayer((p) => p.isBook && p.isPlaying && String(currentTrack(p)?.albumId) === book.key)
  return (
    <div style={{ borderRadius: 26, background: `linear-gradient(135deg, ${alpha(a, 0.22)}, ${alpha(b, 0.12)})`, border: `1px solid ${Palette.line}` }}>
      <Bouncy onClick={() => open({ openBook: book.key })} className="row" style={{ padding: 14 }}>
        <Artwork track={book.tracks[0]} seed={book.title} radius={14} style={{ width: 96, height: 120 }} />
        <Gap w={16} />
        <div className="grow">
          <div className="t-label" style={{ color: a }}>CONTINUA AD ASCOLTARE</div>
          <Gap h={6} />
          <div className="t-name clamp2" style={{ fontSize: 18, fontWeight: 800 }}>{book.title}</div>
          <div className="t-body">Capitolo {chapter + 1} di {book.tracks.length}</div>
          <Gap h={10} />
          <ProgressLine value={done} a={a} b={b} />
        </div>
        <Gap w={12} />
        <PlayButton playing={live} a={a} b={b} size={52} onClick={() => (live ? toggle() : playBook(book))} />
      </Bouncy>
    </div>
  )
}
