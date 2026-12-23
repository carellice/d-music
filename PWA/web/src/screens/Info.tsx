import { useEffect, useState, type ReactNode } from 'react'
import { animate, AnimatePresence, motion } from 'framer-motion'
import { DF } from '../lib/colors.ts'
import { api } from '../lib/api.ts'
import { forgetUser, useStore } from '../lib/store.ts'
import { stopAll } from '../lib/player.ts'
import { applyUpdate, checkUpdate } from '../lib/update.ts'
import { Logo } from '../components/Logo.tsx'
import { Appear, Chip, Field, Gap, GoldButton, Pill, SectionHeader } from '../components/ui.tsx'
import { enterDefault, tween } from '../components/motion.ts'
import { listBottom } from './Music.tsx'
import { UploadButtons } from './Upload.tsx'

type Check = 'idle' | 'checking' | 'upToDate'

/** Info and updates (Screens.kt InfoScreen), plus what only the web app has: the folder, uploads, the account. */
export function InfoScreen() {
  const session = useStore((s) => s.session)
  const version = useStore((s) => s.version)
  const update = useStore((s) => s.update)
  const folder = useStore((s) => s.folder)
  const [check, setCheck] = useState<Check>('idle')
  const [draw, setDraw] = useState(0)
  const [form, setForm] = useState<'password' | 'delete' | null>(null)
  useEffect(() => {
    const c = animate(0, 1, { ...tween(1100), onUpdate: setDraw })
    return () => c.stop()
  }, [])
  const label = update ? `Aggiorna alla ${update}` : check === 'checking' ? 'Controllo…' : check === 'upToDate' ? "Sei all'ultima versione" : 'Controlla aggiornamenti'
  const action = () => {
    if (update) return applyUpdate()
    if (check === 'checking') return
    setCheck('checking')
    void checkUpdate().then((found) => setCheck(found ? 'idle' : 'upToDate'))
  }
  return (
    <div className="fill scroll status-pad">
      <div className="column" style={{ padding: `18px 20px ${listBottom}px`, gap: 14 }}>
        <Appear index={0} className="column" style={{ alignItems: 'center', textAlign: 'center', padding: '14px 0' }}>
          <Logo progress={draw} size={84} />
          <Gap h={12} />
          <div className="t-display-s">D Music</div>
          <Gap h={6} />
          <Pill text={`Versione ${version}`} />
          <Gap h={12} />
          <div className="t-body-m">Musica e audiolibri dal tuo server, in due mondi separati. Gli audiolibri ricordano dove eri rimasto.</div>
        </Appear>

        <Appear index={1} className="card" style={{ padding: 18 }}>
          <SectionHeader title="Aggiornamenti" subtitle="D Music si aggiorna da qui" />
          <Gap h={14} />
          <GoldButton text={label} icon={update ? 'download' : check === 'upToDate' ? 'check' : 'refresh'} filled={update != null} onClick={action} />
        </Appear>

        <Appear index={2} className="card" style={{ padding: 18 }}>
          <SectionHeader title="La tua cartella" subtitle="Copia lì i tuoi file (anche dalla condivisione di CasaOS), oppure caricali da qui. Gli audiolibri vanno in una cartella Audiolibri o Audiobooks." />
          <Gap h={12} />
          <div className="t-body-m" style={{ color: DF.text, wordBreak: 'break-all' }}>{folder || '—'}</div>
          <UploadButtons />
        </Appear>

        <Appear index={3} className="card" style={{ padding: 18 }}>
          <SectionHeader title="Account" subtitle={`Sei entrato come ${session?.username}`} />
          <Gap h={14} />
          <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
            <Chip text="Cambia password" icon="lock" active={form === 'password'} onClick={() => setForm(form === 'password' ? null : 'password')} />
            <Chip text="Esci" icon="logout" active={false} onClick={() => void logout()} />
            <Chip text="Elimina account" icon="delete" active={form === 'delete'} accent={DF.error} onClick={() => setForm(form === 'delete' ? null : 'delete')} />
          </div>
          <AnimatePresence initial={false}>
            {form && (
              <motion.div
                key={form}
                initial={{ height: 0, opacity: 0 }}
                animate={{ height: 'auto', opacity: 1, transition: enterDefault }}
                exit={{ height: 0, opacity: 0, transition: enterDefault }}
                style={{ overflow: 'hidden', width: '100%' }}
              >
                {form === 'password' ? <PasswordForm onDone={() => setForm(null)} /> : <DeleteForm username={session?.username ?? ''} />}
              </motion.div>
            )}
          </AnimatePresence>
        </Appear>

        <GoldButton text="Codice su GitHub" icon="code" filled={false} onClick={() => window.open('https://github.com/carellice/d-music', '_blank', 'noopener')} />
      </div>
    </div>
  )
}

async function logout() {
  stopAll()
  await api('/api/logout', { method: 'POST' }).catch(() => {})
  location.replace('/')
}

function FormBox({ children, onSubmit }: { children: ReactNode; onSubmit: () => void }) {
  return (
    <form className="column" style={{ gap: 10, paddingTop: 14, textAlign: 'left' }} onSubmit={(e) => { e.preventDefault(); onSubmit() }}>
      {children}
      <button type="submit" style={{ display: 'none' }} />
    </form>
  )
}

function PasswordForm({ onDone }: { onDone: () => void }) {
  const [current, setCurrent] = useState('')
  const [password, setPassword] = useState('')
  const [repeat, setRepeat] = useState('')
  const [error, setError] = useState<string | null>(null)
  const submit = async () => {
    if (password !== repeat) return setError('Le due password non coincidono.')
    try {
      await api('/api/account/password', { method: 'POST', json: { current, password } })
      onDone()
    } catch (e) {
      setError((e as Error).message)
    }
  }
  return (
    <FormBox onSubmit={submit}>
      <Field value={current} onChange={setCurrent} placeholder="Password attuale" type="password" autoComplete="current-password" />
      <Field value={password} onChange={setPassword} placeholder="Nuova password" type="password" autoComplete="new-password" />
      <Field value={repeat} onChange={setRepeat} placeholder="Ripeti la nuova password" type="password" autoComplete="new-password" />
      {error && <div className="t-body-s" style={{ color: DF.error }}>{error}</div>}
      <GoldButton text="Salva la password" onClick={() => void submit()} />
    </FormBox>
  )
}

function DeleteForm({ username }: { username: string }) {
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const submit = async () => {
    try {
      await api('/api/account/delete', { method: 'POST', json: { password } })
      stopAll()
      forgetUser(username)
      location.replace('/')
    } catch (e) {
      setError((e as Error).message)
    }
  }
  return (
    <FormBox onSubmit={submit}>
      <div className="t-body-s">L'account e i progressi di ascolto spariscono. I file nella tua cartella del server restano dove sono.</div>
      <Field value={password} onChange={setPassword} placeholder="Password" type="password" autoComplete="current-password" />
      {error && <div className="t-body-s" style={{ color: DF.error }}>{error}</div>}
      <GoldButton text="Elimina per sempre" icon="delete" accent={DF.error} onClick={() => void submit()} />
    </FormBox>
  )
}
