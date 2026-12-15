import { describe, expect, it, vi, beforeEach } from 'vitest'
import { createSSRApp } from 'vue'
import { renderToString } from '@vue/server-renderer'
import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import ElementPlus, { ID_INJECTION_KEY, ZINDEX_INJECTION_KEY } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import {
  acceptOrder,
  completeRepair,
  declineOrder,
  getMyTask,
  uploadRepairPhoto
} from '@/api/maintenance'
import {
  createMaterialRequest,
  listMaterialRequests,
  listMaterials
} from '@/api/inventory'
import RepairWorkspace from '../RepairWorkspace.vue'

vi.mock('@/api/maintenance', () => ({
  getMyTask: vi.fn(),
  acceptOrder: vi.fn(),
  declineOrder: vi.fn(),
  completeRepair: vi.fn(),
  uploadRepairPhoto: vi.fn()
}))
vi.mock('@/api/inventory', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/api/inventory')>()
  return { ...actual, createMaterialRequest: vi.fn(), listMaterialRequests: vi.fn(), listMaterials: vi.fn() }
})

const task = {
  orderId: 40,
  orderNo: 'WX-2026-0040',
  title: '阀门渗水',
  priority: 'HIGH',
  status: 'PROCESSING',
  version: 3,
  repairRound: 2,
  categoryId: 1,
  locationId: 25,
  reporterId: 9001,
  workerId: 2001,
  deadline: '2026-12-17 18:00:00',
  phaseStartedAt: '2026-12-16 09:00:00',
  repairRecordId: 88,
  progress: 'PROCESSING',
  startedAt: '2026-12-16 09:05:00'
}

async function renderWorkspace(path: string, roles = ['WORKER']) {
  const app = createSSRApp(RepairWorkspace)
  const pinia = createPinia()
  const placeholder = { render: () => null }
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/maintenance/tasks', name: 'maintenance-tasks', component: placeholder, meta: { roles: ['WORKER'] } },
      { path: '/maintenance/workspace/:orderId', name: 'repair-workspace', component: placeholder, meta: { roles: ['WORKER'] } },
      { path: '/quality/workbench', name: 'quality-workbench', component: placeholder, meta: { roles: ['REPORTER', 'WORKER', 'LOGISTICS_ADMIN', 'SYS_ADMIN'] } },
      { path: '/m2/orders', name: 'm2-orders', component: placeholder },
      { path: '/admin/operation-logs', name: 'operation-logs', component: placeholder, meta: { roles: ['SYS_ADMIN'] } },
      { path: '/:pathMatch(.*)*', name: 'not-found', component: placeholder, meta: { title: '测试页' } }
    ]
  })
  app.use(pinia).use(router).use(ElementPlus)
  app.provide(ID_INJECTION_KEY, { prefix: 300, current: 0 })
  app.provide(ZINDEX_INJECTION_KEY, { current: 0 })
  const auth = useAuthStore(pinia)
  auth.currentUser = { userId: 2001, username: 'worker2001', displayName: '维修员甲', roles }
  auth.accessToken = 'test-memory'
  await router.push(path)
  await router.isReady()
  return renderToString(app)
}

function returnPathOf(html: string) {
  return /data-return-path="([^"]*)"/.exec(html)?.[1]?.replaceAll('&amp;', '&')
}

describe('维修工作台跨模块回链', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.mocked(getMyTask).mockResolvedValue(task)
    vi.mocked(listMaterialRequests).mockResolvedValue({ records: [], total: 0, page: 1, size: 50 })
    vi.mocked(listMaterials).mockResolvedValue({ records: [], total: 0, page: 1, size: 100 })
  })

  it('无 returnTo 时返回维修任务列表', async () => {
    const html = await renderWorkspace('/maintenance/workspace/40')
    expect(returnPathOf(html)).toBe('/maintenance/tasks')
    expect(html).toContain('维修工作台')
  })

  it('携带 M4 验收工作台 returnTo（含来源查询参数）时按原路返回', async () => {
    const returnTo = '/quality/workbench?orderId=40&repairRound=2&status=TO_ACCEPT&page=1&size=10'
    const html = await renderWorkspace(`/maintenance/workspace/40?returnTo=${encodeURIComponent(returnTo)}`)
    expect(returnPathOf(html)).toBe(returnTo)
    expect(html).toContain('维修工作台')
    expect(acceptOrder).not.toHaveBeenCalled()
  })

  it('returnTo 指向其他站内业务页时同样可用', async () => {
    const html = await renderWorkspace('/maintenance/workspace/40?returnTo=%2Fm2%2Forders%3Fpage%3D2')
    expect(returnPathOf(html)).toBe('/m2/orders?page=2')
  })

  it('非法 returnTo 回落任务列表', async () => {
    for (const invalid of ['//evil.example', '/%2f%2fevil.example', 'https://evil.example', '/nonexistent-page']) {
      const html = await renderWorkspace(`/maintenance/workspace/40?returnTo=${encodeURIComponent(invalid)}`)
      expect(returnPathOf(html)).toBe('/maintenance/tasks')
    }
  })

  it('越权 returnTo 回落任务列表', async () => {
    const html = await renderWorkspace('/maintenance/workspace/40?returnTo=%2Fadmin%2Foperation-logs')
    expect(returnPathOf(html)).toBe('/maintenance/tasks')
  })

  it('returnTo 指向当前工作台自身时不原地打转', async () => {
    const self = '/maintenance/workspace/40?returnTo=%2Fquality%2Fworkbench'
    const html = await renderWorkspace(`/maintenance/workspace/40?returnTo=${encodeURIComponent(self)}`)
    expect(returnPathOf(html)).toBe('/maintenance/tasks')
  })
})
