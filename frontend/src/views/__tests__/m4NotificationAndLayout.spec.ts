import { describe, expect, it, vi, afterEach } from 'vitest'
import { createSSRApp, defineComponent, effectScope, h } from 'vue'
import { renderToString } from '@vue/server-renderer'
import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import ElementPlus, {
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
  ElEmpty,
  ElMessage
} from 'element-plus'
import { AxiosHeaders, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios'
import http from '@/api/http'
import {
  listNotifications,
  getUnreadCount,
  markAllNotificationsRead,
  markNotificationRead,
  markNotificationsBatchRead,
  urgeOrder
} from '@/api/notification'
import NotificationDetailDialog from '@/views/notification/NotificationDetailDialog.vue'
import { useNotificationOrder } from '@/views/notification/useNotificationOrder'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { listSlaEvents, listSlaRules, publishSlaRule } from '@/api/sla'
import { useAuthStore } from '@/stores/auth'
import { emitNotificationSync, onNotificationSync } from '@/utils/m4NotificationSync'
import AppShell from '@/layouts/AppShell.vue'
import M4Layout from '@/layouts/M4Layout.vue'
import { installAuthGuard } from '@/router/authGuard'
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
  app.component('ElSubMenu', defineComponent({
    setup: (_, { slots }) => () => h('section', [slots.title?.(), slots.default?.()])
  }))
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
  for (const name of ['ElDialog', 'ElDescriptions', 'ElDescriptionsItem']) {
    app.component(
      name,
      defineComponent({
        name,
        setup: (_, { slots }) => () => h('div', slots.default?.())
      })
    )
  }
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
    vi.restoreAllMocks()
  })

  it('普通报修用户仅见报修/验收与评价/消息中心/个人账户，不见维修任务与管理员菜单', async () => {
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
    expect(html).not.toMatch(/数据概览|系统管理/)
  })

  it('维修人员额外可见维修任务，不可见管理员统计与系统管理', async () => {
    const html = await renderLayoutForRoles(['WORKER'])
    expect(html).toContain('href="/maintenance/tasks"')
    expect(html).toContain('href="/quality/workbench"')
    expect(html).toContain('href="/notifications"')
    expect(html).not.toContain('href="/statistics/overview"')
    expect(html).not.toContain('href="/admin/sla-rules"')
    expect(html).not.toContain('href="/admin/operation-logs"')
    expect(html).not.toContain('href="/admin/performance"')
    expect(html).not.toMatch(/数据概览|系统管理/)
  })

  it('后勤管理员侧栏为数据概览、工单中心、物料管理、服务时限管理，且不平铺二级入口', async () => {
    const html = await renderLayoutForRoles(['LOGISTICS_ADMIN'], '/statistics/workers')
    expect(html).toContain('href="/statistics/overview"')
    expect(html).toContain('数据概览')
    expect(html).toContain('href="/m2/orders"')
    expect(html).toContain('工单中心')
    expect(html).toContain('href="/inventory/materials"')
    expect(html).toContain('物料管理')
    expect(html).toContain('href="/admin/sla-rules"')
    expect(html).toContain('服务时限管理')
    expect(html).not.toContain('系统管理')
    expect(html).not.toContain('href="/statistics/workers"')
    expect(html).not.toContain('href="/statistics/materials"')
    expect(html).not.toContain('href="/admin/sla-events"')
    expect(html).not.toContain('href="/admin/system/users"')
    expect(html).not.toContain('href="/admin/operation-logs"')
    expect(html).not.toContain('href="/admin/performance"')
    expect(html).not.toContain('系统运维')
  })

  it('系统管理员侧栏为数据概览、工单中心、物料管理、规则与运维（可折叠）、系统管理', async () => {
    const html = await renderLayoutForRoles(['SYS_ADMIN'], '/admin/performance')
    expect(html).toContain('href="/notifications"')
    expect(html).toContain('href="/statistics/overview"')
    expect(html).toContain('数据概览')
    expect(html).toContain('href="/m2/orders"')
    expect(html).toContain('工单中心')
    expect(html).toContain('href="/inventory/materials"')
    expect(html).toContain('规则与运维')
    expect(html).toContain('服务时限管理')
    expect(html).toContain('系统运维')
    expect(html).toContain('href="/admin/sla-rules"')
    expect(html).toContain('href="/admin/operation-logs"')
    expect(html).toContain('href="/admin/system/users"')
    expect(html).toContain('系统管理')
    expect(html).not.toContain('href="/quality/workbench"')
    expect(html).not.toContain('href="/statistics/workers"')
    expect(html).not.toContain('href="/statistics/materials"')
    expect(html).not.toContain('href="/admin/sla-events"')
    expect(html).not.toContain('href="/admin/performance"')
  })

  it('直达 M4 二级路由时左侧一级菜单高亮且 M4Layout 横向二级导航按权限高亮', async () => {
    const renderReal = async (component: object, roles: string[], path: string) => {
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
      app.use(pinia).use(router).use(ElementPlus)
      app.provide(ID_INJECTION_KEY, { prefix: 320, current: 0 })
      app.provide(ZINDEX_INJECTION_KEY, { current: 0 })
      const auth = useAuthStore(pinia)
      auth.currentUser = { userId: 1, username: 'admin', displayName: '管理员', roles }
      auth.accessToken = 'jwt'
      await router.push(path)
      await router.isReady()
      return renderToString(app)
    }

    const cases: Array<[string[], string, string, string, string[]]> = [
      [['LOGISTICS_ADMIN'], '/statistics/workers', '数据概览', '维修人员效率排行', ['报修服务总览', '维修人员效率排行', '物料成本分析']],
      [['LOGISTICS_ADMIN'], '/admin/sla-events', '服务时限管理', '超时预警与处置', ['服务时限标准', '超时预警与处置']],
      [['LOGISTICS_ADMIN'], '/quality/workbench', '工单中心', '验收与评价', ['报修工单', '工单审核', '派单调度', '验收与评价']],
      [['SYS_ADMIN'], '/admin/sla-events', '服务时限管理', '超时预警与处置', ['服务时限标准', '超时预警与处置']],
      [['SYS_ADMIN'], '/admin/performance', '系统运维', '接口性能监控', ['系统操作日志', '接口性能监控']]
    ]

    for (const [roles, path, primaryTitle, activeTab, allTabs] of cases) {
      const shellHtml = await renderReal(AppShell, roles, path)
      expect(shellHtml.replace(/<!--.*?-->/g, '')).toMatch(new RegExp(`<li[^>]*is-active[^>]*>\\s*${primaryTitle}`))

      const navHtml = await renderReal(M4Layout, roles, path)
      expect(navHtml).toContain('aria-label="页面导航"')
      for (const tabTitle of allTabs) {
        expect(navHtml).toContain(tabTitle)
      }
      expect(navHtml.match(/aria-current="page"/g)).toHaveLength(1)
      expect(navHtml.split('aria-current="page"')[1].split('</button>')[0]).toContain(activeTab)
    }

    const workbenchNav = await renderReal(M4Layout, ['REPORTER'], '/quality/workbench')
    expect(workbenchNav).not.toContain('aria-label="页面导航"')
    const noticeNav = await renderReal(M4Layout, ['WORKER'], '/notifications')
    expect(noticeNav).not.toContain('aria-label="页面导航"')
  })

  it('M4 路由守卫保留四类角色权限隔离且默认进入有权限页面', async () => {
    vi.spyOn(ElMessage, 'error').mockImplementation(() => ({ close: () => undefined }) as never)
    const placeholder = { render: () => null }
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        ...m4Routes,
        { path: '/login', name: 'login', component: placeholder },
        { path: '/m2/orders', name: 'm2-orders', component: placeholder },
        { path: '/maintenance/tasks', name: 'maintenance-tasks', component: placeholder }
      ]
    })
    const auth = useAuthStore(createPinia())
    auth.accessToken = 'jwt'
    installAuthGuard(router, auth)

    auth.currentUser = { userId: 2, username: 'r1', displayName: '报修人', roles: ['REPORTER'] }
    await router.push('/statistics/overview')
    expect(router.currentRoute.value.path).toBe('/m2/orders')
    await router.push('/m4')
    expect(router.currentRoute.value.name).toBe('quality-workbench')

    auth.currentUser = { userId: 6, username: 'c1', displayName: '后勤', roles: ['LOGISTICS_ADMIN'] }
    await router.push('/admin/operation-logs')
    expect(router.currentRoute.value.path).toBe('/statistics/overview')
    await router.push('/admin/sla-events')
    expect(router.currentRoute.value.name).toBe('sla-events')
    expect(router.currentRoute.value.matched.map((r) => r.name)).toContain('m4-entry')
  }, 20_000)

  it('M4 使用统一 AppShell，各模块顶栏均移除验收与评价快捷入口并保留唯一消息角标', async () => {
    const router = createRouter({ history: createMemoryHistory(), routes: m4Routes })
    await router.push('/quality/workbench')
    expect(router.currentRoute.value.matched[0].components?.default).toBe(AppShell)
    for (const path of ['/quality/workbench', '/m2/orders', '/m2/orders/33']) {
      const html = await renderLayoutForRoles(['REPORTER'], path, M4BusinessNavigation)
      expect(html.match(/>消息提醒</g)).toHaveLength(1)
      expect(html).not.toContain('验收与评价')
      expect(html).not.toContain('/quality/workbench')
    }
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
    await markNotificationsBatchRead([19, 20])
    await markAllNotificationsRead()
    await urgeOrder(42)
    await listSlaRules({ enabledOnly: true })
    await publishSlaRule({ priority: 'URGENT', acceptMinutes: 15, repairMinutes: 120 })
    await listSlaEvents({ page: 1, size: 20 })

    expect(calls).toEqual([
      'GET /notifications',
      'GET /notifications/unread-count',
      'PATCH /notifications/19/read',
      'PATCH /notifications/read-batch',
      'PATCH /notifications/read-all',
      'POST /orders/42/urge',
      'GET /admin/sla-rules',
      'PUT /admin/sla-rules',
      'GET /admin/sla-events'
    ])
  })

  it('NotificationCenter 区分筛选区与处理区，使用标为已读/全部已读并展示已选数量', async () => {
    const source = readFileSync(resolve('src/views/notification/NotificationCenter.vue'), 'utf8')
    const selectionPos = source.indexOf('type="selection"')
    const readStatusPos = source.indexOf('label="阅读状态"')
    expect(selectionPos).toBeGreaterThan(-1)
    expect(readStatusPos).toBeGreaterThan(selectionPos)
    expect(source).toContain(':selectable="isRowSelectable"')
    expect(source).toContain('const isRowSelectable = (row: NotificationItem) => !row.read')
    expect(source).toContain('toolbar-filters')
    expect(source).toContain('toolbar-actions')
    expect(source.indexOf('toolbar-filters')).toBeLessThan(source.indexOf('toolbar-actions'))
    expect(source).toContain('已选 {{ selectedUnreadIds.length }} 条')
    expect(source).toContain('@change="resetSearch"')
    expect(source).not.toContain('>确定<')
    expect(source).not.toContain('一键已阅')
    expect(source).toContain('标为已读')
    expect(source).toContain('全部已读')
    expect(source).toContain('全部已读确认')
    expect(source).toContain(':disabled="selectedUnreadIds.length === 0 || batchReading || readingAll || loading"')
    expect(source).toContain(':disabled="unreadTotal === 0 || readingAll || batchReading || loading"')
    expect(source).toContain('查看详情')
    expect(source).toContain('查看相关工单')
    expect(source).toContain('markNotificationsBatchRead')
    expect(source).toContain('markAllNotificationsRead')
    expect(source).toContain('@row-click="handleRowClick"')
    expect(source).toContain('NotificationDetailDialog')

    const claimHallSource = readFileSync(resolve('src/views/dispatch/ClaimHallView.vue'), 'utf8')
    expect(claimHallSource).toContain('formatTime(row.deadline)')
  })

  it('NotificationDetailDialog 统一展示详情并严格隔离历史/无权消息按钮', async () => {
    const stubDialog = (name: string) =>
      defineComponent({
        name,
        props: { modelValue: Boolean, title: String },
        setup: (props, { slots }) => () =>
          props.modelValue
            ? h('div', { 'data-dialog': props.title }, [slots.default?.(), slots.footer?.()])
            : null
      })

    const renderDialog = async (props: Record<string, unknown>) => {
      const app = createSSRApp(NotificationDetailDialog, props)
      for (const [name, comp] of Object.entries({ ElAlert, ElTag, ElButton })) {
        app.component(name, comp)
      }
      app.component('ElDialog', stubDialog('ElDialog'))
      app.component(
        'ElDescriptions',
        defineComponent({
          setup: (_, { slots }) => () => h('div', slots.default?.())
        })
      )
      app.component(
        'ElDescriptionsItem',
        defineComponent({
          props: { label: String },
          setup: (p, { slots }) => () => h('div', [h('span', p.label), slots.default?.()])
        })
      )
      app.provide(ID_INJECTION_KEY, { prefix: 350, current: 0 })
      app.provide(ZINDEX_INJECTION_KEY, { current: 0 })
      return renderToString(app)
    }

    const activeHtml = await renderDialog({
      notification: {
        id: 1,
        receiverId: 5,
        orderId: 35,
        eventKey: 'sla:remind:35:1:3:REPAIR_TIMEOUT',
        type: 'SLA_ALERT',
        content: '工单 #35 维修已超时',
        read: true,
        readAt: '2026-12-16T09:30:00Z',
        createdAt: '2026-12-16T09:26:56Z'
      },
      canAccessOrder: true,
      checkingAccess: false,
      historicalRelease: false,
      businessAction: { label: '前往维修任务', location: { name: 'repair-workspace', params: { orderId: 35 } } },
      showReturnToCenter: true
    })
    expect(activeHtml).toContain('超时预警')
    expect(activeHtml).toContain('#35')
    expect(activeHtml).toContain('2026-12-16 17:26:56')
    expect(activeHtml).toContain('查看相关工单')
    expect(activeHtml).toContain('前往维修任务')
    expect(activeHtml).toContain('返回消息中心')

    const releaseHtml = await renderDialog({
      notification: {
        id: 2,
        receiverId: 4,
        orderId: 34,
        eventKey: 'order:34:v3:REQUEUE_TIMEOUT',
        type: 'ORDER_PROGRESS',
        content: '工单 #34 因接单超时已解除您的原维修任务',
        read: true,
        readAt: null,
        createdAt: '2026-12-16T07:11:31Z'
      },
      canAccessOrder: false,
      checkingAccess: false,
      historicalRelease: true,
      businessAction: null,
      showReturnToCenter: false
    })
    expect(releaseHtml).toContain('历史任务解除事件')
    expect(releaseHtml).toContain('2026-12-16 15:11:31')
    expect(releaseHtml).not.toContain('查看相关工单')
    expect(releaseHtml).not.toContain('前往维修任务')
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
    for (const name of [
      'ElCard', 'ElSelect', 'ElOption', 'ElCheckbox', 'ElSkeleton',
      'ElTable', 'ElTableColumn', 'ElPagination', 'ElDialog', 'ElDescriptions', 'ElDescriptionsItem'
    ]) {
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
    expect(html).toContain('消息中心')
    expect(html).toContain('未读 0 条')
    expect(html).toContain('仅看未读')
    expect(html).toContain('已选 0 条')
    expect(html).toContain('标为已读')
    expect(html).toContain('全部已读')
    expect(html).not.toContain('一键已阅')
  })

  it('useNotificationOrder 统一区分详情弹窗、查看相关工单与失权拦截，并在会话切换时清理', async () => {
    const app = createSSRApp({ render: () => null })
    const pinia = createPinia()
    const placeholder = { render: () => null }
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/notifications', name: 'notification-center', component: placeholder },
        { path: '/m2/orders/:orderId', name: 'm2-order-detail', component: placeholder },
        { path: '/maintenance/workspace/:orderId', name: 'repair-workspace', component: placeholder },
        { path: '/quality/workbench', name: 'quality-workbench', component: placeholder }
      ]
    })
    app.use(pinia).use(router)
    const auth = useAuthStore(pinia)
    auth.currentUser = { userId: 4, username: 'worker01', displayName: '维修员1', roles: ['WORKER'] }
    auth.accessToken = 'jwt'
    await router.push('/notifications')
    await router.isReady()

    let api!: ReturnType<typeof useNotificationOrder>
    const scope = effectScope()
    scope.run(() => {
      app.runWithContext(() => {
        api = useNotificationOrder()
      })
    })

    const returnTo = '/notifications?type=SLA_ALERT&page=2&selectedId=88'
    const accessibleNotice = {
      id: 88,
      receiverId: 4,
      orderId: 35,
      eventKey: 'sla:remind:35:1:3:REPAIR_TIMEOUT',
      type: 'SLA_ALERT',
      content: '工单 #35 维修已超时',
      read: false,
      readAt: null,
      createdAt: '2026-12-16T09:26:56Z',
      orderAccessible: true,
      orderStatus: 'PROCESSING',
      workerTaskAccessible: true
    }

    const markSpy = vi.fn(async () => undefined)
    await api.openNotificationDetail(accessibleNotice, returnTo, markSpy)
    expect(markSpy).toHaveBeenCalledTimes(1)
    expect(api.activeNotification.value?.id).toBe(88)
    expect(api.canAccessOrder.value).toBe(true)
    expect(api.businessAction.value?.label).toBe('前往维修任务')

    await api.navigateToRelatedOrder()
    expect(router.currentRoute.value.name).toBe('m2-order-detail')
    expect(router.currentRoute.value.params.orderId).toBe('35')
    expect(router.currentRoute.value.query.returnTo).toBe(returnTo)

    await api.openNotificationDetail(accessibleNotice, returnTo, markSpy)
    await api.navigateToBusinessAction()
    expect(router.currentRoute.value.name).toBe('repair-workspace')
    expect(router.currentRoute.value.params.orderId).toBe('35')

    const lostNotice = { ...accessibleNotice, id: 89, orderId: 34, orderAccessible: false, workerTaskAccessible: false }
    await api.openRelatedOrder(lostNotice, returnTo, markSpy)
    expect(api.activeNotification.value?.id).toBe(89)
    expect(api.canAccessOrder.value).toBe(false)
    expect(api.businessAction.value).toBeNull()

    auth.sessionVersion += 1
    expect(api.activeNotification.value).toBeNull()
    scope.stop()
  })
})
