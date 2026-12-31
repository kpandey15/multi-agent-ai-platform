import { expect, test } from 'vitest'
import { createSseParser, type ServerEvent } from './sse'

const stream = 'event:agent\ndata:{"agent":"coding"}\n\nevent: token\r\ndata: {"text":" a\\n"}\r\n\r\nevent:done\ndata:{}\n\n'
const expected = [
  { event: 'agent', data: '{"agent":"coding"}' },
  { event: 'token', data: '{"text":" a\\n"}' },
  { event: 'done', data: '{}' },
]

test.each([1, 2, 7, 1000])('parses events split into chunks of %i characters', (size) => {
  const events: ServerEvent[] = []
  const parse = createSseParser((e) => events.push(e))
  for (let i = 0; i < stream.length; i += size) parse(stream.slice(i, i + size))
  expect(events).toEqual(expected)
})

test('holds back an event that has not finished', () => {
  const events: ServerEvent[] = []
  createSseParser((e) => events.push(e))('event:token\ndata:{}\n')
  expect(events).toEqual([])
})
