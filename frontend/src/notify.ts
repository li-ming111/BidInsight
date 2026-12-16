import { reactive } from 'vue'
import { api } from './api/http'
import { auth } from './auth'

export const notify = reactive({ unread: 0 })

export async function refreshUnread() {
  if (!auth.token) {
    notify.unread = 0
    return
  }
  try {
    notify.unread = await api.get<number>('/api/notifications/unread-count')
  } catch {
    /* keep last value */
  }
}
