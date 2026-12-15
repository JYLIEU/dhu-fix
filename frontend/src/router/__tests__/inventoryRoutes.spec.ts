import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter, type Router, type RouteRecordRaw } from 'vue-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ElMessage } from 'element-plus'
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

let router: Router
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

describe('M3 根路径按角色分配默认首页', () => {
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

describe('M3 页面路由权限与后端接口角色对齐', () => {
  // meta.roles 与后端 RoleGuard 一致：维修任务/工作台仅 WORKER（requireWorker），
  // 物料目录/领用单/库存流水为 WORKER 与两类管理员（requireInventoryReader）。
  it.each([
    ['WORKER', '/maintenance/tasks', true],
    ['WORKER', '/maintenance/workspace/10', true],
    ['WORKER', '/inventory/materials', true],
    ['WORKER', '/inventory/requests', true],
    ['WORKER', '/inventory/stock', true],
    ['LOGISTICS_ADMIN', '/maintenance/tasks', false],
    ['LOGISTICS_ADMIN', '/maintenance/workspace/10', false],
    ['LOGISTICS_ADMIN', '/inventory/materials', true],
    ['LOGISTICS_ADMIN', '/inventory/requests', true],
    ['LOGISTICS_ADMIN', '/inventory/stock', true],
    ['SYS_ADMIN', '/maintenance/tasks', false],
    ['SYS_ADMIN', '/maintenance/workspace/10', false],
    ['SYS_ADMIN', '/inventory/materials', true],
    ['SYS_ADMIN', '/inventory/stock', true],
    ['REPORTER', '/maintenance/tasks', false],
    ['REPORTER', '/maintenance/workspace/10', false],
    ['REPORTER', '/inventory/materials', false],
    ['REPORTER', '/inventory/requests', false],
    ['REPORTER', '/inventory/stock', false]
  ])('%s 直接访问 %s 应%s', async (role, path, allowed) => {
    signIn([role])
    await router.push(path)
    const current = router.currentRoute.value.path
    if (allowed) {
      expect(current).toBe(path)
      expect(ElMessage.error).not.toHaveBeenCalled()
    } else {
      expect(current).not.toBe(path)
      expect(ElMessage.error).toHaveBeenCalledWith('无权限访问此页面')
    }
  })
})
