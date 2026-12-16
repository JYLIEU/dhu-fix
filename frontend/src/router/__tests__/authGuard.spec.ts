import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter, type Router, type RouteRecordRaw } from 'vue-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '../../stores/auth'
import { authenticatedDestination, installAuthGuard, safeRedirect } from '../authGuard'
import m3Routes from '../inventory.routes'
import m2Routes from '../modules/m2-workorder'
import m4Routes from '../modules/m4-quality'
import m1Routes from '../modules/m1-auth'
import systemRoutes from '../modules/m1-system'
import notFoundRoutes from '../modules/not-found'

vi.mock('element-plus', () => ({ ElMessage: { error: vi.fn() } }))

// 保留真实模块的路径、redirect、roles，仅将组件替换为无需 DOM 的测试组件。
function routeStubs(routes: RouteRecordRaw[]): RouteRecordRaw[] {
  return routes.map((route) => ({
    ...route,
    component: { render: () => null },
    children: route.children ? routeStubs(route.children) : undefined
  }) as RouteRecordRaw)
}

describe('统一认证守卫、404兜底与站内回跳', () => {
  let router: Router
  let auth: ReturnType<typeof useAuthStore>

  beforeEach(() => {
    vi.clearAllMocks()
    auth = useAuthStore(createPinia())
    router = createRouter({
      history: createMemoryHistory(),
      routes: [
        ...routeStubs(m1Routes),
        ...routeStubs(systemRoutes),
        ...routeStubs(m3Routes),
        ...routeStubs(m4Routes),
        ...routeStubs(m2Routes),
        ...routeStubs(notFoundRoutes),
        { path: '/public-info', component: { render: () => null }, meta: { public: true } }
      ]
    })
    installAuthGuard(router, auth)
  })

  it.each(['SYS_ADMIN', 'LOGISTICS_ADMIN', 'REPORTER'])('rejects stale task redirects for %s', async role => {
    signIn([role])
    const home = role === 'REPORTER' ? '/m2/orders' : '/statistics/overview'
    await router.push('/login?redirect=/maintenance/tasks')
    expect(router.currentRoute.value.path).toBe(home)
    await router.push('/maintenance/tasks')
    expect(router.currentRoute.value.path).toBe(home)
  })

  it.each(['SYS_ADMIN', 'LOGISTICS_ADMIN', 'REPORTER', 'WORKER'])('account management access for %s', async role => {
    signIn([role])
    await router.push('/admin/system/users')
    expect(router.currentRoute.value.name === 'system-users').toBe(role === 'SYS_ADMIN')
  })

  it.each(['/account/profile', '/account/security', '/admin/system/users', '/admin/system/directory'])(
    'M1 子页面在公共外壳和内容容器内渲染 %s', async path => {
      signIn(['SYS_ADMIN'])
      await router.push(path)
      expect(router.currentRoute.value.matched.map(record => record.path)).toEqual(['/m1', '/m1', path])
    }
  )

  function signIn(roles = ['REPORTER']) {
    auth.accessToken = 'test-memory-token'
    auth.currentUser = { userId: 2001, username: 'user', displayName: '用户', roles }
  }

  it('匿名可访问登录页、显式公开路由及未知地址404', async () => {
    await router.push('/login')
    expect(router.currentRoute.value.name).toBe('login')

    await router.push('/public-info')
    expect(router.currentRoute.value.path).toBe('/public-info')

    await router.push('/unknown-anonymous-page?from=direct')
    expect(router.currentRoute.value.name).toBe('not-found')
    expect(router.currentRoute.value.fullPath).toBe('/unknown-anonymous-page?from=direct')
  })

  it('已登录用户访问未知地址仍显示404，不触发登录重定向', async () => {
    signIn()
    await router.push('/unknown-authenticated-page')
    expect(router.currentRoute.value.name).toBe('not-found')
    expect(router.currentRoute.value.path).toBe('/unknown-authenticated-page')
  })

  it('注册公开，个人信息和图片上传要求完整登录态', async () => {
    await router.push('/register')
    expect(router.currentRoute.value.name).toBe('register')

    for (const path of ['/account/profile', '/account/security', '/files/upload']) {
      await router.push(path)
      expect(router.currentRoute.value.path).toBe('/login')
      expect(router.currentRoute.value.query.redirect).toBe(path)
    }
  })

  it('普通用户可用个人页，但不能访问文件测试及管理员目录', async () => {
    signIn()
    await router.push('/account/profile')
    expect(router.currentRoute.value.path).toBe('/account/profile')

    await router.push('/files/upload')
    expect(router.currentRoute.value.path).not.toBe('/files/upload')

    await router.push('/admin/system/directory')
    expect(router.currentRoute.value.path).not.toBe('/admin/system/directory')
  })

  it('未登录业务访问保存完整站内回跳', async () => {
    await router.push('/maintenance/workspace/42?tab=records#photos')
    expect(router.currentRoute.value.path).toBe('/login')
    expect(router.currentRoute.value.query.redirect).toBe('/maintenance/workspace/42?tab=records#photos')
  })

  it('只有临时Token仍不能访问业务页面', async () => {
    auth.accessToken = 'temporary'
    await router.push('/maintenance/tasks')
    expect(router.currentRoute.value.path).toBe('/login')
  })

  it('身份建立后登录页按安全回跳进入原页面', async () => {
    await router.push('/login?redirect=' + encodeURIComponent('/maintenance/workspace/42?tab=records'))
    signIn(['WORKER'])
    await router.replace('/login?redirect=' + encodeURIComponent('/maintenance/workspace/42?tab=records'))
    // 对当前相同地址replace不会再次运行守卫，使用页面提交同一目标解析方法。
    await router.replace(authenticatedDestination(router, router.currentRoute.value.query.redirect, auth.currentUser!.roles))
    expect(router.currentRoute.value.fullPath).toBe('/maintenance/workspace/42?tab=records')
  })

  it.each([
    { roles: ['WORKER'], home: '/maintenance/tasks' },
    { roles: ['REPORTER'], home: '/m2/orders' },
    { roles: ['LOGISTICS_ADMIN'], home: '/statistics/overview' },
    { roles: ['SYS_ADMIN'], home: '/statistics/overview' },
    { roles: ['UNKNOWN'], home: '/account/profile' },
    { roles: [], home: '/account/profile' },
    { roles: ['REPORTER', 'SYS_ADMIN'], home: '/statistics/overview' },
    { roles: ['SYS_ADMIN', 'WORKER'], home: '/maintenance/tasks' }
  ])('登录页按 $roles 跳转至 $home', async ({ roles, home }) => {
    signIn(roles)
    await router.push('/login')
    expect(router.currentRoute.value.path).toBe(home)
  })

  it.each([
    [['REPORTER'], '/account/profile'],
    [['WORKER'], '/account/profile'],
    [['LOGISTICS_ADMIN'], '/account/profile'],
    [['SYS_ADMIN'], '/admin/system/users'],
    [['SYS_ADMIN', 'WORKER'], '/account/profile'],
    [['REPORTER', 'SYS_ADMIN'], '/admin/system/users']
  ] as [string[], string][])('M1 入口按角色选择页面 %j', async (roles, path) => {
    signIn(roles)
    await router.push('/m1?returnTo=/notifications')
    expect(router.currentRoute.value.path).toBe(path)
    expect(router.currentRoute.value.query.returnTo).toBe('/notifications')
  })

  it.each(['REPORTER', 'WORKER', 'LOGISTICS_ADMIN'])('%s 无法直接进入两个管理页面', async role => {
    signIn([role])
    for (const path of ['/admin/system/users', '/admin/system/directory']) {
      await router.push(path)
      expect(router.currentRoute.value.path).toBe(role === 'WORKER' ? '/maintenance/tasks' : role === 'REPORTER' ? '/m2/orders' : '/statistics/overview')
    }
  })

  it('匿名进入 M1 登录后按实际角色落地', async () => {
    await router.push('/m1')
    expect(router.currentRoute.value.fullPath).toBe('/login?redirect=/m1')
    signIn(['SYS_ADMIN'])
    await router.push(String(router.currentRoute.value.query.redirect))
    expect(router.currentRoute.value.path).toBe('/admin/system/users')
  })

  it('账户设置入口进入首页，合法业务回跳优先于默认首页', async () => {
    signIn()
    await router.push('/m1?returnTo=/inventory/materials')
    expect(router.currentRoute.value.path).toBe('/account/profile')
    expect(router.currentRoute.value.query.returnTo).toBe('/inventory/materials')
    expect(authenticatedDestination(router, '/quality/workbench', ['REPORTER'])).toBe('/quality/workbench')
    expect(authenticatedDestination(router, '/maintenance/tasks', ['WORKER'])).toBe('/maintenance/tasks')
  })

  it('登录页尾斜线同样避免已登录用户留在登录页', async () => {
    signIn()
    await router.push('/login/')
    expect(router.currentRoute.value.path).toBe('/m2/orders')
  })

  it.each([
    'https://evil.example', '//evil.example', 'javascript:alert(1)', 'data:text/html,example',
    '/\\evil.example', '/%5cevil.example', '/%2f%2fevil.example', '/quality/workbench%0a',
    '/login', '/login/', '/login?redirect=//evil.example', '/unknown-path', '/%ZZ'
  ])('拒绝不安全、未知或不存在的回跳 %s', (value) => {
    expect(safeRedirect(router, value, ['REPORTER'])).toBeNull()
  })

  it('未知路径不会被当作合法登录回跳，仍使用安全默认页面', async () => {
    signIn()
    expect(safeRedirect(router, '/not-a-real-route', ['REPORTER'])).toBeNull()
    expect(authenticatedDestination(router, '/not-a-real-route', ['REPORTER'])).toBe('/m2/orders')
  })

  it('拒绝多值query参数并保留合法站内路径', () => {
    expect(safeRedirect(router, ['/maintenance/tasks', '//evil.example'], ['REPORTER'])).toBeNull()
    expect(safeRedirect(router, '/maintenance/tasks?status=ASSIGNED', ['WORKER']))
      .toBe('/maintenance/tasks?status=ASSIGNED')
  })

  it('已登录访问含外部回跳的登录页仅进入安全默认页', async () => {
    signIn()
    await router.push({ path: '/login', query: { redirect: 'https://evil.example' } })
    expect(router.currentRoute.value.path).toBe('/m2/orders')
  })

  it('复用M4审计角色限制，REPORTER不得进入', async () => {
    signIn()
    await router.push('/admin/operation-logs')
    expect(router.currentRoute.value.path).toBe('/m2/orders')
    expect(ElMessage.error).toHaveBeenCalledWith('无权限访问此页面')
    expect(auth.isAuthenticated).toBe(true)
  })

  it('SYS_ADMIN可进入M4审计页面', async () => {
    signIn(['SYS_ADMIN'])
    await router.push('/admin/operation-logs')
    expect(router.currentRoute.value.path).toBe('/admin/operation-logs')
  })

  it('安全回跳也校验已有roles，不绕过页面权限', () => {
    expect(safeRedirect(router, '/admin/operation-logs', ['REPORTER'])).toBeNull()
    expect(safeRedirect(router, '/admin/operation-logs', ['SYS_ADMIN'])).toBe('/admin/operation-logs')
  })

  it('M3已声明库存页权限，REPORTER被拦截并提示', async () => {
    signIn(['REPORTER'])
    await router.push('/inventory/materials')
    expect(router.currentRoute.value.path).not.toBe('/inventory/materials')
    expect(ElMessage.error).toHaveBeenCalledWith('无权限访问此页面')
  })

  it('新增M1维护页拒绝普通用户', async () => {
    signIn(['REPORTER'])
    await router.push('/admin/system/directory')
    expect(router.currentRoute.value.path).toBe('/m2/orders')
    expect(ElMessage.error).toHaveBeenCalledWith('无权限访问此页面')
  })

  it('SYS_ADMIN可访问新增M1维护页', async () => {
    signIn(['SYS_ADMIN'])
    await router.push('/admin/system/directory')
    expect(router.currentRoute.value.name).toBe('system-directory')
  })

  it('文件测试仅管理员可达，旧基础服务首页兼容跳个人信息', async () => {
    signIn(['SYS_ADMIN'])
    await router.push('/files/upload')
    expect(router.currentRoute.value.path).toBe('/files/upload')

    await router.push('/m1/home')
    expect(router.currentRoute.value.path).toBe('/account/profile')
  })

  it('刷新后新的空store会重新要求登录', async () => {
    signIn()
    await router.push('/maintenance/tasks')
    const fresh = useAuthStore(createPinia())
    const refreshedRouter = createRouter({
      history: createMemoryHistory(),
      routes: [
        ...routeStubs(m1Routes),
        ...routeStubs(systemRoutes),
        ...routeStubs(m3Routes),
        ...routeStubs(m4Routes),
        ...routeStubs(notFoundRoutes)
      ]
    })
    installAuthGuard(refreshedRouter, fresh)
    await refreshedRouter.push('/maintenance/tasks')
    expect(refreshedRouter.currentRoute.value.path).toBe('/login')
  })
})
