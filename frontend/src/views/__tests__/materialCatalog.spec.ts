import { describe, expect, it } from 'vitest'
import { createSSRApp } from 'vue'
import { renderToString } from '@vue/server-renderer'
import { createPinia } from 'pinia'
import ElementPlus, { ID_INJECTION_KEY, ZINDEX_INJECTION_KEY } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import MaterialCatalog from '../inventory/MaterialCatalog.vue'

async function render(roles: string[]) {
  const app = createSSRApp(MaterialCatalog)
  const pinia = createPinia()
  app.use(pinia).use(ElementPlus)
  app.provide(ID_INJECTION_KEY, { prefix: 100, current: 0 })
  app.provide(ZINDEX_INJECTION_KEY, { current: 0 })
  const auth = useAuthStore(pinia)
  auth.currentUser = { userId: 2001, username: 'worker2001', displayName: '维修员2001', roles }
  auth.accessToken = 'test-memory'
  return renderToString(app)
}

describe('物料目录页面维护入口权限', () => {
  it('维修人员看不到新建物料和分类管理入口', async () => {
    const html = await render(['WORKER'])
    expect(html).toContain('仅低库存')
    expect(html).not.toContain('新建物料')
    expect(html).not.toContain('分类管理')
  })

  it('后勤管理员可以看到新建物料和分类管理入口', async () => {
    const html = await render(['LOGISTICS_ADMIN'])
    expect(html).toContain('新建物料')
    expect(html).toContain('分类管理')
  })

  it('系统管理员可以看到新建物料和分类管理入口', async () => {
    const html = await render(['SYS_ADMIN'])
    expect(html).toContain('新建物料')
    expect(html).toContain('分类管理')
  })
})
