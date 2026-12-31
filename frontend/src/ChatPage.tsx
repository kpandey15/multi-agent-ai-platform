import { useCallback, useEffect, useRef, useState, type FormEvent, type KeyboardEvent } from 'react'
import Markdown from 'react-markdown'
import remarkGfm from 'remark-gfm'
import * as api from './api'

type Entry = Pick<api.Message, 'role' | 'content' | 'agent'>

const AGENT_NAMES: Record<string, string> = { chat: 'Chat agent', coding: 'Coding agent', writing: 'Writing agent' }
const EXAMPLES = [
  'Explain how HashMap works in Java',
  'Write a polite email asking for a deadline extension',
  'What should I look at when renting a flat?',
]

export function ChatPage({ session, onSignOut }: { session: api.Session; onSignOut: () => void }) {
  const { token } = session
  const [conversations, setConversations] = useState<api.Conversation[]>([])
  const [activeId, setActiveId] = useState<string | null>(null)
  const [entries, setEntries] = useState<Entry[]>([])
  const [draft, setDraft] = useState('')
  const [replying, setReplying] = useState(false)
  const [error, setError] = useState('')
  // Belongs to whatever is on screen: aborting it stops a load or a reply the user has moved away from.
  const current = useRef(new AbortController())
  const end = useRef<HTMLDivElement>(null)

  const report = useCallback((e: unknown) => {
    if (e instanceof api.ApiError && e.status === 401) onSignOut()
    else setError((e as Error).message)
  }, [onSignOut])

  const refresh = useCallback(() => api.listConversations(token).then(setConversations).catch(report), [token, report])

  useEffect(() => { void refresh() }, [refresh])
  useEffect(() => { void end.current?.scrollIntoView({ block: 'end' }) }, [entries])

  function show(id: string | null) {
    current.current.abort()
    current.current = new AbortController()
    setActiveId(id)
    setEntries([])
    setReplying(false)
    setError('')
    return current.current.signal
  }

  async function open(id: string) {
    const signal = show(id)
    try {
      const messages = await api.listMessages(token, id)
      if (!signal.aborted) setEntries(messages)
    } catch (e) {
      if (!signal.aborted) report(e)
    }
  }

  async function remove(conversation: api.Conversation) {
    if (!window.confirm(`Delete "${conversation.title}"? This cannot be undone.`)) return
    try {
      await api.deleteConversation(token, conversation.id)
      if (conversation.id === activeId) show(null)
      await refresh()
    } catch (e) {
      report(e)
    }
  }

  async function send(text: string) {
    const content = text.trim()
    if (!content || replying) return
    const { signal } = current.current
    const updateReply = (change: (reply: Entry) => Entry) => {
      if (!signal.aborted) setEntries((all) => [...all.slice(0, -1), change(all[all.length - 1])])
    }
    setDraft('')
    setError('')
    setReplying(true)
    setEntries((all) => [...all, { role: 'user', content, agent: null }, { role: 'assistant', content: '', agent: null }])
    try {
      let id = activeId
      if (!id) {
        id = (await api.createConversation(token)).id
        if (signal.aborted) return
        setActiveId(id)
      }
      await api.sendMessage(token, id, content, {
        agent: (agent) => updateReply((reply) => ({ ...reply, agent })),
        token: (text) => updateReply((reply) => ({ ...reply, content: reply.content + text })),
      }, signal)
    } catch (e) {
      if (signal.aborted) return
      // Drop an empty bubble, but keep a partial answer: the user may still find it useful.
      setEntries((all) => (all[all.length - 1].content ? all : all.slice(0, -1)))
      report(e)
    } finally {
      if (!signal.aborted) setReplying(false)
      void refresh()
    }
  }

  function stop() {
    current.current.abort()
    current.current = new AbortController()
    setReplying(false)
    setEntries((all) => (all[all.length - 1]?.content ? all : all.slice(0, -1)))
  }

  function onSubmit(e: FormEvent) {
    e.preventDefault()
    void send(draft)
  }

  function onKeyDown(e: KeyboardEvent) {
    // isComposing: Enter also confirms a word when typing Hindi, Japanese and so on.
    if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) {
      e.preventDefault()
      void send(draft)
    }
  }

  return (
    <div className="chat">
      <aside>
        <button className="primary" onClick={() => show(null)}>New chat</button>
        <nav aria-label="Conversations">
          {conversations.map((c) => (
            <div key={c.id} className={c.id === activeId ? 'item active' : 'item'}>
              <button onClick={() => open(c.id)} aria-current={c.id === activeId}>{c.title}</button>
              <button className="delete" onClick={() => remove(c)} aria-label={`Delete ${c.title}`}>×</button>
            </div>
          ))}
        </nav>
        <footer>
          <span>{session.name}</span>
          <button className="link" onClick={onSignOut}>Log out</button>
        </footer>
      </aside>

      <main>
        <div className="messages">
          {entries.length === 0 && !activeId && (
            <div className="empty">
              <h1>What are you working on?</h1>
              {EXAMPLES.map((example) => (
                <button key={example} onClick={() => send(example)}>{example}</button>
              ))}
            </div>
          )}
          {entries.map((entry, i) => (
            <article key={i} className={entry.role}>
              {entry.role === 'user' ? entry.content : (
                <>
                  <span className="agent">
                    {entry.agent ? AGENT_NAMES[entry.agent] ?? entry.agent : 'Choosing an agent…'}
                  </span>
                  {entry.content
                    ? <Markdown remarkPlugins={[remarkGfm]}>{entry.content}</Markdown>
                    : <p className="muted">Thinking…</p>}
                </>
              )}
            </article>
          ))}
          {error && <p className="error" role="alert">{error}</p>}
          <div ref={end} />
        </div>
        <form className="composer" onSubmit={onSubmit}>
          <textarea
            aria-label="Message"
            placeholder="Ask anything"
            rows={2}
            maxLength={8000}
            value={draft}
            onChange={(e) => setDraft(e.target.value)}
            onKeyDown={onKeyDown}
          />
          {replying
            ? <button type="button" onClick={stop}>Stop</button>
            : <button className="primary" disabled={!draft.trim()}>Send</button>}
        </form>
      </main>
    </div>
  )
}
