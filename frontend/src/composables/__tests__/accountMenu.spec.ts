import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useAuthStore, configureAuthNavigation } from '../../stores/auth'
import { useAccountMenu } from '../useAccountMenu'
import { logout } from '../../api/auth'
const router = vi.hoisted(() => ({ push: vi.fn(), replace: vi.fn(), currentRoute: { value: { fullPath: '' } } }))
vi.mock('vue-router', () => ({ useRouter: () => router }))
vi.mock('../../api/auth', () => ({ logout: vi.fn(), login: vi.fn(), getCurrentUser: vi.fn(), changePassword: vi.fn() }))
beforeEach(() => {
  vi.resetAllMocks(); setActivePinia(createPinia())
  router.currentRoute.value.fullPath = ''
  const auth = useAuthStore(); auth.accessToken = 'test-memory'; auth.currentUser = { userId: 9, username: 'user', displayName: '用户', roles: ['REPORTER'] }
  configureAuthNavigation(async () => { await router.replace('/login') })
})
describe('公共用户菜单交互', () => {
  it('从原业务区域进入个人信息时携带可返回的站内位置', async () => {
    router.currentRoute.value.fullPath = '/quality/workbench?orderId=7'
    await useAccountMenu().command('profile')
    expect(router.push).toHaveBeenCalledWith({ path: '/account/profile', query: { returnTo: '/quality/workbench?orderId=7' } })
  })
  it.each(['/admin/sla-rules', '/admin/sla-events?status=OPEN', '/admin/operation-logs#latest'])('从M4管理路由 %s 进入账号页时保留 returnTo', async (fullPath) => {
    router.currentRoute.value.fullPath = fullPath
    await useAccountMenu().command('security')
    expect(router.push).toHaveBeenCalledWith({ path: '/account/security', query: { returnTo: fullPath } })
  })
  it.each(['/admin/system/directory', 'https://evil.example/admin/sla-rules', '//evil.example/quality'])('从非业务返回路由 %s 进入账号页时拒绝携带 returnTo', async (fullPath) => {
    router.currentRoute.value.fullPath = fullPath
    await useAccountMenu().command('profile')
    expect(router.push).toHaveBeenCalledWith('/account/profile')
  })
  it.each([['profile', '/account/profile'], ['security', '/account/security']])('导航%s保持登录态', async (command, path) => {
    await useAccountMenu().command(command); expect(router.push).toHaveBeenCalledWith(path); expect(useAuthStore().isAuthenticated).toBe(true)
  })
  it('切换账号仅清内存并进入登录，不假称服务端撤销', async () => {
    await useAccountMenu().command('switch'); expect(logout).not.toHaveBeenCalled()
    expect(useAuthStore().isAuthenticated).toBe(false); expect(router.replace).toHaveBeenCalledWith('/login')
  })
  it('退出调用既有服务端接口后清内存并跳转', async () => {
    vi.mocked(logout).mockResolvedValue(); await useAccountMenu().command('logout')
    expect(logout).toHaveBeenCalledTimes(1); expect(useAuthStore().accessToken).toBe(''); expect(router.replace).toHaveBeenCalledWith('/login')
  })
  it('服务端退出失败仍清本地，按钮恢复', async () => {
    vi.mocked(logout).mockRejectedValue(new Error('network')); const menu = useAccountMenu(); await menu.command('logout')
    expect(useAuthStore().isAuthenticated).toBe(false); expect(router.replace).toHaveBeenCalledWith('/login'); expect(menu.busy.value).toBe(false)
  })
  it('退出处理中忽略重复操作和切换', async () => {
    let finish!: () => void
    vi.mocked(logout).mockImplementation(() => new Promise(resolve => { finish = resolve }))
    const menu = useAccountMenu(), pending = menu.command('logout'); await menu.command('logout'); await menu.command('switch')
    expect(logout).toHaveBeenCalledTimes(1); expect(menu.busy.value).toBe(true); finish(); await pending; expect(menu.busy.value).toBe(false)
  })
  it('未知命令不能导航外部或改变身份', async () => {
    await useAccountMenu().command('https://evil.example'); expect(router.push).not.toHaveBeenCalled(); expect(useAuthStore().isAuthenticated).toBe(true)
  })
})
