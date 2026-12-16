import { defineStore } from 'pinia'
import { cancelAccount as cancelRequest, getCurrentUser, login as loginRequest, logout as logoutRequest, changePassword as changePasswordRequest } from '../api/auth'
import type { CurrentUser, LoginRequest } from '../types/auth'

let onSessionEnd: (() => void | Promise<void>) | undefined
export function configureAuthNavigation(handler: () => void | Promise<void>) { onSessionEnd = handler }

export const useAuthStore = defineStore('auth', {
  state: () => ({
    accessToken: '',
    currentUser: null as CurrentUser | null,
    isLoading: false,
    sessionVersion: 0
  }),
  getters: {
    isAuthenticated: (state): boolean => Boolean(state.accessToken && state.currentUser)
  },
  actions: {
    clearAuth(expectedVersion?: number): boolean {
      if (expectedVersion !== undefined && expectedVersion !== this.sessionVersion) return false
      this.sessionVersion++
      this.accessToken = ''
      this.currentUser = null
      this.isLoading = false
      return true
    },
    async logout() {
      const version = this.sessionVersion
      try {
        if (this.accessToken) await logoutRequest()
      } finally {
        // 撤销失败仍完成本地退出，但不清除请求期间新建立的会话。
        if (this.clearAuth(version)) await onSessionEnd?.()
      }
    },
    async cancelAccount(currentPassword: string) {
      const version = this.sessionVersion
      await cancelRequest(currentPassword)
      if (this.clearAuth(version)) await onSessionEnd?.()
    },
    async changePassword(data: { oldPassword: string; newPassword: string }) {
      const version = this.sessionVersion
      await changePasswordRequest(data)
      if (this.clearAuth(version)) await onSessionEnd?.()
    },
    async login(credentials: LoginRequest): Promise<boolean> {
      this.clearAuth()
      const version = this.sessionVersion
      this.isLoading = true
      try {
        const response = await loginRequest(credentials)
        if (this.sessionVersion !== version) return false
        this.accessToken = response.accessToken
        await this.fetchCurrentUser(true)
        return this.sessionVersion === version && this.isAuthenticated
      } catch (error) {
        this.clearAuth(version)
        throw error
      } finally {
        if (this.sessionVersion === version) this.isLoading = false
      }
    },
    async fetchCurrentUser(duringLogin = false): Promise<CurrentUser> {
      const version = this.sessionVersion
      try {
        if (!this.accessToken) throw new Error('请先登录')
        const user = await getCurrentUser(duringLogin)
        if (this.sessionVersion === version) this.currentUser = user
        return user
      } catch (error) {
        // 已有会话的服务端/网络故障保留身份；登录临时状态失败则必须清理。
        // 普通401由统一拦截器清理，且版本检查避免影响后来的登录。
        if (duringLogin || !this.currentUser) this.clearAuth(version)
        throw error
      }
    }
  }
})
