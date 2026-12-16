import { useRef, useState } from 'react'
import { AnimatePresence, motion } from 'framer-motion'
import { accents, alpha, Palette } from '../lib/colors.ts'
import { refresh, toast } from '../lib/store.ts'
import { Chip, Gap } from '../components/ui.tsx'
import { enterDefault } from '../components/motion.ts'

type Kind = 'music' | 'book'

/** Sends the files one after the other, with the progress of the whole batch. */
function upload(files: File[], kind: Kind, title: string, onProgress: (done: number) => void): Promise<number> {
  const total = files.reduce((s, f) => s + f.size, 0) || 1
  let sent = 0
  let ok = 0
  const one = (file: File) => new Promise<void>((resolve, reject) => {
    const xhr = new XMLHttpRequest()
    const q = new URLSearchParams({ kind, name: file.name, title })
    xhr.open('POST', `/api/upload?${q}`)
    xhr.upload.onprogress = (e) => onProgress((sent + e.loaded) / total)
    xhr.onload = () => {
      if (xhr.status >= 200 && xhr.status < 300) resolve()
      else {
        let message = `Errore ${xhr.status}`
        try { message = JSON.parse(xhr.responseText).error ?? message } catch { /* not json */ }
        reject(new Error(`${file.name}: ${message}`))
      }
    }
    xhr.onerror = () => reject(new Error('Server non raggiungibile: controlla la connessione'))
    xhr.send(file)
  })
  return (async () => {
    for (const f of files) {
      await one(f)
      sent += f.size
      ok++
      onProgress(sent / total)
    }
    return ok
  })()
}

/**
 * New in the web app: the files can't be read from the phone, so they are uploaded to the account
 * folder on the server. Music goes into "Musica/", a book into "Audiolibri/<titolo>/".
 */
export function UploadButtons({ only }: { only?: Kind }) {
  const input = useRef<HTMLInputElement>(null)
  const [kind, setKind] = useState<Kind>('music')
  const [askTitle, setAskTitle] = useState(false)
  const [title, setTitle] = useState('')
  const [progress, setProgress] = useState<number | null>(null)
  const pick = (k: Kind) => {
    setKind(k)
    if (k === 'book') setAskTitle(true)
    else input.current?.click()
  }
  const [a] = accents(kind === 'book' ? 'books' : 'music')
  return (
    <div className="column" style={{ alignItems: 'center', width: '100%' }}>
      <Gap h={18} />
      <input
        ref={input}
        type="file"
        multiple
        accept="audio/*,.m4b,.m4a,.opus,.flac"
        style={{ display: 'none' }}
        onChange={(e) => {
          const files = [...(e.target.files ?? [])]
          e.target.value = ''
          if (!files.length) return
          setProgress(0)
          upload(files, kind, title.trim(), setProgress)
            .then((n) => toast(n === 1 ? 'Caricato 1 file' : `Caricati ${n} file`))
            .catch((err: Error) => toast(err.message))
            .finally(() => {
              setProgress(null)
              setAskTitle(false)
              setTitle('')
              void refresh()
            })
        }}
      />
      {progress != null ? (
        <div className="column" style={{ width: '100%', alignItems: 'center', gap: 8 }}>
          <div className="t-small">Caricamento… {Math.round(progress * 100)}%</div>
          <div style={{ width: '100%', height: 4, borderRadius: 2, background: Palette.line, overflow: 'hidden' }}>
            <div style={{ width: `${progress * 100}%`, height: 4, background: `linear-gradient(90deg, ${a}, ${accents(kind === 'book' ? 'books' : 'music')[1]})` }} />
          </div>
        </div>
      ) : (
        <>
          <div className="row" style={{ gap: 10, justifyContent: 'center', flexWrap: 'wrap' }}>
            {only !== 'book' && <Chip text="Carica musica" active color={accents('music')[0]} onClick={() => pick('music')} />}
            {only !== 'music' && <Chip text="Carica un audiolibro" active color={accents('books')[0]} onClick={() => pick('book')} />}
          </div>
          <AnimatePresence>
            {askTitle && (
              <motion.div
                initial={{ height: 0, opacity: 0 }}
                animate={{ height: 'auto', opacity: 1, transition: enterDefault }}
                exit={{ height: 0, opacity: 0, transition: enterDefault }}
                style={{ overflow: 'hidden', width: '100%' }}
              >
                <form
                  className="row"
                  style={{ gap: 10, paddingTop: 12 }}
                  onSubmit={(e) => {
                    e.preventDefault()
                    if (title.trim()) input.current?.click()
                  }}
                >
                  <input
                    value={title}
                    onChange={(e) => setTitle(e.target.value)}
                    placeholder="Titolo del libro"
                    aria-label="Titolo del libro"
                    className="t-name grow"
                    style={{ height: 50, borderRadius: 16, background: alpha(Palette.panel, 0.8), border: `1px solid ${Palette.line}`, padding: '0 14px', fontWeight: 400 }}
                  />
                  <Chip text="Scegli i file" active={title.trim() !== ''} color={accents('books')[0]} onClick={() => { if (title.trim()) input.current?.click() }} />
                </form>
              </motion.div>
            )}
          </AnimatePresence>
        </>
      )}
    </div>
  )
}
