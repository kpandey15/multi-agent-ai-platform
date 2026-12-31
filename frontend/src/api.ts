import { createSseParser } from './sse'

export type Session = { token: string; name: string; email: string }
export type Conversation = { id: string; title: string; updatedAt: string }
export type Message = { id: string; role: 'user' | 'assistant'; content: string; agent: string | null }

export class ApiError extends Error {
  constructor(readonly status: number, message: string) {
    super(message)
  }
}

async function request(path: string, options: { method?: string; body?: unknown; token?: string; signal?: AbortSignal } = {}) {
  const headers: Record<string, string> = {}
  if (options.token) headers.Authorization = `Bearer ${options.token}`
  if (options.body !== undefined) headers['Content-Type'] = 'application/json'

  let response: Response
  try {
    response = await fetch(`/api${path}`, {
      method: options.method,
      headers,
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
      signal: options.signal,
    })
  } catch (e) {
    if (options.signal?.aborted) throw e
    throw new ApiError(0, 'Cannot reach the server. Check your connection and try again.')
  }
  if (!response.ok) {
    const problem = await response.json().catch(() => null)
    throw new ApiError(response.status, problem?.detail ?? 'Something went wrong. Please try again.')
  }
  return response
}

export const register = async (name: string, email: string, password: string): Promise<Session> =>
  (await request('/auth/register', { method: 'POST', body: { name, email, password } })).json()

export const login = async (email: string, password: string): Promise<Session> =>
  (await request('/auth/login', { method: 'POST', body: { email, password } })).json()

export const listConversations = async (token: string): Promise<Conversation[]> =>
  (await request('/conversations', { token })).json()

export const createConversation = async (token: string): Promise<Conversation> =>
  (await request('/conversations', { method: 'POST', token })).json()

export const deleteConversation = async (token: string, id: string): Promise<void> => {
  await request(`/conversations/${id}`, { method: 'DELETE', token })
}

export const listMessages = async (token: string, id: string): Promise<Message[]> =>
  (await request(`/conversations/${id}/messages`, { token })).json()

/** Resolves when the reply is complete. Rejects if it fails or the connection drops halfway. */
export async function sendMessage(
  token: string,
  id: string,
  content: string,
  on: { agent: (agent: string) => void; token: (text: string) => void },
  signal: AbortSignal,
) {
  const response = await request(`/conversations/${id}/messages`, { method: 'POST', body: { content }, token, signal })
  let done = false
  let error = ''
  const parse = createSseParser(({ event, data }) => {
    const body = JSON.parse(data)
    if (event === 'agent') on.agent(body.agent)
    if (event === 'token') on.token(body.text)
    if (event === 'done') done = true
    if (event === 'error') error = body.message
  })
  const reader = response.body!.pipeThrough(new TextDecoderStream()).getReader()
  for (let chunk = await reader.read(); !chunk.done; chunk = await reader.read()) parse(chunk.value)
  if (error) throw new ApiError(502, error)
  if (!done) throw new ApiError(0, 'The connection dropped before the reply finished.')
}
