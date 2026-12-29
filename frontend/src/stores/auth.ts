import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { authApi } from '@/api/auth'
import type { CurrentUser, LoginPayload } from '@/api/types'
import { TOKEN_KEY, USER_KEY } from '@/utils/storage'

function readUser(): CurrentUser | null {
  try {
    const raw = localStorage.getItem(USER_KEY)
    return raw ? (JSON.parse(raw) as CurrentUser) : null
  } catch {
    return null
  }
}

export const useAuthStore = defineStore('auth', () => {
  const token = ref<string>(localStorage.getItem(TOKEN_KEY) || '')
  const user = ref<CurrentUser | null>(readUser())

  const isAuthenticated = computed(() => Boolean(token.value))
  const permissionSet = computed(() => new Set(user.value?.permissions ?? []))

  function hasPerm(code?: string): boolean {
    if (!code) return true
    return permissionSet.value.has(code)
  }

  function hasRole(code: string): boolean {
    return (user.value?.roles ?? []).includes(code)
  }

  async function login(payload: LoginPayload): Promise<CurrentUser> {
    const result = await authApi.login(payload)
    token.value = result.accessToken
    user.value = result.user
    localStorage.setItem(TOKEN_KEY, result.accessToken)
    localStorage.setItem(USER_KEY, JSON.stringify(result.user))
    return result.user
  }

  async function fetchMe(): Promise<CurrentUser | null> {
    if (!token.value) return null
    const me = await authApi.me()
    user.value = me
    localStorage.setItem(USER_KEY, JSON.stringify(me))
    return me
  }

  function logout(): void {
    token.value = ''
    user.value = null
    localStorage.removeItem(TOKEN_KEY)
    localStorage.removeItem(USER_KEY)
  }

  return { token, user, isAuthenticated, login, fetchMe, logout, hasPerm, hasRole }
})
