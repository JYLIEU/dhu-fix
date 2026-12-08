import type { Router, RouteLocationNormalized, RouteLocationResolved } from 'vue-router'
import { ElMessage } from 'element-plus'
import type { useAuthStore } from '../stores/auth'

export const LOGIN_PATH = '/login'
type AuthStore = ReturnType<typeof useAuthStore>

function hasRouteAccess(route: RouteLocationNormalized | RouteLocationResolved, roles: string[]): boolean {
  return route.matched.every((record) => {
    const required = record.meta.roles
    return !Array.isArray(required) || required.some((role) => roles.includes(role))
  })
}

export function safeRedirect(router: Router, value: unknown, roles: string[]): string | null {
  if (typeof value !== 'string' || !value.startsWith('/') || value.startsWith('//')) return null
  try {
    const decoded = decodeURIComponent(value)
    if (decoded.startsWith('//') || /[\\\u0000-\u001f\u007f]/.test(value + decoded)) return null
    const route = router.resolve(value)
    if (route.matched.length === 0 || route.name === 'login' || route.path === LOGIN_PATH || !hasRouteAccess(route, roles)) return null
    return route.fullPath
  } catch {
    return null
  }
}

export function authenticatedDestination(router: Router, value: unknown, roles: string[]): string {
  return safeRedirect(router, value, roles)
    ?? safeRedirect(router, '/maintenance/tasks', roles)
    ?? safeRedirect(router, '/account/profile', roles)
    ?? '/'
}

export function installAuthGuard(router: Router, auth: AuthStore) {
  return router.beforeEach((to) => {
    if (to.name === 'login' || to.path === LOGIN_PATH) {
      if (auth.isAuthenticated) {
        return authenticatedDestination(router, to.query.redirect, auth.currentUser?.roles ?? [])
      }
      return true
    }
    if (to.matched.some((record) => record.meta.public === true)) return true
    if (!auth.isAuthenticated) return { path: LOGIN_PATH, query: { redirect: to.fullPath } }
    if (!hasRouteAccess(to, auth.currentUser?.roles ?? [])) {
      ElMessage.error('无权限访问此页面')
      return authenticatedDestination(router, undefined, auth.currentUser?.roles ?? [])
    }
    return true
  })
}
