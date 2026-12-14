import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter, type RouteRecordRaw } from 'vue-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { useAuthStore } from '../../stores/auth'
import { installAuthGuard } from '../authGuard'
import m3Routes from '../inventory.routes'
import m2Routes from '../modules/m2-workorder'
import m4Routes from '../modules/m4-quality'
import systemRoutes from '../modules/m1-system'
import authRoutes from '../modules/m1-auth'
import notFoundRoutes from '../modules/not-found'

vi.mock('element-plus', () => ({ ElMessage: { error: vi.fn() } }))

// 与 authGuard.spec 一致：保留真实路径/redirect/roles，仅替换组件避免 DOM 依赖。
function routeStubs(routes: RouteRecordRaw[]): RouteRecordRaw[] {
  return routes.map((route) => ({
    ...route,
    component: { render: () => null },
    children: route.children ? routeStubs(route.children) : undefined
  })) as RouteRecordRaw[]
}

describe('M3 根路径按角色分配默认首页', () => {
  let router: ReturnType<typeof createRouter>
  let auth: ReturnType<typeof useAuthStore>

  beforeEach(() => {
    vi.clearAllMocks()
    auth = useAuthStore(createPinia())
    router = createRouter({
      history: createMemoryHistory(),
      routes: [
        ...routeStubs(authRoutes),
        ...routeStubs(systemRoutes),
        ...routeStubs(m3Routes),
        ...routeStubs(m4Routes),
        ...routeStubs(m2Routes),
        ...routeStubs(notFoundRoutes)
      ]
    })
    installAuthGuard(router, auth)
  })

  function signIn(roles: string[]) {
    auth.accessToken = 'test-memory-token'
    auth.currentUser = { userId: 2001, username: 'user', displayName: '用户', roles }
  }

  it.each([
    [['WORKER'], '/maintenance/tasks'],
    [['WORKER', 'REPORTER'], '/maintenance/tasks'],
    [['REPORTER'], '/m2/orders'],
    [['LOGISTICS_ADMIN'], '/statistics/overview'],
    [['SYS_ADMIN'], '/statistics/overview']
  ])('角色 %s 登录后进入 %s', async (roles, expected) => {
    signIn(roles)
    await router.push('/')
    expect(router.currentRoute.value.path).toBe(expected)
  })

  it('未登录访问根路径由认证守卫送往登录页', async () => {
    await router.push('/')
    expect(router.currentRoute.value.path).toBe('/login')
  })
})
