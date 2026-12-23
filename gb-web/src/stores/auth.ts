import { defineStore } from 'pinia'
import { ref } from 'vue'
import { authApi, type UserInfo } from '@/api/gb'

export const useAuthStore = defineStore('auth', () => {
  const token = ref<string>(localStorage.getItem('gb_token') || '')
  const user = ref<UserInfo | null>(
    localStorage.getItem('gb_user') ? JSON.parse(localStorage.getItem('gb_user') as string) : null
  )

  async function login(username: string, password: string) {
    const res = await authApi.login(username, password)
    token.value = res.token
    user.value = res.user
    localStorage.setItem('gb_token', res.token)
    localStorage.setItem('gb_user', JSON.stringify(res.user))
  }

  async function refreshMe() {
    try {
      const me = await authApi.me()
      if (me) {
        user.value = me
        localStorage.setItem('gb_user', JSON.stringify(me))
      }
    } catch {
      // ignore if not authenticated
    }
  }

  async function logout() {
    try {
      await authApi.logout()
    } finally {
      token.value = ''
      user.value = null
      localStorage.removeItem('gb_token')
      localStorage.removeItem('gb_user')
      localStorage.removeItem('gb_active_tenant_id')
    }
  }

  function hasPermission(perm: string): boolean {
    const u = user.value
    if (!u) return false
    if ((u.roleCode || '').toUpperCase() === 'ADMIN') return true
    if (!u.permissions || u.permissions.length === 0) return true
    return u.permissions.includes(perm) || u.permissions.includes('*')
  }

  return { token, user, login, logout, refreshMe, hasPermission }
})
