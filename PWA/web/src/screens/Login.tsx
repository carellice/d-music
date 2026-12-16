import { useEffect, useState } from 'react'
import { animate, AnimatePresence, motion } from 'framer-motion'
import { Palette } from '../lib/colors.ts'
import { api } from '../lib/api.ts'
import { refresh, setUser, useStore } from '../lib/store.ts'
import { Aurora } from '../components/Aurora.tsx'
import { Logo } from '../components/Logo.tsx'
import { Bouncy, Gap } from '../components/ui.tsx'
import { enterDefault, tween } from '../components/motion.ts'
import { Field } from './InfoSheet.tsx'

/**
 * The Android app's Welcome (permission request) becomes the way in: same aurora, logo drawing itself,
 * gradient button. Login or a new account, with the invite code when the server asks for one.
 */
export function Login() {
  const invite = useStore((s) => s.invite)
  const [mode, setMode] = useState<'login' | 'register'>('login')
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [repeat, setRepeat] = useState('')
  const [code, setCode] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [draw, setDraw] = useState(0)
  useEffect(() => {
    let c: { stop: () => void } | null = null
    const id = setTimeout(() => { c = animate(0, 1, { ...tween(1200), onUpdate: setDraw }) }, 1400)
    return () => {
      clearTimeout(id)
      c?.stop()
    }
  }, [])
  const register = mode === 'register'
  const submit = async () => {
    if (busy) return
    if (register && password !== repeat) return setError('Le due password non coincidono.')
    setBusy(true)
    setError(null)
    try {
      const r = await api<{ username: string }>(register ? '/api/register' : '/api/login', { method: 'POST', json: { username, password, invite: code } })
      const s = await api<{ version: string }>('/api/session')
      setUser(r.username, s.version)
      void refresh()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }
  return (
    <div className="fill">
      <Aurora a={Palette.amber} b={Palette.magenta} />
      <form
        className="fill scroll column"
        style={{ padding: 32, paddingTop: 'calc(env(safe-area-inset-top) + 32px)', paddingBottom: 'calc(env(safe-area-inset-bottom) + 32px)', alignItems: 'center', justifyContent: 'safe center' }}
        onSubmit={(e) => { e.preventDefault(); void submit() }}
      >
        <Logo progress={draw} size={110} />
        <Gap h={28} />
        <div className="t-hero" style={{ textAlign: 'center' }}>{register ? 'Benvenuto in D Music' : 'Bentornato in D Music'}</div>
        <Gap h={12} />
        <div className="t-body" style={{ fontSize: 16, textAlign: 'center' }}>
          {register
            ? "La tua musica da una parte, i tuoi audiolibri dall'altra. Crea il tuo account: avrai una cartella tutta tua sul server."
            : "La tua musica da una parte, i tuoi audiolibri dall'altra. Entra con il tuo account."}
        </div>
        <Gap h={28} />
        <div className="column" style={{ width: '100%', gap: 10 }}>
          <Field value={username} onChange={setUsername} placeholder="Nome utente" autoComplete="username" />
          <Field value={password} onChange={setPassword} placeholder="Password" type="password" autoComplete={register ? 'new-password' : 'current-password'} />
          <AnimatePresence initial={false}>
            {register && (
              <motion.div
                initial={{ height: 0, opacity: 0 }}
                animate={{ height: 'auto', opacity: 1, transition: enterDefault }}
                exit={{ height: 0, opacity: 0, transition: enterDefault }}
                className="column"
                style={{ gap: 10, overflow: 'hidden' }}
              >
                <Field value={repeat} onChange={setRepeat} placeholder="Ripeti la password" type="password" autoComplete="new-password" />
                {invite && <Field value={code} onChange={setCode} placeholder="Codice di invito" autoComplete="off" />}
              </motion.div>
            )}
          </AnimatePresence>
          {error && <div className="t-small" style={{ color: Palette.coral, textAlign: 'center' }}>{error}</div>}
        </div>
        <Gap h={28} />
        <div style={{ width: '100%', height: 58, borderRadius: 999, overflow: 'hidden', background: `linear-gradient(90deg, ${Palette.coral}, ${Palette.magenta})`, opacity: busy ? 0.7 : 1 }}>
          <Bouncy onClick={() => void submit()} className="center" style={{ height: '100%' }}>
            <div className="t-name" style={{ color: '#fff', fontWeight: 700 }}>{register ? "Crea l'account" : 'Entra'}</div>
          </Bouncy>
        </div>
        <button type="submit" style={{ display: 'none' }} />
        <Gap h={12} />
        <Bouncy onClick={() => { setMode(register ? 'login' : 'register'); setError(null) }} style={{ padding: 12, borderRadius: 999 }}>
          <div className="t-name" style={{ color: Palette.muted, textAlign: 'center' }}>{register ? 'Hai già un account? Entra' : 'Non hai un account? Creane uno'}</div>
        </Bouncy>
      </form>
    </div>
  )
}
