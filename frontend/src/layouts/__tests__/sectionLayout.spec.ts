import { describe, expect, it } from 'vitest'
import { createSSRApp, h } from 'vue'
import { renderToString } from '@vue/server-renderer'
import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter, RouterView } from 'vue-router'
import ElementPlus, { ID_INJECTION_KEY, ZINDEX_INJECTION_KEY } from 'element-plus'
import { useAuthStore } from '../../stores/auth'
import SectionLayout from '../SectionLayout.vue'

// 用 SSR 验证真实布局嵌套：侧栏一级入口下的二级 tab 与子页面 router-view 是否都正常渲染。
const page = (text: string) => ({ render: () => h('p', text) })

async function renderAt(path: string, roles: string[]) {
  const app = createSSRApp({ render: () => h(RouterView) })
  const pinia = createPinia()
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{
      path: '/m2',
      component: { render: () => h(RouterView) },
      children: [{
        path: '',
        component: SectionLayout,
        children: [
          { path: 'orders', component: page('ORDER_LIST_PAGE') },
          { path: 'orders/create', component: page('CREATE_PAGE') },
          { path: 'orders/:orderId', component: page('DETAIL_PAGE') },
          { path: 'review', component: page('REVIEW_PAGE') },
          { path: 'dispatch', component: page('DISPATCH_PAGE') },
          { path: 'claim', component: page('CLAIM_PAGE') }
        ]
      }]
    }]
  })
  app.use(pinia).use(router).use(ElementPlus)
  app.provide(ID_INJECTION_KEY, { prefix: 100, current: 0 })
  app.provide(ZINDEX_INJECTION_KEY, { current: 0 })
  const auth = useAuthStore(pinia)
  auth.currentUser = { userId: 26, username: 'u', displayName: '用户', roles }
  auth.accessToken = 'test-memory'
  await router.push(path)
  await router.isReady()
  return renderToString(app)
}

describe('M2 工单列表在二级导航下仍然可达', () => {
  it('报修人在 /m2/orders 看到工单列表 tab 与列表页面', async () => {
    const html = await renderAt('/m2/orders', ['REPORTER'])
    expect(html).toContain('工单列表')
    expect(html).toContain('在线报修')
    expect(html).toContain('ORDER_LIST_PAGE')
    expect(html).not.toContain('工单审核')
  })

  it('维修人员在 /m2/orders 看到工单列表 tab 与列表页面', async () => {
    const html = await renderAt('/m2/orders', ['WORKER'])
    expect(html).toContain('工单列表')
    expect(html).toContain('维修任务')
    expect(html).toContain('抢单大厅')
    expect(html).toContain('物料目录')
    expect(html).toContain('ORDER_LIST_PAGE')
  })

  it('管理员在 /m2/orders 看到报修工单、工单审核、派单调度与验收与评价 tab 及列表页面', async () => {
    const html = await renderAt('/m2/orders', ['LOGISTICS_ADMIN'])
    expect(html).toContain('报修工单')
    expect(html).toContain('工单审核')
    expect(html).toContain('派单调度')
    expect(html).toContain('验收与评价')
    expect(html).toContain('ORDER_LIST_PAGE')
  })

  it('工单详情页仍归属工单列表 tab，且渲染详情内容', async () => {
    const html = await renderAt('/m2/orders/7', ['REPORTER'])
    expect(html).toContain('工单列表')
    expect(html).toContain('DETAIL_PAGE')
  })

  it('在线报修页渲染表单且保留二级导航', async () => {
    const html = await renderAt('/m2/orders/create', ['REPORTER'])
    expect(html).toContain('工单列表')
    expect(html).toContain('CREATE_PAGE')
  })
})
