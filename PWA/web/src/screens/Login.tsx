import { useEffect, useState } from 'react'
import { animate, AnimatePresence, motion } from 'framer-motion'
import { DF } from '../lib/colors.ts'
import { api } from '../lib/api.ts'
import { refresh, setUser, useStore } from '../lib/store.ts'
import { Aurora } from '../components/Aurora.tsx'
import { Logo } from '../components/Logo.tsx'
import { AnimatedHeadline, Field, Gap, GoldButton } from '../components/ui.tsx'
import { enterDefault, tween } from '../components/motion.ts'

/**
 * The Android app's Welcome (permission request) becomes the way in: same aurora, logo drawing itself,
 * animated title. Login or a new account, with the invite code when the server asks for one.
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
      <Aurora />
      <form
        className="fill scroll column"
        style={{ padding: 'calc(env(safe-area-inset-top) + 32px) 20px calc(env(safe-area-inset-bottom) + 24px)', justifyContent: 'safe center' }}
        onSubmit={(e) => { e.preventDefault(); void submit() }}
      >
        <Logo progress={draw} size={110} />
        <Gap h={24} />
        <AnimatedHeadline key={mode} text={register ? 'Benvenuto in' : 'Bentornato in'} gold="" />
        <AnimatedHeadline text="D Music" gold="Music" />
        <Gap h={18} />
        <div className="t-body-l">
          {register
            ? "La tua musica da una parte, i tuoi audiolibri dall'altra. Crea il tuo account: avrai una cartella tutta tua sul server."
            : "La tua musica da una parte, i tuoi audiolibri dall'altra. Entra con il tuo account."}
        </div>
        <Gap h={28} />
        <div className="column" style={{ gap: 10 }}>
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
                {invite && <Field value={code} onChange={setCode} placeholder="Codice di invito" />}
              </motion.div>
            )}
          </AnimatePresence>
          {error && <div className="t-body-m" role="alert" style={{ color: DF.error }}>{error}</div>}
        </div>
        <Gap h={24} />
        <GoldButton text={register ? "Crea l'account" : 'Entra'} style={{ opacity: busy ? 0.7 : 1 }} onClick={() => void submit()} />
        <button type="submit" style={{ display: 'none' }} />
        <Gap h={10} />
        <GoldButton filled={false} text={register ? 'Hai già un account? Entra' : 'Non hai un account? Creane uno'} onClick={() => { setMode(register ? 'login' : 'register'); setError(null) }} />
      </form>
    </div>
  )
}
