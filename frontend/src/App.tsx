import { useCallback, useState } from 'react'
import type { Session } from './api'
import { AuthPage } from './AuthPage'
import { ChatPage } from './ChatPage'

const KEY = 'session'

// sessionStorage survives a refresh but not closing the tab, which limits how long a token stays on the machine.
function savedSession(): Session | null {
  try {
    return JSON.parse(sessionStorage.getItem(KEY) ?? 'null')
  } catch {
    return null
  }
}

export function App() {
  const [session, setSession] = useState(savedSession)

  const signIn = useCallback((next: Session) => {
    sessionStorage.setItem(KEY, JSON.stringify(next))
    setSession(next)
  }, [])

  const signOut = useCallback(() => {
    sessionStorage.removeItem(KEY)
    setSession(null)
  }, [])

  return session ? <ChatPage session={session} onSignOut={signOut} /> : <AuthPage onSignIn={signIn} />
}
