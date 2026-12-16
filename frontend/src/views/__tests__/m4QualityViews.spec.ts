import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import { createSSRApp, defineComponent, h } from 'vue'
import { renderToString } from '@vue/server-renderer'
import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import ElementPlus, { ID_INJECTION_KEY, ZINDEX_INJECTION_KEY } from 'element-plus'
import { AxiosHeaders, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios'
import http from '@/api/http'
import {
  listAcceptances,
  getEvaluation,
  listOrderAttachments,
  listOrderRepairRecords,
  submitInspection,
  submitEvaluation
} from '@/api/evaluation'
import { listOrders } from '@/api/orders'
import { downloadOverviewCsv, getOverviewStatistics, getStatisticsTrends } from '@/api/analytics'
import { getPerformanceDashboard } from '@/api/audit'
import { useAuthStore } from '@/stores/auth'
import { m2DetailReturnPath } from '@/utils/m4Navigation'
import QualityWorkbenchView from '../quality/QualityWorkbenchView.vue'
import M4BusinessNavigation from '../quality/M4BusinessNavigation.vue'
import QualityActionPanel from '../quality/QualityActionPanel.vue'
import ReworkTimeline from '../quality/ReworkTimeline.vue'
import SlaRuleConfigView from '../analytics/SlaRuleConfigView.vue'
import OverviewDashboard from '../analytics/OverviewDashboard.vue'
import OrderDetailView from '../workorder/OrderDetailView.vue'
import PerformanceDashboardView from '../audit/PerformanceDashboardView.vue'

function okResponse(config: InternalAxiosRequestConfig, data: unknown): AxiosResponse {
  return { config, data: { code: 200, message: '操作成功', data }, status: 200, statusText: 'OK', headers: new AxiosHeaders() }
}

async function renderComponent(
  component: object,
  options: {
    props?: Record<string, unknown>
    roles?: string[]
    authenticated?: boolean
    path?: string
  } = {}
) {
  const app = createSSRApp(component, options.props ?? {})
  const pinia = createPinia()
  const placeholder = { render: () => null }
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/quality/workbench', name: 'quality-workbench', component: placeholder },
      { path: '/m2/orders', name: 'm2-orders', component: placeholder },
      { path: '/m2/orders/:orderId', name: 'm2-order-detail', component: placeholder },
      { path: '/notifications', name: 'notification-center', component: placeholder },
      { path: '/admin/sla-events', name: 'sla-events', component: placeholder, meta: { roles: ['SYS_ADMIN'] } },
      { path: '/maintenance/tasks', name: 'maintenance-tasks', component: placeholder },
      { path: '/maintenance/workspace/:orderId', name: 'repair-workspace', component: placeholder },
      { path: '/:pathMatch(.*)*', name: 'not-found', component: placeholder, meta: { title: '测试页' } }
    ]
  })
  app.use(pinia).use(router).use(ElementPlus)
  app.provide(ID_INJECTION_KEY, { prefix: 200, current: 0 })
  app.provide(ZINDEX_INJECTION_KEY, { current: 0 })

  const auth = useAuthStore(pinia)
  if (options.authenticated !== false) {
    auth.currentUser = {
      userId: 2001,
      username: 'real-reporter',
      displayName: '真实报修人',
      roles: options.roles ?? ['REPORTER']
    }
    auth.accessToken = 'real-jwt-token'
  }
  await router.push(options.path ?? '/quality/workbench')
  await router.isReady()
  return renderToString(app)
}

describe('M4 质量工作台、时间线与 SLA 权限视图', () => {
  const originalAdapter = http.defaults.adapter

  beforeEach(() => {
    vi.clearAllMocks()
  })

  afterEach(() => {
    http.defaults.adapter = originalAdapter
  })

  it('QualityWorkbenchView 不再包含任何演示身份或默认 1024 工单', async () => {
    const authedHtml = await renderComponent(QualityWorkbenchView, {
      roles: ['REPORTER'],
      path: '/quality/workbench'
    })
    expect(authedHtml).toContain('验收与评价工作台')
    expect(authedHtml).toContain('与我相关的工单')
    expect(authedHtml).toContain('待验收')
    expect(authedHtml).toContain('el-pagination')
    expect(authedHtml).not.toContain('体验身份')
    expect(authedHtml).not.toContain('value="1024"')
    expect(authedHtml).not.toContain('#1024')
    expect(authedHtml).not.toContain('独立联调预览入口')
    expect(authedHtml).not.toContain('按系统编号定位')
    expect(authedHtml).not.toContain('系统工单编号')
    expect(authedHtml).toContain('请从上方列表选择工单查看维修记录')

    const invalidHtml = await renderComponent(QualityWorkbenchView, {
      roles: ['REPORTER'],
      path: '/quality/workbench?orderId=bad-id'
    })
    expect(invalidHtml).toContain('工单编号格式无效')
    expect(invalidHtml).not.toContain('value="1024"')

    const guestHtml = await renderComponent(QualityWorkbenchView, {
      authenticated: false,
      path: '/quality/workbench'
    })
    expect(guestHtml).toContain('当前未登录')
    expect(guestHtml).toContain('前往登录')
  })

  it.each([
    ['SYS_ADMIN', 'm2-order-detail', '/m2/orders/33?returnTo=%2Fm2%2Forders%3Fpage%3D2', '返回原工单详情'],
    ['SYS_ADMIN', 'm2-order-list', '/m2/orders?page=2&status=PROCESSING&keyword=sample', '返回工单列表'],
    ['REPORTER', undefined, '/notifications?type=ORDER_PROGRESS&page=2', '返回消息中心'],
    ['SYS_ADMIN', undefined, '/admin/sla-events?campusId=1', '返回超时预警'],
    ['WORKER', undefined, '/maintenance/workspace/33', '返回维修工作台']
  ] satisfies [string, string | undefined, string, string][])('质量工作台按 %s 的来源显示正确回链', async (role, source, returnTo, label) => {
    const path = new URLSearchParams({ orderId: '33', repairRound: '2', returnTo })
    if (source) path.set('source', source)
    const html = await renderComponent(QualityWorkbenchView, { roles: [role], path: `/quality/workbench?${path}` })
    expect(html).toContain(`href="${returnTo.replaceAll('&', '&amp;')}"`)
    expect(html).toContain(label)
  })

  it('拒绝不匹配来源与越权目标，并按角色显示默认返回入口', async () => {
    const denied = '/quality/workbench?orderId=33&source=m2-order-detail&returnTo=/admin/sla-events'
    expect(await renderComponent(QualityWorkbenchView, { path: denied })).toContain('href="/m2/orders"')
    expect(await renderComponent(QualityWorkbenchView, { roles: ['WORKER'] })).toContain('href="/maintenance/tasks"')
  })

  it('工作台保留选单说明，下方工单摘要不再提供重复详情入口', async () => {
    const html = await renderComponent(QualityWorkbenchView, { roles: ['REPORTER'] })
    expect(html).toContain('请从上方列表选择工单查看维修记录')
    const template = readFileSync(resolve('src/views/quality/QualityWorkbenchView.vue'), 'utf8')
    expect(template).toContain('@row-click')
    expect(template).toContain('@click.stop="openOrderDetail(row)">查看工单')
    expect(template).not.toContain('当前工单')
    expect(template).not.toContain('查看工单详情')
    expect(template).toContain('工单号：{{ order.orderNo }}')
    expect(template).toContain('标题：{{ order.title }}')
    expect(template).toContain('由我提交')
  })

  it('从 M2 详情的全局入口携带同一工单、现行来源与既有回链', async () => {
    const path = '/m2/orders/33?repairRound=2&returnTo=%2Fm2%2Forders%3Fpage%3D2'
    const html = await renderComponent(M4BusinessNavigation, { roles: ['SYS_ADMIN'], path })
    expect(html).toContain('orderId=33')
    expect(html).toContain('source=m2-order-detail')
    expect(html).toContain('repairRound=2')
    const href = /href="([^"]*quality\/workbench[^"]*)"/.exec(html)?.[1]
    expect(new URL(href?.replaceAll('&amp;', '&') ?? '', 'http://localhost').searchParams.get('returnTo')).toBe(path)
  })

  it('M2 详情的全局入口复用当前工单的质量工作台快照', async () => {
    const original = '/m2/orders/33?returnTo=%2Fm2%2Forders%3Fpage%3D2'
    const origin = '/quality/workbench?' + new URLSearchParams({
      orderId: '33', page: '3', size: '10', status: 'COMPLETED', keyword: '测试',
      source: 'm2-order-detail', returnTo: original
    })
    const html = await renderComponent(M4BusinessNavigation, {
      roles: ['SYS_ADMIN'],
      path: '/m2/orders/33?returnTo=' + encodeURIComponent(origin)
    })
    const href = /href="([^"]*quality\/workbench[^"]*)"/.exec(html)?.[1]
    const target = new URL(href?.replaceAll('&amp;', '&') ?? '', 'http://localhost')
    expect(target.searchParams.get('page')).toBe('3')
    expect(target.searchParams.get('size')).toBe('10')
    expect(target.searchParams.get('status')).toBe('COMPLETED')
    expect(target.searchParams.get('keyword')).toBe('测试')
    expect(target.searchParams.get('returnTo')).toBe(original)
  })

  it('QualityActionPanel 隐藏内部版本号且未加载完评价时不开放评价按钮', async () => {
    const html = await renderComponent(QualityActionPanel, {
      props: {
        orderId: 55,
        status: 'COMPLETED',
        version: 9,
        repairRound: 2,
        reporterId: 2001,
        currentUserId: 2001,
        currentUserRoles: ['REPORTER']
      }
    })
    expect(html).toContain('已完成')
    expect(html).toContain('第 2 轮维修')
    expect(html).toContain('维修记录与现场照片')
    expect(html).toContain('暂无维修过程记录与现场附件')
    expect(html).not.toContain('v9')
    // evaluationLoaded 在未完成服务端确认前为 false，防止接口异常时误开放评价入口
    expect(html).not.toContain('评价本次服务')
    // 禁止将私有附件路径直接写入 img/el-image src
    expect(html).not.toContain('/api/files/')
  })

  it('QualityActionPanel 等待催办条件确认并兼容 OrderDetailView 嵌入 Props/Emits', async () => {
    const urgeHtml = await renderComponent(QualityActionPanel, {
      props: {
        orderId: 66,
        status: 'PROCESSING',
        version: 2,
        repairRound: 1,
        reporterId: 2001,
        currentUserId: 2001,
        currentUserRoles: ['REPORTER']
      }
    })
    expect(urgeHtml).toContain('正在确认是否可以催办')
    expect(urgeHtml).not.toContain('催办进度')
    expect(urgeHtml).not.toContain('确认验收 / 申请返修')

    const inspectHtml = await renderComponent(QualityActionPanel, {
      props: {
        orderId: 67,
        status: 'TO_ACCEPT',
        version: 3,
        repairRound: 1,
        reporterId: 2001,
        currentUserId: 2001,
        currentUserRoles: ['REPORTER']
      }
    })
    expect(inspectHtml).toContain('确认验收 / 申请返修')
    expect(inspectHtml).not.toContain('催办进度')

    // 校验 M2 OrderDetailView 嵌入契约 Props 与 Emits 零破坏
    const panelMeta = QualityActionPanel as unknown as {
      props?: Record<string, unknown>
      emits?: string[]
    }
    expect(Object.keys(panelMeta.props ?? {}).sort()).toEqual([
      'currentUserId',
      'currentUserRoles',
      'orderId',
      'repairRound',
      'reporterId',
      'status',
      'version',
      'workerAssigned'
    ])
    expect(panelMeta.emits ?? []).toEqual(['state-changed', 'conflict-refresh'])

    const hostWrapper = defineComponent({
      setup() {
        return () =>
          h(QualityActionPanel, {
            orderId: 68,
            status: 'TO_ACCEPT',
            version: 4,
            repairRound: 2,
            reporterId: 2001,
            currentUserId: 2001,
            currentUserRoles: ['REPORTER'],
            onStateChanged: () => undefined,
            onConflictRefresh: () => undefined
          })
      }
    })
    const hostHtml = await renderComponent(hostWrapper)
    expect(hostHtml).toContain('确认验收 / 申请返修')
    expect(hostHtml).toContain('第 2 轮维修')

    // 静态结构防线：彻底移除 att.accessUrl / preview-src-list，接入 useQualityAttachments 与页内 el-dialog
    const panelSource = readFileSync(
      resolve(process.cwd(), 'src/views/quality/QualityActionPanel.vue'),
      'utf-8'
    )
    expect(panelSource).not.toContain('att.accessUrl')
    expect(panelSource).not.toContain('preview-src-list')
    expect(panelSource).toContain('useQualityAttachments')
    expect(panelSource).toContain('<el-dialog')
    expect(panelSource).toContain('onBeforeUnmount(disposeAttachments)')
    expect(panelSource).toContain('预览大图')
    expect(panelSource).toContain('attachment-blocked')
    expect(panelSource).toContain('att.accessStatus')
  })

  it('ReworkTimeline 严格区分查询失败与正常空数据', async () => {
    const errorHtml = await renderComponent(ReworkTimeline, {
      props: {
        records: [],
        loading: false,
        error: '验收历史加载失败，请重试',
        currentRound: 2
      }
    })
    expect(errorHtml).toContain('验收历史加载失败，请重试')
    expect(errorHtml).toContain('重试')
    expect(errorHtml).toContain('当前第 2 轮')
    expect(errorHtml).not.toContain('暂无验收记录')

    const emptyHtml = await renderComponent(ReworkTimeline, {
      props: {
        records: [],
        loading: false,
        error: null
      }
    })
    expect(emptyHtml).toContain('暂无验收记录')
  })

  it('SlaRuleConfigView 对 LOGISTICS_ADMIN 只读展示，对 SYS_ADMIN 开放编辑', async () => {
    const logisticsHtml = await renderComponent(SlaRuleConfigView, {
      roles: ['LOGISTICS_ADMIN'],
      path: '/admin/sla-rules'
    })
    expect(logisticsHtml).toContain('只读视图')

    const sysAdminHtml = await renderComponent(SlaRuleConfigView, {
      roles: ['SYS_ADMIN'],
      path: '/admin/sla-rules'
    })
    expect(sysAdminHtml).not.toContain('只读视图')
  })

  it('M4 API 客户端真实请求路径与参数正确', async () => {
    const calls: Array<{ method?: string; url?: string; data?: unknown; params?: unknown }> = []
    http.defaults.adapter = async (config) => {
      calls.push({ method: config.method, url: config.url, data: config.data, params: config.params })
      if (config.url?.endsWith('/acceptances')) return okResponse(config, [])
      if (config.url?.endsWith('/evaluation') && config.method === 'get') return okResponse(config, null)
      if (config.url?.endsWith('/statistics/trends')) return okResponse(config, [])
      return okResponse(config, {})
    }

    await listAcceptances(88)
    await listOrderRepairRecords(88)
    await listOrderAttachments(88)
    await getEvaluation(88)
    await submitInspection(88, { expectedVersion: 4, passed: false, reason: '漏水' })
    await submitEvaluation(88, { speedScore: 5, attitudeScore: 5, qualityScore: 4, content: '好' })
    await getOverviewStatistics({ startDate: '2026-12-01', endDate: '2026-12-07', campusId: 1 })
    await getStatisticsTrends({ startDate: '2026-12-01', endDate: '2026-12-07', granularity: 'DAY' })

    expect(calls.map((c) => `${c.method?.toUpperCase()} ${c.url}`)).toEqual([
      'GET /orders/88/acceptances',
      'GET /orders/88/repair-records',
      'GET /orders/88/quality-attachments',
      'GET /orders/88/evaluation',
      'POST /orders/88/inspection',
      'POST /orders/88/evaluation',
      'GET /statistics/overview',
      'GET /statistics/trends'
    ])
  })

  it('工作台工单查询支持状态筛选与第 21 条服务端分页', async () => {
    const capturedParams: Array<Record<string, unknown>> = []
    http.defaults.adapter = async (config) => {
      capturedParams.push((config.params ?? {}) as Record<string, unknown>)
      return okResponse(config, {
        records: [
          {
            id: 21,
            orderNo: 'WX20261201021',
            reporterId: 2001,
            workerId: 1001,
            categoryId: 1,
            locationId: 1,
            title: '第21条待验收工单',
            priority: 'NORMAL',
            status: 'TO_ACCEPT',
            version: 5,
            repairRound: 1,
            createdAt: '2026-12-01T00:00:00Z',
            updatedAt: '2026-12-01T01:00:00Z'
          }
        ],
        total: 21,
        page: 2,
        size: 20
      })
    }

    const res = await listOrders({ status: 'TO_ACCEPT', page: 2, size: 20 })
    expect(capturedParams[0]).toEqual({ status: 'TO_ACCEPT', page: 2, size: 20 })
    expect(res.total).toBe(21)
    expect(res.records[0].id).toBe(21)
  })

  it('OverviewDashboard 展示待处理/维修中独立状态卡片及独立状态分布区块并支持类别筛选导出', async () => {
    const html = await renderComponent(OverviewDashboard, {
      roles: ['LOGISTICS_ADMIN'],
      path: '/statistics/overview'
    })
    expect(html).toContain('待处理工单')
    expect(html).toContain('维修中工单')
    expect(html).toContain('工单独立状态分布')
    expect(html).toContain('全部报修类型')
    expect(html).toContain('重置')

    const calls: Array<{ url?: string; params?: Record<string, unknown> }> = []
    http.defaults.adapter = async (config) => {
      calls.push({ url: config.url, params: (config.params ?? {}) as Record<string, unknown> })
      if (config.url === '/statistics/export') {
        return {
          config,
          data: new Blob(['\uFEFF指标名称,指标值\n'], { type: 'text/csv' }),
          status: 200,
          statusText: 'OK',
          headers: new AxiosHeaders()
        }
      }
      return okResponse(config, { totalOrders: 0, statusDistribution: [], faultCategoryDistribution: [] })
    }

    await getOverviewStatistics({ startDate: '2026-12-01', endDate: '2026-12-07', campusId: 1, categoryId: 2 })
    await downloadOverviewCsv({ startDate: '2026-12-01', endDate: '2026-12-07', campusId: 1, categoryId: 2 })

    expect(calls[0]).toEqual({
      url: '/statistics/overview',
      params: { startDate: '2026-12-01', endDate: '2026-12-07', campusId: 1, categoryId: 2 }
    })
    expect(calls[1]).toEqual({
      url: '/statistics/export',
      params: { startDate: '2026-12-01', endDate: '2026-12-07', campusId: 1, categoryId: 2 }
    })
  })

  it('PerformanceDashboardView 正确渲染性能看板并支持慢阈值查询参数', async () => {
    const html = await renderComponent(PerformanceDashboardView, {
      roles: ['SYS_ADMIN'],
      path: '/admin/performance'
    })
    expect(html).toContain('接口性能监控')
    expect(html).toContain('已记录操作总数')
    expect(html).toContain('平均操作耗时')
    expect(html).toContain('慢操作阈值（毫秒）')
    expect(html).toContain('根据已记录的系统操作统计')
    expect(html).not.toContain('operation_log')

    const calls: Array<{ url?: string; params?: Record<string, unknown> }> = []
    http.defaults.adapter = async (config) => {
      calls.push({ url: config.url, params: (config.params ?? {}) as Record<string, unknown> })
      return okResponse(config, {
        slowThresholdMs: 250,
        summary: {
          totalCount: 4,
          successCount: 3,
          failedCount: 1,
          rolledBackCount: 0,
          failureRatePercent: 25,
          avgDurationMs: 120.5,
          maxDurationMs: 420,
          slowCount: 1
        },
        actionStats: [],
        dailyTrends: [],
        slowOperations: []
      })
    }

    const dashboard = await getPerformanceDashboard({
      startTime: '2026-12-10T00:00:00Z',
      endTime: '2026-12-10T23:59:59Z',
      slowThresholdMs: 250
    })
    expect(calls[0]).toEqual({
      url: '/admin/operation-logs/performance',
      params: {
        startTime: '2026-12-10T00:00:00Z',
        endTime: '2026-12-10T23:59:59Z',
        slowThresholdMs: 250
      }
    })
    expect(dashboard.summary.totalCount).toBe(4)
    expect(dashboard.summary.slowCount).toBe(1)
  })
})

it('M2 详情入口显示无效工单提示并提供返回入口', async () => {
  const html = await renderComponent(OrderDetailView, { path: '/m2/orders/M4-TEST-TIMEOUT' })
  expect(html).toContain('工单 ID 无效')
  expect(html).toContain('返回列表')
  expect(html).not.toContain('状态流转时间线')
})
