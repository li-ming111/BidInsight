import { auth } from '../auth'
import { ApiError } from './http'

interface SseOptions {
  method?: 'GET' | 'POST'
  body?: unknown
  signal?: AbortSignal
  onEvent: (event: string, data: string) => void
}

export async function openSse(path: string, opts: SseOptions): Promise<void> {
  const headers: Record<string, string> = { Accept: 'text/event-stream' }
  if (auth.token) headers.Authorization = `Bearer ${auth.token}`
  let payload: string | undefined
  if (opts.body !== undefined) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(opts.body)
  }
  let res: Response
  try {
    res = await fetch(path, { method: opts.method ?? 'GET', headers, body: payload, signal: opts.signal })
  } catch (e: any) {
    if (e?.name === 'AbortError') throw e
    throw new ApiError('无法连接后端服务，请确认 Java 服务已在 8080 端口启动', 0, 0)
  }
  if (!res.ok) {
    let message = `连接失败（${res.status}）`
    try {
      const text = await res.text()
      if (text) {
        const json = JSON.parse(text)
        if (json?.message) message = json.message
      }
    } catch {
      /* keep default */
    }
    throw new ApiError(message, res.status, res.status)
  }
  if (!res.body) return

  const reader = res.body.getReader()
  const decoder = new TextDecoder()
  let buf = ''

  const flush = (block: string) => {
    let event = 'message'
    const data: string[] = []
    for (const line of block.split('\n')) {
      if (!line || line.startsWith(':')) continue
      const idx = line.indexOf(':')
      const field = idx === -1 ? line : line.slice(0, idx)
      let value = idx === -1 ? '' : line.slice(idx + 1)
      if (value.startsWith(' ')) value = value.slice(1)
      if (field === 'event') event = value
      else if (field === 'data') data.push(value)
    }
    if (data.length) opts.onEvent(event, data.join('\n'))
  }

  try {
    while (true) {
      const { value, done } = await reader.read()
      if (done) break
      buf += decoder.decode(value, { stream: true })
      buf = buf.replace(/\r\n/g, '\n')
      let idx
      while ((idx = buf.indexOf('\n\n')) !== -1) {
        const block = buf.slice(0, idx)
        buf = buf.slice(idx + 2)
        flush(block)
      }
    }
    if (buf.trim()) flush(buf)
  } finally {
    try {
      reader.releaseLock()
    } catch {
      /* ignore */
    }
  }
}
