import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import { createSSRApp, defineComponent, h } from 'vue'
import { renderToString } from '@vue/server-renderer'
import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import ElementPlus, { ID_INJECTION_KEY, ZINDEX_INJECTION_KEY } from 'element-plus'
import { AxiosHeaders, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios'
import http from '@/api/http'
import { listAcceptances, getEvaluation, submitInspection, submitEvaluation } from '@/api/evaluation'
import { getOverviewStatistics, getStatisticsTrends } from '@/api/analytics'
import { useAuthStore } from '@/stores/auth'
import QualityWorkbenchView from '../quality/QualityWorkbenchView.vue'
import QualityActionPanel from '../quality/QualityActionPanel.vue'
import ReworkTimeline from '../quality/ReworkTimeline.vue'
import SlaRuleConfigView from '../analytics/SlaRuleConfigView.vue'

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
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/:pathMatch(.*)*', component: { render: () => null }, meta: { title: '测试页' } }]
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
    expect(authedHtml).toContain('真实工单与身份')
    expect(authedHtml).toContain('我的相关工单')
    expect(authedHtml).not.toContain('体验身份')
    expect(authedHtml).not.toContain('value="1024"')
    expect(authedHtml).not.toContain('#1024')
    expect(authedHtml).not.toContain('独立联调预览入口')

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
    expect(html).not.toContain('v9')
    // evaluationLoaded 在未完成服务端确认前为 false，防止接口异常时误开放评价入口
    expect(html).not.toContain('评价本次服务')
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
    await getEvaluation(88)
    await submitInspection(88, { expectedVersion: 4, passed: false, reason: '漏水' })
    await submitEvaluation(88, { speedScore: 5, attitudeScore: 5, qualityScore: 4, content: '好' })
    await getOverviewStatistics({ startDate: '2026-12-01', endDate: '2026-12-07', campusId: 1 })
    await getStatisticsTrends({ startDate: '2026-12-01', endDate: '2026-12-07', granularity: 'DAY' })

    expect(calls.map((c) => `${c.method?.toUpperCase()} ${c.url}`)).toEqual([
      'GET /orders/88/acceptances',
      'GET /orders/88/evaluation',
      'POST /orders/88/inspection',
      'POST /orders/88/evaluation',
      'GET /statistics/overview',
      'GET /statistics/trends'
    ])
  })
})
