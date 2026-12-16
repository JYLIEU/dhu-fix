import { createMemoryHistory, createRouter } from 'vue-router'
import { createPinia } from 'pinia'
import { describe, expect, it, vi } from 'vitest'
import type { NotificationItem } from '@/api/notification'
import { installAuthGuard } from '@/router/authGuard'
import m4Routes from '@/router/modules/m4-quality'
import { useAuthStore } from '@/stores/auth'
import {
  businessReturnPath,
  extractNotificationRepairRound,
  isHistoricalReleaseNotification,
  m2DetailReturnPath,
  notificationBusinessAction,
  notificationOrderDetailLocation,
  positiveQueryInteger,
  qualityOrderDetailLocation,
  qualityReturnPath,
  resolveNotificationAccess
} from '../m4Navigation'

const { checkNotificationOrderAccess } = vi.hoisted(() => ({ checkNotificationOrderAccess: vi.fn() }))
vi.mock('@/api/notification', () => ({ checkNotificationOrderAccess }))
const { getMyTask } = vi.hoisted(() => ({ getMyTask: vi.fn() }))
vi.mock('@/api/maintenance', () => ({ getMyTask }))

vi.mock('element-plus', async (importOriginal) => ({
  ...await importOriginal<typeof import('element-plus')>(),
  ElMessage: { error: vi.fn() }
}))

const component = { render: () => null }
const router = createRouter({
  history: createMemoryHistory(),
  routes: [
    { path: '/quality/workbench', name: 'quality-workbench', component },
    { path: '/m2/orders', name: 'm2-orders', component },
    { path: '/m2/orders/:orderId', name: 'm2-order-detail', component },
    { path: '/maintenance/workspace/:orderId', name: 'repair-workspace', component },
    { path: '/notifications', name: 'notification-center', component },
    { path: '/admin/sla-events', name: 'sla-events', component, meta: { roles: ['SYS_ADMIN', 'LOGISTICS_ADMIN'] } },
    { path: '/admin/performance', name: 'performance-dashboard', component, meta: { roles: ['SYS_ADMIN'] } }
  ]
})

describe('M4 业务关联导航', () => {
  it('按 M2 实际来源校验返回路由并保留列表筛选', () => {
    const list = '/m2/orders?page=2&status=TO_ACCEPT&keyword=%E6%B0%B4'
    const detail = router.resolve({
      name: 'm2-order-detail', params: { orderId: 33 }, query: { returnTo: list }
    }).fullPath
    expect(qualityReturnPath(router, { orderId: '33', source: 'm2-order-detail', returnTo: detail }, ['SYS_ADMIN']))
      .toBe(detail)
    expect(qualityReturnPath(router, { orderId: '33', source: 'm2-order-list', returnTo: list }, ['SYS_ADMIN']))
      .toBe(list)
    expect(qualityReturnPath(router, { orderId: '33', source: 'm2-order-list', returnTo: detail }, ['SYS_ADMIN']))
      .toBeUndefined()
    expect(qualityReturnPath(router, { orderId: '34', source: 'm2-order-detail', returnTo: detail }, ['SYS_ADMIN']))
      .toBeUndefined()
  })

  it('拒绝重复来源、外部嵌套链接、循环和越权维修工作台', () => {
    const detail = (returnTo: string) => router.resolve({
      name: 'm2-order-detail', params: { orderId: 33 }, query: { returnTo }
    }).fullPath
    expect(qualityReturnPath(router, { source: ['m2-order-detail', 'm2-order-list'], returnTo: '/m2/orders/33' }, ['SYS_ADMIN']))
      .toBeUndefined()
    for (const path of [detail('//external.example'), detail('/quality/workbench?orderId=33'), detail('/m2/orders/33')]) {
      expect(qualityReturnPath(router, { orderId: '33', returnTo: path }, ['SYS_ADMIN'])).toBeUndefined()
    }
    const workspace = { orderId: '33', returnTo: '/maintenance/workspace/33' }
    expect(qualityReturnPath(router, workspace, ['REPORTER'])).toBeUndefined()
    expect(qualityReturnPath(router, workspace, ['WORKER'])).toBe(workspace.returnTo)
  })

  it('真实 M4 路由和登录守卫保留回链查询，且拒绝报修人进入超时预警', async () => {
    const guarded = createRouter({
      history: createMemoryHistory(),
      routes: [
        ...m4Routes,
        { path: '/login', name: 'login', component },
        { path: '/m2/orders', name: 'm2-orders', component }
      ]
    })
    const auth = useAuthStore(createPinia())
    installAuthGuard(guarded, auth)
    const returnTo = '/m2/orders?page=2&keyword=sample'
    await guarded.push({
      name: 'quality-workbench', query: { orderId: '33', repairRound: '2', source: 'm2-order-list', returnTo }
    })
    const path = guarded.currentRoute.value.query.redirect
    expect(guarded.currentRoute.value.name).toBe('login')
    expect(typeof path).toBe('string')
    auth.accessToken = 'test-jwt'
    auth.currentUser = { userId: 1, username: 'reporter', displayName: '报修用户', roles: ['REPORTER'] }
    await guarded.push('/login')
    await guarded.push(String(path))
    expect(guarded.currentRoute.value.query.repairRound).toBe('2')
    expect(qualityReturnPath(guarded, guarded.currentRoute.value.query, ['REPORTER'])).toBe(returnTo)
    await guarded.push('/admin/sla-events')
    expect(guarded.currentRoute.value.name).toBe('m2-orders')
  })
  it('保留可访问来源筛选并拒绝外部地址、不支持的来源及角色无权访问的路由', () => {
    const sources = ['notification-center', 'sla-events']
    expect(businessReturnPath(router, '/notifications?type=URGE&page=2', ['REPORTER'], sources))
      .toBe('/notifications?type=URGE&page=2')
    expect(businessReturnPath(router, '/admin/sla-events?campusId=7', ['LOGISTICS_ADMIN'], sources))
      .toBe('/admin/sla-events?campusId=7')
    expect(businessReturnPath(router, '/admin/sla-events', ['REPORTER'], sources)).toBeUndefined()
    expect(businessReturnPath(router, '/admin/performance', ['SYS_ADMIN'], sources)).toBeUndefined()
    expect(businessReturnPath(router, '//external.example/notifications', ['SYS_ADMIN'], sources)).toBeUndefined()
  })

  it('所有角色查看相关工单均统一进入 M2 工单详情且只在事件键明确匹配时携带轮次', () => {
    const base: NotificationItem = {
      id: 10, receiverId: 2, orderId: 15, eventKey: 'sla:reassigned:15:3:7:ACCEPT_TIMEOUT',
      type: 'SLA_ALERT', content: '', read: true, readAt: null, createdAt: ''
    }
    for (const role of [['REPORTER'], ['WORKER'], ['LOGISTICS_ADMIN'], ['SYS_ADMIN']]) {
      expect(role.length).toBeGreaterThan(0)
      expect(notificationOrderDetailLocation(base, '/notifications?unreadOnly=1')).toEqual({
        name: 'm2-order-detail',
        params: { orderId: 15 },
        query: { repairRound: 3, returnTo: '/notifications?unreadOnly=1' }
      })
    }
    expect(extractNotificationRepairRound({ ...base, orderId: 13 })).toBeUndefined()
    expect(notificationOrderDetailLocation({ ...base, orderId: null }, '/notifications')).toEqual({ name: 'notification-center' })
    expect(positiveQueryInteger(['15'])).toBeUndefined()
    expect(positiveQueryInteger('9007199254740992')).toBeUndefined()
  })

  it('区分查看相关工单与角色专属前往业务处理入口，并严格隔离历史与失权通知', async () => {
    const returnTo = '/notifications?type=SLA_ALERT&page=2&selectedId=11'
    const repairTimeout: NotificationItem = {
      id: 11, receiverId: 5, orderId: 35, eventKey: 'sla:remind:35:1:3:REPAIR_TIMEOUT',
      type: 'SLA_ALERT', content: '工单 #35 已超过维修截止时间', read: true, readAt: null, createdAt: '2026-12-15T01:00:00Z'
    }
    getMyTask.mockResolvedValueOnce({ orderId: 35 })
    checkNotificationOrderAccess.mockResolvedValueOnce(undefined)
    await expect(resolveNotificationAccess(repairTimeout, returnTo, ['WORKER'])).resolves.toEqual({
      orderAccessible: true,
      orderLocation: { name: 'm2-order-detail', params: { orderId: 35 }, query: { repairRound: 1, returnTo } },
      businessAction: {
        label: '前往维修任务',
        location: { name: 'repair-workspace', params: { orderId: 35 }, query: { repairRound: 1, returnTo } }
      }
    })

    // 维修员失去该单访问权时，orderAccessible=false 且不返回业务处理入口
    checkNotificationOrderAccess.mockRejectedValueOnce({ response: { status: 404 } })
    await expect(resolveNotificationAccess(repairTimeout, returnTo, ['WORKER'])).resolves.toEqual({
      orderAccessible: false,
      orderLocation: { name: 'm2-order-detail', params: { orderId: 35 }, query: { repairRound: 1, returnTo } },
      businessAction: null
    })

    // 历史任务解除通知即使同一维修员后续又接手该单，也不生成“前往维修任务”避免歧义
    const releaseNotice: NotificationItem = {
      id: 12, receiverId: 4, orderId: 34, eventKey: 'order:34:v3:REQUEUE_TIMEOUT', type: 'ORDER_PROGRESS',
      content: '原任务已解除', read: true, readAt: null, createdAt: '2026-12-16T09:26:56Z',
      orderAccessible: true, workerTaskAccessible: true
    }
    expect(isHistoricalReleaseNotification(releaseNotice)).toBe(true)
    expect(notificationBusinessAction(releaseNotice, '/notifications', ['WORKER'])).toBeNull()

    // 管理员升级通知 -> 前往超时预警；报修人待验收 -> 前往验收；报修人已完成 -> 前往评价
    expect(notificationBusinessAction({
      ...releaseNotice, type: 'SLA_ALERT', eventKey: 'sla:escalate:34:3:6:ACCEPT_TIMEOUT'
    }, '/notifications', ['LOGISTICS_ADMIN'])).toEqual({
      label: '前往超时预警',
      location: {
        name: 'sla-events',
        query: { orderId: 34, eventType: 'ACCEPT_TIMEOUT', eventKey: '34:3:6:ACCEPT_TIMEOUT', returnTo: '/notifications' }
      }
    })
    expect(notificationBusinessAction({
      ...releaseNotice, eventKey: 'order:34:v8:COMPLETE_REPAIR', orderStatus: 'TO_ACCEPT'
    }, '/notifications', ['REPORTER'])).toEqual({
      label: '前往验收',
      location: { name: 'quality-workbench', query: { orderId: 34, repairRound: undefined, returnTo: '/notifications' } }
    })
    expect(notificationBusinessAction({
      ...releaseNotice, eventKey: 'order:34:v9:ACCEPT_RESULT', content: '工单 #34 第 1 轮维修已验收通过。', orderStatus: 'COMPLETED'
    }, '/notifications', ['REPORTER'])).toEqual({
      label: '前往评价',
      location: { name: 'quality-workbench', query: { orderId: 34, repairRound: 1, returnTo: '/notifications' } }
    })
  })

  it('返修通知携带验收轮次，来源保持消息筛选', () => {
    const item: NotificationItem = {
      id: 21, receiverId: 5, orderId: 31, eventKey: 'order:31:v5:REQUEST_REWORK',
      type: 'ORDER_PROGRESS', content: '工单 #31 第 1 轮验收未通过，原因：第 9 轮为备注内容',
      read: false, readAt: null, createdAt: ''
    }
    expect(notificationOrderDetailLocation(item, '/notifications?type=ORDER_PROGRESS&page=1').query).toEqual({
      repairRound: 1, returnTo: '/notifications?type=ORDER_PROGRESS&page=1'
    })
    expect(extractNotificationRepairRound({ ...item, content: '工单 #30 第 1 轮验收未通过' })).toBeUndefined()
  })

  it.each([403, 404])('当前工单返回 %i 时隐藏后续入口并保留历史消息查看', async (status) => {
    const item: NotificationItem = {
      id: 21, receiverId: 5, orderId: 31, eventKey: 'order:31:v5:REQUEST_REWORK', type: 'ORDER_PROGRESS',
      content: '工单 #31 第 1 轮验收未通过', read: true, readAt: null, createdAt: '2026-12-10T08:00:00Z'
    }
    checkNotificationOrderAccess.mockRejectedValueOnce({ response: { status } })
    await expect(resolveNotificationAccess(item, '/notifications?page=2', ['WORKER'])).resolves.toEqual({
      orderAccessible: false,
      businessAction: null,
      orderLocation: { name: 'm2-order-detail', params: { orderId: 31 }, query: { repairRound: 1, returnTo: '/notifications?page=2' } }
    })
    expect(checkNotificationOrderAccess).toHaveBeenLastCalledWith(31)
  })

  it('有权访问时允许后续入口，其他错误保持现有异常语义', async () => {
    const item: NotificationItem = {
      id: 21, receiverId: 5, orderId: 31, eventKey: 'order:31:v5:REQUEST_REWORK', type: 'ORDER_PROGRESS',
      content: '工单 #31 第 1 轮验收未通过', read: true, readAt: null, createdAt: ''
    }
    const returnTo = '/notifications?page=2'
    checkNotificationOrderAccess.mockClear().mockResolvedValue(undefined)
    getMyTask.mockClear().mockResolvedValueOnce({ orderId: 31 })
    await expect(resolveNotificationAccess(item, returnTo, ['WORKER'])).resolves.toEqual({
      orderAccessible: true,
      businessAction: {
        label: '前往维修任务',
        location: { name: 'repair-workspace', params: { orderId: 31 }, query: { repairRound: 1, returnTo } }
      },
      orderLocation: { name: 'm2-order-detail', params: { orderId: 31 }, query: { repairRound: 1, returnTo } }
    })
    const failure = { response: { status: 503 } }
    checkNotificationOrderAccess.mockRejectedValueOnce(failure)
    await expect(resolveNotificationAccess(item, returnTo, ['WORKER'])).rejects.toBe(failure)
  })
})

describe('M2 工单详情返回 M4 质量工作台', () => {
  const detailRouter = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/quality/workbench', name: 'quality-workbench', component },
      { path: '/m2/orders', name: 'm2-orders', component },
      { path: '/m2/orders/:orderId', name: 'm2-order-detail', component }
    ]
  })

  it('returnTo 指向质量工作台且工单号一致时保留完整 query', () => {
    const workbench = detailRouter.resolve({
      name: 'quality-workbench', query: { orderId: '33', repairRound: '2', source: 'm2-order-detail' }
    }).fullPath
    expect(m2DetailReturnPath(detailRouter, { returnTo: workbench }, ['REPORTER'], 33)).toBe(workbench)
  })

  it('工单号不一致、缺失或目标未带工单号时拒绝返回', () => {
    const workbench = detailRouter.resolve({
      name: 'quality-workbench', query: { orderId: '33', repairRound: '2' }
    }).fullPath
    expect(m2DetailReturnPath(detailRouter, { returnTo: workbench }, ['REPORTER'], 34)).toBeUndefined()
    expect(m2DetailReturnPath(detailRouter, { returnTo: workbench }, ['REPORTER'], undefined)).toBeUndefined()
    const bareWorkbench = detailRouter.resolve({ name: 'quality-workbench' }).fullPath
    expect(m2DetailReturnPath(detailRouter, { returnTo: bareWorkbench }, ['REPORTER'], 33)).toBeUndefined()
  })

  it('returnTo 指向 M2 列表时走详情页默认返回逻辑', () => {
    const list = detailRouter.resolve({
      name: 'm2-orders', query: { page: '2', status: 'TO_ACCEPT', keyword: '水' }
    }).fullPath
    expect(m2DetailReturnPath(detailRouter, { returnTo: list }, ['REPORTER'], 33)).toBeUndefined()
  })

  it('拒绝循环和外部链接', () => {
    const loop = detailRouter.resolve({
      name: 'quality-workbench',
      query: {
        orderId: '33',
        returnTo: detailRouter.resolve({ name: 'quality-workbench', query: { orderId: '33' } }).fullPath
      }
    }).fullPath
    expect(m2DetailReturnPath(detailRouter, { returnTo: loop }, ['REPORTER'], 33)).toBeUndefined()
    expect(m2DetailReturnPath(detailRouter, { returnTo: '//external.example/quality/workbench?orderId=33' }, ['REPORTER'], 33))
      .toBeUndefined()
  })
})

it.each(['REPORTER', 'WORKER', 'LOGISTICS_ADMIN', 'SYS_ADMIN'])(
  '同一工单从 M2 进入质量工作台后再次查看详情时保留 %s 的工作台快照', async (role) => {
    const original = '/m2/orders/35?returnTo=%2Fm2%2Forders%3Fpage%3D2'
    const quality = router.resolve({
      name: 'quality-workbench',
      query: { orderId: 35, repairRound: 2, page: 3, size: 10, status: '', keyword: '水', source: 'm2-order-detail', returnTo: original }
    })
    await router.push({ name: 'm2-order-detail', params: { orderId: 35 }, query: { returnTo: quality.fullPath } })
    expect(router.currentRoute.value.params.orderId).toBe('35')
    const back = m2DetailReturnPath(router, router.currentRoute.value.query, [role], 35)
    expect(back).toBe(quality.fullPath)
    await router.push(back!)
    expect(router.currentRoute.value.query).toEqual(quality.query)
    expect(qualityReturnPath(router, router.currentRoute.value.query, [role])).toBe(original)
    expect(m2DetailReturnPath(router, { returnTo: quality.fullPath }, [role], 34)).toBeUndefined()
  }
)

it.each(['REPORTER', 'WORKER', 'LOGISTICS_ADMIN', 'SYS_ADMIN'])(
  '查看另一工单后为 %s 保留原验收对象、轮次和列表状态', (role) => {
    const original = { orderId: 35, repairRound: 2, status: '', keyword: '水', page: 3, size: 10 }
    const detail = router.resolve(qualityOrderDetailLocation(router, 34, 1, original))
    expect(detail.path).toBe('/m2/orders/34')
    expect(detail.query.repairRound).toBe('1')
    expect(m2DetailReturnPath(router, detail.query, [role], 34))
      .toBe(router.resolve({ name: 'quality-workbench', query: original }).fullPath)
    expect(m2DetailReturnPath(router, detail.query, [role], 35)).toBeUndefined()
  }
)

it('查看首张工单时保留未选择的工作台，并继续拒绝越权来源', () => {
  const query = { status: 'TO_ACCEPT', page: 2, size: 10 }
  const detail = router.resolve(qualityOrderDetailLocation(router, 34, 1, query))
  expect(m2DetailReturnPath(router, detail.query, ['REPORTER'], 34))
    .toBe(router.resolve({ name: 'quality-workbench', query }).fullPath)
  const denied = router.resolve(qualityOrderDetailLocation(router, 34, 1, {
    ...query, returnTo: '/admin/sla-events'
  }))
  expect(m2DetailReturnPath(router, denied.query, ['REPORTER'], 34)).toBeUndefined()
})
