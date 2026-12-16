import { reactive } from 'vue'

export interface ToastItem {
  id: number
  kind: 'ok' | 'err' | 'info'
  text: string
}

export const toasts = reactive<ToastItem[]>([])
let seq = 0

function push(kind: ToastItem['kind'], text: string) {
  const id = ++seq
  toasts.push({ id, kind, text })
  setTimeout(() => dismiss(id), kind === 'err' ? 5200 : 3200)
}

export function dismiss(id: number) {
  const i = toasts.findIndex((t) => t.id === id)
  if (i >= 0) toasts.splice(i, 1)
}

export const toast = {
  ok: (text: string) => push('ok', text),
  err: (text: string) => push('err', text),
  info: (text: string) => push('info', text),
}
