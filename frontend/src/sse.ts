export type ServerEvent = { event: string; data: string }

/**
 * Turns chunks of text into server-sent events. The browser's EventSource cannot send a POST body or an
 * Authorization header, so replies are read with fetch and parsed here. Chunks can end anywhere, even mid-line.
 */
export function createSseParser(onEvent: (event: ServerEvent) => void) {
  let buffer = ''
  let event = 'message'
  let data: string[] = []

  return (chunk: string) => {
    buffer += chunk
    const lines = buffer.split('\n')
    buffer = lines.pop()!
    for (const raw of lines) {
      const line = raw.replace(/\r$/, '')
      if (line === '') {
        if (data.length) onEvent({ event, data: data.join('\n') })
        event = 'message'
        data = []
      } else if (line.startsWith('event:')) {
        event = line.slice(6).trim()
      } else if (line.startsWith('data:')) {
        data.push(line.slice(5).replace(/^ /, ''))
      }
    }
  }
}
