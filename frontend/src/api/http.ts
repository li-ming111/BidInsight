import { auth, clearSession } from '../auth'

export class ApiError extends Error {
  status: number
  code: number
  constructor(message: string, status = 0, code = 0) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
  }
}

let unauthorizedHandler: (() => void) | null = null
export function onUnauthorized(fn: () => void) {
  unauthorizedHandler = fn
}

interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'DELETE'
  body?: unknown
  headers?: Record<string, string>
}

function authHeaders(): Record<string, string> {
  return auth.token ? { Authorization: `Bearer ${auth.token}` } : {}
}

async function parseError(res: Response): Promise<ApiError> {
  let message = `请求失败（${res.status}）`
  let code = res.status
  try {
    const text = await res.text()
    if (text) {
      const json = JSON.parse(text)
      if (json?.message) message = json.message
      if (typeof json?.code === 'number') code = json.code
    }
  } catch {
    /* keep default message */
  }
  if (res.status === 429) message = '操作过于频繁，请稍后再试'
  return new ApiError(message, res.status, code)
}

export async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const { method = 'GET', body, headers = {} } = options
  const h: Record<string, string> = { Accept: 'application/json', ...authHeaders(), ...headers }
  let payload: BodyInit | undefined
  if (body instanceof FormData) {
    payload = body
  } else if (body !== undefined) {
    h['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }
  let res: Response
  try {
    res = await fetch(path, { method, headers: h, body: payload })
  } catch {
    throw new ApiError('无法连接后端服务，请确认 Java 服务已在 8080 端口启动', 0, 0)
  }
  if (res.status === 401 && auth.token) {
    clearSession()
    unauthorizedHandler?.()
    throw new ApiError('登录已过期，请重新登录', 401, 401)
  }
  if (!res.ok) {
    throw await parseError(res)
  }
  const text = await res.text()
  if (!text) return null as T
  let json: any
  try {
    json = JSON.parse(text)
  } catch {
    throw new ApiError('服务端返回了无法解析的数据', res.status, res.status)
  }
  if (json && typeof json === 'object' && 'code' in json) {
    if (json.code !== 0) {
      throw new ApiError(json.message || '请求失败', res.status, json.code)
    }
    return json.data as T
  }
  return json as T
}

export const api = {
  get: <T>(path: string) => request<T>(path),
  post: <T>(path: string, body?: unknown, headers?: Record<string, string>) =>
    request<T>(path, { method: 'POST', body, headers }),
  put: <T>(path: string, body?: unknown) => request<T>(path, { method: 'PUT', body }),
  del: <T>(path: string) => request<T>(path, { method: 'DELETE' }),
}

export async function download(path: string, fallbackName: string): Promise<string> {
  let res: Response
  try {
    res = await fetch(path, { headers: authHeaders() })
  } catch {
    throw new ApiError('无法连接后端服务，请确认 Java 服务已在 8080 端口启动', 0, 0)
  }
  if (!res.ok) throw await parseError(res)
  const blob = await res.blob()
  const cd = res.headers.get('Content-Disposition') || ''
  let name = fallbackName
  const star = /filename\*=UTF-8''([^;]+)/i.exec(cd)
  const plain = /filename="?([^";]+)"?/i.exec(cd)
  if (star) {
    try {
      name = decodeURIComponent(star[1])
    } catch {
      /* keep fallback */
    }
  } else if (plain) {
    name = plain[1]
  }
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = name
  document.body.appendChild(a)
  a.click()
  a.remove()
  setTimeout(() => URL.revokeObjectURL(url), 3000)
  return name
}
