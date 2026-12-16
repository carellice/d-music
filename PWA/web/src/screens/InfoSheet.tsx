import { useEffect, useState, type ReactNode } from 'react'
import { animate, AnimatePresence, motion } from 'framer-motion'
import { alpha, Palette } from '../lib/colors.ts'
import { api } from '../lib/api.ts'
import { back, forgetUser, useStore } from '../lib/store.ts'
import { stopAll } from '../lib/player.ts'
import { applyUpdate, checkUpdate } from '../lib/update.ts'
import { Logo } from '../components/Logo.tsx'
import { Bouncy, Chip, Gap } from '../components/ui.tsx'
import { enterDefault, tween } from '../components/motion.ts'
import { UploadButtons } from './Upload.tsx'

type Check = 'idle' | 'checking' | 'upToDate'

/** Info and updates (Screens.kt InfoSheet), plus what only the web app has: the folder, uploads, the account. */
export function InfoSheet() {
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
  const hot = update != null
  const label = update ? `Aggiorna alla ${update}` : check === 'checking' ? 'Controllo…' : check === 'upToDate' ? "Sei all'ultima versione ✓" : 'Controlla aggiornamenti'
  const action = () => {
    if (update) return applyUpdate()
    if (check === 'checking') return
    setCheck('checking')
    void checkUpdate().then((found) => setCheck(found ? 'idle' : 'upToDate'))
  }
  return (
    <div className="fill" style={{ background: 'rgba(0,0,0,0.6)' }} onClick={back}>
      <div
        className="scroll nav-pad"
        onClick={(e) => e.stopPropagation()}
        style={{ position: 'absolute', left: 0, right: 0, bottom: 0, maxHeight: '100%', borderRadius: '32px 32px 0 0', background: Palette.panel }}
      >
        <div className="column" style={{ padding: 24, alignItems: 'center', textAlign: 'center' }}>
          <div style={{ width: 40, height: 4, borderRadius: 2, background: Palette.line }} />
          <Gap h={20} />
          <Logo progress={draw} size={72} />
          <Gap h={12} />
          <div className="t-hero">D Music</div>
          <div className="t-body">Versione {version}</div>
          <Gap h={12} />
          <div className="t-body">Musica e audiolibri dal tuo server, in due mondi separati. Gli audiolibri ricordano dove eri rimasto.</div>
          <Gap h={22} />
          <div style={{ width: '100%', height: 56, borderRadius: 999, overflow: 'hidden', background: hot ? `linear-gradient(90deg, ${Palette.amber}, ${Palette.coral})` : Palette.line }}>
            <Bouncy onClick={action} className="center" style={{ height: '100%' }}>
              <div className="t-name" style={{ color: hot ? '#fff' : Palette.text, fontWeight: 700 }}>{label}</div>
            </Bouncy>
          </div>

          <Gap h={28} />
          <div className="t-label" style={{ alignSelf: 'flex-start' }}>LA TUA CARTELLA</div>
          <Gap h={8} />
          <div className="t-body" style={{ alignSelf: 'flex-start', textAlign: 'left', wordBreak: 'break-all' }}>{folder || '—'}</div>
          <div className="t-small" style={{ alignSelf: 'flex-start', textAlign: 'left', marginTop: 4 }}>
            Copia lì i tuoi file (anche dalla condivisione di CasaOS), oppure caricali da qui. Gli audiolibri vanno in una cartella Audiolibri o Audiobooks.
          </div>
          <UploadButtons />

          <Gap h={28} />
          <div className="t-label" style={{ alignSelf: 'flex-start' }}>ACCOUNT</div>
          <Gap h={8} />
          <div className="t-body" style={{ alignSelf: 'flex-start' }}>Sei entrato come <b style={{ color: Palette.text }}>{session?.username}</b></div>
          <Gap h={12} />
          <div className="row" style={{ gap: 10, alignSelf: 'flex-start', flexWrap: 'wrap' }}>
            <Chip text="Cambia password" active={form === 'password'} color={Palette.magenta} onClick={() => setForm(form === 'password' ? null : 'password')} />
            <Chip text="Esci" active={false} color={Palette.coral} onClick={() => void logout()} />
            <Chip text="Elimina account" active={form === 'delete'} color={Palette.coral} onClick={() => setForm(form === 'delete' ? null : 'delete')} />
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

          <Gap h={12} />
          <div style={{ borderRadius: 999 }}>
            <Bouncy onClick={() => window.open('https://github.com/carellice/d-music', '_blank', 'noopener')} style={{ padding: 12 }}>
              <div className="t-name" style={{ color: Palette.muted }}>Codice su GitHub</div>
            </Bouncy>
          </div>
        </div>
      </div>
    </div>
  )
}

async function logout() {
  stopAll()
  await api('/api/logout', { method: 'POST' }).catch(() => {})
  location.replace('/')
}

export function Field({ value, onChange, placeholder, type = 'text', autoComplete }: {
  value: string; onChange: (v: string) => void; placeholder: string; type?: string; autoComplete?: string
}) {
  return (
    <input
      value={value}
      onChange={(e) => onChange(e.target.value)}
      placeholder={placeholder}
      aria-label={placeholder}
      type={type}
      autoComplete={autoComplete}
      autoCapitalize="none"
      spellCheck={false}
      className="t-name"
      style={{ width: '100%', height: 50, borderRadius: 16, background: alpha(Palette.panel, 0.8), border: `1px solid ${Palette.line}`, padding: '0 14px', fontWeight: 400 }}
    />
  )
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
      {error && <div className="t-small" style={{ color: Palette.coral }}>{error}</div>}
      <Chip text="Salva la password" active color={Palette.magenta} onClick={() => void submit()} />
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
      <div className="t-small">L'account e i progressi di ascolto spariscono. I file nella tua cartella del server restano dove sono.</div>
      <Field value={password} onChange={setPassword} placeholder="Password" type="password" autoComplete="current-password" />
      {error && <div className="t-small" style={{ color: Palette.coral }}>{error}</div>}
      <Chip text="Elimina per sempre" active color={Palette.coral} onClick={() => void submit()} />
    </FormBox>
  )
}
