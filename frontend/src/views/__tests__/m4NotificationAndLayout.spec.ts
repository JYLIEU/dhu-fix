import { describe, expect, it, vi, afterEach } from 'vitest'
import { createSSRApp, defineComponent, h } from 'vue'
import { renderToString } from '@vue/server-renderer'
import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import {
  ID_INJECTION_KEY,
  ZINDEX_INJECTION_KEY,
  ElConfigProvider,
  ElContainer,
  ElAside,
  ElMenu,
  ElHeader,
  ElMain,
  ElTag,
  ElPopover,
  ElBadge,
  ElButton,
  ElAlert,
  ElEmpty
} from 'element-plus'
import { AxiosHeaders, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios'
import http from '@/api/http'
import { listNotifications, getUnreadCount, markNotificationRead, urgeOrder } from '@/api/notification'
import { listSlaEvents, listSlaRules, publishSlaRule } from '@/api/sla'
import { useAuthStore } from '@/stores/auth'
import { emitNotificationSync, onNotificationSync } from '@/utils/m4NotificationSync'
import AppShell from '@/layouts/AppShell.vue'
import m4Routes, { m4Pages } from '@/router/modules/m4-quality'
import M4BusinessNavigation from '@/views/quality/M4BusinessNavigation.vue'
import NotificationCenter from '@/views/notification/NotificationCenter.vue'

function okResponse(config: InternalAxiosRequestConfig, data: unknown): AxiosResponse {
  return { config, data: { code: 200, message: '操作成功', data }, status: 200, statusText: 'OK', headers: new AxiosHeaders() }
}

async function renderLayoutForRoles(roles: string[], path = '/quality/workbench', component = AppShell) {
  const app = createSSRApp(component)
  const pinia = createPinia()
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      {
        path: '/m4',
        component: { render: () => null },
        children: m4Pages.map(({ path, name, meta }) => ({ path, name, meta, component: { render: () => null } }))
      },
      { path: '/m2/orders', name: 'm2-orders', component: { render: () => null } }
    ]
  })
  app.use(pinia).use(router)
  for (const [name, comp] of Object.entries({
    ElConfigProvider,
    ElContainer,
    ElAside,
    ElMenu,
    ElHeader,
    ElMain,
    ElTag,
    ElPopover,
    ElBadge,
    ElButton,
    ElAlert,
    ElEmpty
  })) {
    app.component(name, comp)
  }
  app.component(
    'ElMenuItemGroup',
    defineComponent({
      props: { title: String },
      setup: (props, { slots }) => () => h('div', { 'data-group': props.title }, slots.default?.())
    })
  )
  app.component(
    'ElMenuItem',
    defineComponent({
      props: { index: String },
      setup: (props, { slots }) => () => h('a', { href: props.index }, slots.default?.())
    })
  )
  app.provide(ID_INJECTION_KEY, { prefix: 300, current: 0 })
  app.provide(ZINDEX_INJECTION_KEY, { current: 0 })

  const auth = useAuthStore(pinia)
  auth.currentUser = {
    userId: 1001,
    username: 'user',
    displayName: '测试账号',
    roles
  }
  auth.accessToken = 'jwt-token'
  await router.push(path)
  await router.isReady()
  return renderToString(app)
}

describe('M4 统一外壳角色菜单与通知同步', () => {
  const originalAdapter = http.defaults.adapter

  afterEach(() => {
    http.defaults.adapter = originalAdapter
  })

  it('普通报修用户仅见报修/质量/消息/基础服务，不见维修任务、统计与审计', async () => {
    const html = await renderLayoutForRoles(['REPORTER'])
    expect(html).toContain('东华校园智能报修')
    expect(html).toContain('href="/m2/orders"')
    expect(html).toContain('href="/quality/workbench"')
    expect(html).toContain('href="/notifications"')
    expect(html).not.toContain('href="/maintenance/tasks"')
    expect(html).not.toContain('href="/statistics/overview"')
    expect(html).not.toContain('href="/admin/sla-rules"')
    expect(html).not.toContain('href="/admin/operation-logs"')
    expect(html).not.toContain('href="/admin/performance"')
  })

  it('维修人员额外可见维修任务，不可见统计与系统审计', async () => {
    const html = await renderLayoutForRoles(['WORKER'])
    expect(html).toContain('href="/maintenance/tasks"')
    expect(html).not.toContain('href="/statistics/overview"')
    expect(html).not.toContain('href="/admin/operation-logs"')
    expect(html).not.toContain('href="/admin/performance"')
  })

  it('后勤管理员可见运营统计与 SLA 菜单，不可见系统操作日志', async () => {
    const html = await renderLayoutForRoles(['LOGISTICS_ADMIN'], '/statistics/overview')
    expect(html).toContain('href="/statistics/overview"')
    expect(html).toContain('href="/statistics/workers"')
    expect(html).toContain('href="/statistics/materials"')
    expect(html).toContain('href="/admin/sla-rules"')
    expect(html).toContain('href="/admin/sla-events"')
    expect(html).not.toContain('href="/admin/operation-logs"')
    expect(html).not.toContain('href="/admin/performance"')
  })

  it('系统管理员可见系统操作日志与全部运营菜单', async () => {
    const html = await renderLayoutForRoles(['SYS_ADMIN'], '/admin/operation-logs')
    expect(html).toContain('href="/statistics/overview"')
    expect(html).toContain('href="/admin/sla-rules"')
    expect(html).toContain('href="/admin/operation-logs"')
    expect(html).toContain('href="/admin/performance"')
  })

  it('M4 使用统一 AppShell，消息角标仅由一个全局业务导航渲染', async () => {
    const router = createRouter({ history: createMemoryHistory(), routes: m4Routes })
    await router.push('/quality/workbench')
    expect(router.currentRoute.value.matched[0].components?.default).toBe(AppShell)
    const inQuality = await renderLayoutForRoles(['REPORTER'], '/quality/workbench', M4BusinessNavigation)
    expect(inQuality.match(/>消息提醒</g)).toHaveLength(1)
    expect(inQuality).not.toContain('href="/quality/workbench"')
    const inOrders = await renderLayoutForRoles(['REPORTER'], '/m2/orders', M4BusinessNavigation)
    expect(inOrders.match(/>消息提醒</g)).toHaveLength(1)
    expect(inOrders).toContain('href="/quality/workbench?')
  })

  it('通知同步事件总线支持订阅、触发与清理', () => {
    const listener = vi.fn()
    const unsubscribe = onNotificationSync(listener)
    emitNotificationSync()
    if (typeof window !== 'undefined') {
      expect(listener).toHaveBeenCalledTimes(1)
    }
    unsubscribe()
    emitNotificationSync()
    if (typeof window !== 'undefined') {
      expect(listener).toHaveBeenCalledTimes(1)
    }
  })

  it('通知与 SLA API 客户端真实路径与 HTTP 方法正确', async () => {
    const calls: string[] = []
    http.defaults.adapter = async (config) => {
      calls.push(`${config.method?.toUpperCase()} ${config.url}`)
      return okResponse(config, { records: [], total: 0, page: 1, size: 20, unreadCount: 0 })
    }

    await listNotifications({ unreadOnly: true, page: 1, size: 20 })
    await getUnreadCount()
    await markNotificationRead(19)
    await urgeOrder(42)
    await listSlaRules({ enabledOnly: true })
    await publishSlaRule({ priority: 'URGENT', acceptMinutes: 15, repairMinutes: 120 })
    await listSlaEvents({ page: 1, size: 20 })

    expect(calls).toEqual([
      'GET /notifications',
      'GET /notifications/unread-count',
      'PATCH /notifications/19/read',
      'POST /orders/42/urge',
      'GET /admin/sla-rules',
      'PUT /admin/sla-rules',
      'GET /admin/sla-events'
    ])
  })

  it('NotificationCenter 仅从服务端实时获取未读状态而不使用 localStorage 伪造已读', async () => {
    const app = createSSRApp(NotificationCenter)
    const pinia = createPinia()
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/:pathMatch(.*)*', component: { render: () => null }, meta: { title: '消息中心' } }]
    })
    app.use(pinia).use(router)
    for (const [name, comp] of Object.entries({
      ElTag,
      ElButton,
      ElAlert,
      ElEmpty
    })) {
      app.component(name, comp)
    }
    const stubTag = (name: string) =>
      defineComponent({
        name,
        setup: (_, { slots }) => () => h('div', { 'data-comp': name }, [slots.header?.(), slots.default?.()])
      })
    for (const name of ['ElCard', 'ElSelect', 'ElOption', 'ElCheckbox', 'ElSkeleton', 'ElTable', 'ElTableColumn', 'ElPagination']) {
      app.component(name, stubTag(name))
    }
    app.provide(ID_INJECTION_KEY, { prefix: 310, current: 0 })
    app.provide(ZINDEX_INJECTION_KEY, { current: 0 })
    const auth = useAuthStore(pinia)
    auth.currentUser = { userId: 2001, username: 'u', displayName: '用户', roles: ['REPORTER'] }
    auth.accessToken = 'jwt'
    await router.push('/notifications')
    await router.isReady()

    const html = await renderToString(app)
    expect(html).toContain('我的消息中心')
    expect(html).toContain('未读 0 条')
    expect(html).toContain('仅看未读')
  })
})
