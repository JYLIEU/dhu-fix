import { describe, expect, it, vi, beforeEach } from 'vitest'
import { createSSRApp } from 'vue'
import { renderToString } from '@vue/server-renderer'
import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import ElementPlus, { ID_INJECTION_KEY, ZINDEX_INJECTION_KEY } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { listMaterialRequests, listMaterials } from '@/api/inventory'
import MaterialRequests from '../inventory/MaterialRequests.vue'

vi.mock('@/api/inventory', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/api/inventory')>()
  return { ...actual, listMaterialRequests: vi.fn(), listMaterials: vi.fn() }
})

async function render(roles: string[]) {
  const app = createSSRApp(MaterialRequests)
  const pinia = createPinia()
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/:pathMatch(.*)*', component: { render: () => null } }]
  })
  app.use(pinia).use(router).use(ElementPlus)
  app.provide(ID_INJECTION_KEY, { prefix: 200, current: 0 })
  app.provide(ZINDEX_INJECTION_KEY, { current: 0 })
  const auth = useAuthStore(pinia)
  auth.currentUser = { userId: 2001, username: 'worker2001', displayName: '维修员2001', roles }
  auth.accessToken = 'test-memory'
  await router.push('/inventory/requests')
  await router.isReady()
  return renderToString(app)
}

describe('领用单页面新建入口权限', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(listMaterialRequests).mockResolvedValue({ records: [], total: 0, page: 1, size: 10 })
    vi.mocked(listMaterials).mockResolvedValue({ records: [], total: 0, page: 1, size: 100 })
  })

  it('后勤管理员看不到新建领用单入口', async () => {
    const html = await render(['LOGISTICS_ADMIN'])
    expect(html).toContain('全部状态')
    expect(html).not.toContain('新建领用单')
  })

  it('系统管理员看不到新建领用单入口', async () => {
    const html = await render(['SYS_ADMIN'])
    expect(html).toContain('全部状态')
    expect(html).not.toContain('新建领用单')
  })

  it('维修人员可以看到新建领用单入口', async () => {
    const html = await render(['WORKER'])
    expect(html).toContain('新建领用单')
  })
})
