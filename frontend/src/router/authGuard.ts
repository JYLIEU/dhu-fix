import type { Router, RouteLocationNormalized, RouteLocationResolved } from 'vue-router'
import { ElMessage } from 'element-plus'
import type { useAuthStore } from '../stores/auth'

export const LOGIN_PATH = '/login'
const NOT_FOUND_ROUTE_NAME = 'not-found'
type AuthStore = ReturnType<typeof useAuthStore>

function hasRouteAccess(route: RouteLocationNormalized | RouteLocationResolved, roles: string[]): boolean {
  // M3 task API requires WORKER even though its route has no roles metadata.
  if (route.name === 'maintenance-tasks' && !roles.includes('WORKER')) return false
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
    // 注册全局catch-all后，未知路径也会有matched记录，因此必须显式排除404路由。
    if (
      route.matched.length === 0
      || route.name === NOT_FOUND_ROUTE_NAME
      || route.name === 'login'
      || route.path === LOGIN_PATH
      || !hasRouteAccess(route, roles)
    ) return null

    return route.fullPath
  } catch {
    return null
  }
}

export function authenticatedDestination(router: Router, value: unknown, roles: string[]): string {
  const redirect = safeRedirect(router, value, roles)
  if (redirect) return redirect

  // 与 M3 根路由保持相同的多角色优先级。
  let home = '/account/profile'
  if (roles.includes('WORKER')) home = '/maintenance/tasks'
  else if (roles.includes('LOGISTICS_ADMIN') || roles.includes('SYS_ADMIN')) home = '/statistics/overview'
  else if (roles.includes('REPORTER')) home = '/m2/orders'

  return safeRedirect(router, home, roles) ?? safeRedirect(router, '/account/profile', roles) ?? '/'
}

export function installAuthGuard(router: Router, auth: AuthStore) {
  return router.beforeEach((to) => {
    if (to.name === 'login' || to.path === LOGIN_PATH) {
      if (auth.isAuthenticated) {
        return authenticatedDestination(router, to.query.redirect, auth.currentUser?.roles ?? [])
      }
      return true
    }

    // 注册、登录及404均允许匿名访问；未知地址应展示404，而不是被误判为受保护业务页。
    if (to.matched.some((record) => record.meta.public === true)) return true

    if (!auth.isAuthenticated) return { path: LOGIN_PATH, query: { redirect: to.fullPath } }

    if (to.name === 'm1-entry') {
      const roles = auth.currentUser?.roles ?? []
      const manage = !roles.includes('WORKER') && roles.includes('SYS_ADMIN')
      const path = manage && safeRedirect(router, '/admin/system/users', roles)
        ? '/admin/system/users' : '/account/profile'
      return { path, query: to.query, hash: to.hash }
    }

    if (!hasRouteAccess(to, auth.currentUser?.roles ?? [])) {
      ElMessage.error('无权限访问此页面')
      return authenticatedDestination(router, undefined, auth.currentUser?.roles ?? [])
    }

    return true
  })
}
