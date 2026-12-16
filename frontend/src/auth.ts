import { reactive } from 'vue'
import type { UserInfo } from './api/types'

const TOKEN_KEY = 'bidinsight.token'
const USER_KEY = 'bidinsight.user'

function readUser(): UserInfo | null {
  try {
    const raw = localStorage.getItem(USER_KEY)
    if (!raw) return null
    const user = JSON.parse(raw) as UserInfo
    if (!user || typeof user.id !== 'number' || !Array.isArray(user.roles)) return null
    return user
  } catch {
    return null
  }
}

export const auth = reactive<{
  token: string
  user: UserInfo | null
}>({
  token: localStorage.getItem(TOKEN_KEY) || '',
  user: readUser(),
})

export function setSession(token: string, user: UserInfo) {
  auth.token = token
  auth.user = { ...user, roles: user.roles || [] }
  localStorage.setItem(TOKEN_KEY, token)
  localStorage.setItem(USER_KEY, JSON.stringify(auth.user))
}

export function setUser(user: UserInfo) {
  auth.user = { ...user, roles: user.roles || [] }
  localStorage.setItem(USER_KEY, JSON.stringify(auth.user))
}

export function clearSession() {
  auth.token = ''
  auth.user = null
  localStorage.removeItem(TOKEN_KEY)
  localStorage.removeItem(USER_KEY)
}

export function isAdmin(): boolean {
  return !!auth.user?.roles?.includes('ADMIN')
}

export function canReview(): boolean {
  const roles = auth.user?.roles || []
  return roles.includes('ADMIN') || roles.includes('REVIEWER')
}
