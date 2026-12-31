import { useState, type FormEvent } from 'react'
import { login, register, type Session } from './api'

export function AuthPage({ onSignIn }: { onSignIn: (session: Session) => void }) {
  const [creating, setCreating] = useState(false)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const form = new FormData(e.currentTarget)
    const field = (name: string) => String(form.get(name) ?? '')
    setBusy(true)
    setError('')
    try {
      onSignIn(
        creating
          ? await register(field('name'), field('email'), field('password'))
          : await login(field('email'), field('password')),
      )
    } catch (e) {
      setError((e as Error).message)
      setBusy(false)
    }
  }

  return (
    <main className="auth">
      <form onSubmit={submit}>
        <h1>{creating ? 'Create your account' : 'Welcome back'}</h1>
        <p className="muted">One assistant, with a specialist for each kind of question.</p>
        {creating && (
          <label>
            Name
            <input name="name" autoComplete="name" required maxLength={80} />
          </label>
        )}
        <label>
          Email
          <input name="email" type="email" autoComplete="email" required />
        </label>
        <label>
          Password
          <input
            name="password"
            type="password"
            autoComplete={creating ? 'new-password' : 'current-password'}
            required
            minLength={creating ? 8 : undefined}
            maxLength={72}
          />
          {creating && <small className="muted">At least 8 characters</small>}
        </label>
        {error && <p className="error" role="alert">{error}</p>}
        <button className="primary" disabled={busy}>{creating ? 'Create account' : 'Log in'}</button>
        <button type="button" className="link" onClick={() => { setCreating(!creating); setError('') }}>
          {creating ? 'I already have an account' : 'Create an account'}
        </button>
      </form>
    </main>
  )
}
