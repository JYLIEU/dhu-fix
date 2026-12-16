import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it, afterEach } from 'vitest'
import { createSSRApp } from 'vue'
import { renderToString } from '@vue/server-renderer'
import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import ElementPlus, { ID_INJECTION_KEY, ZINDEX_INJECTION_KEY } from 'element-plus'
import { AxiosHeaders, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios'
import http from '@/api/http'
import {
  compensateLocalNotifications,
  executeLocalSla,
  listSlaEvents,
  previewLocalSla,
  type SlaLocalPreview
} from '@/api/sla'
import { useAuthStore } from '@/stores/auth'
import LocalSlaAcceptancePanel from '../analytics/LocalSlaAcceptancePanel.vue'
import SlaEventListView from '../analytics/SlaEventListView.vue'

function okResponse(config: InternalAxiosRequestConfig, data: unknown): AxiosResponse {
  return { config, data: { code: 200, message: '操作成功', data }, status: 200, statusText: 'OK', headers: new AxiosHeaders() }
}

describe('本地单工单 SLA 验收入口（空事件列表场景）', () => {
  const originalAdapter = http.defaults.adapter

  afterEach(() => {
    http.defaults.adapter = originalAdapter
  })

  it('SlaEventListView 将 LocalSlaAcceptancePanel 独立置于空事件提示之外', () => {
    const source = readFileSync(resolve('src/views/analytics/SlaEventListView.vue'), 'utf-8')
    expect(source).toContain('<LocalSlaAcceptancePanel v-if="localAcceptanceEnabled" @processed="fetchEvents" />')
    expect(source).toContain('localAcceptanceEnabled.value = res.localAcceptanceEnabled === true')
    const panelIndex = source.indexOf('<LocalSlaAcceptancePanel')
    const emptyIndex = source.indexOf('<el-empty')
    expect(panelIndex).toBeGreaterThan(-1)
    expect(emptyIndex).toBeGreaterThan(panelIndex)
  })

  it('LocalSlaAcceptancePanel 渲染工单 34 与 35 选项及预览入口', async () => {
    const app = createSSRApp(LocalSlaAcceptancePanel)
    app.use(ElementPlus)
    app.provide(ID_INJECTION_KEY, { prefix: 300, current: 0 })
    app.provide(ZINDEX_INJECTION_KEY, { current: 0 })
    const html = await renderToString(app)
    expect(html).toContain('本地单工单验收')
    expect(html).toContain('预览工单')
    expect(html).toContain('选择测试工单')
    expect(html).toContain('仅在本地测试环境')

    const panelSource = readFileSync(resolve('src/views/analytics/LocalSlaAcceptancePanel.vue'), 'utf-8')
    expect(panelSource).toContain("id: 34, orderNo: 'M4-TEST-TIMEOUT', label: '接单超时自动改派测试'")
    expect(panelSource).toContain("id: 35, orderNo: 'M4-TEST-REPAIR-TIMEOUT', label: '维修超时提醒测试'")
    expect(panelSource).toContain('执行超时处置')
    expect(panelSource).toContain('补偿工单通知')
  })

  it('SlaEventListView 在无数据时仍保持基础渲染与空提示', async () => {
    const app = createSSRApp(SlaEventListView)
    const pinia = createPinia()
    const placeholder = { render: () => null }
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/admin/sla-events', name: 'sla-events', component: placeholder },
        { path: '/quality/workbench', name: 'quality-workbench', component: placeholder }
      ]
    })
    app.use(pinia).use(router).use(ElementPlus)
    app.provide(ID_INJECTION_KEY, { prefix: 310, current: 0 })
    app.provide(ZINDEX_INJECTION_KEY, { current: 0 })
    const auth = useAuthStore(pinia)
    auth.currentUser = { userId: 1, username: 'dhu_admin', displayName: '系统管理员', roles: ['SYS_ADMIN'] }
    auth.accessToken = 'real-jwt'
    await router.push('/admin/sla-events')
    await router.isReady()

    const html = await renderToString(app)
    expect(html).toContain('超时预警与处置')
    expect(html).toContain('暂无超时预警记录')
  })

  it('SLA 本地验收 API 在空事件列表下正确请求 34/35 预览、执行与补偿接口', async () => {
    const calls: Array<{ method?: string; url?: string; params?: unknown; data?: unknown }> = []
    http.defaults.adapter = async (config) => {
      calls.push({ method: config.method, url: config.url, params: config.params, data: config.data })
      if (config.url === '/admin/sla-events') {
        return okResponse(config, {
          records: [],
          total: 0,
          page: 1,
          size: 20,
          schedulingEnabled: false,
          localAcceptanceEnabled: true
        })
      }
      if (config.url === '/admin/sla-local-acceptance/34') {
        return okResponse(config, {
          orderId: 34,
          orderNo: 'M4-TEST-TIMEOUT',
          status: 'ASSIGNED',
          workerId: 4,
          repairRound: 1,
          version: 2,
          deadline: '2026-12-14T01:34:04.943Z',
          eligible: true,
          eventType: 'ACCEPT_TIMEOUT',
          action: '按正式派单结果重派、转人工处理或升级告警',
          event: null
        })
      }
      if (config.url === '/admin/sla-local-acceptance/35') {
        return okResponse(config, {
          orderId: 35,
          orderNo: 'M4-TEST-REPAIR-TIMEOUT',
          status: 'PROCESSING',
          workerId: 5,
          repairRound: 1,
          version: 3,
          deadline: '2026-12-14T01:34:04.943Z',
          eligible: true,
          eventType: 'REPAIR_TIMEOUT',
          action: '发送维修超时提醒，继续维修',
          event: null
        })
      }
      if (config.url === '/admin/sla-local-acceptance/34/execute') {
        return okResponse(config, { id: 1, orderId: 34, status: 'REASSIGNED', eventKey: '34:1:2:ACCEPT_TIMEOUT' })
      }
      return okResponse(config, { checkedFlows: 2, failedFlowIds: [] })
    }

    const page = await listSlaEvents()
    expect(page.records).toEqual([])
    expect(page.total).toBe(0)
    expect(page.schedulingEnabled).toBe(false)
    expect(page.localAcceptanceEnabled).toBe(true)

    const p34: SlaLocalPreview = await previewLocalSla(34, 'M4-TEST-TIMEOUT')
    expect(p34.eligible).toBe(true)
    expect(p34.eventType).toBe('ACCEPT_TIMEOUT')

    const p35: SlaLocalPreview = await previewLocalSla(35, 'M4-TEST-REPAIR-TIMEOUT')
    expect(p35.eligible).toBe(true)
    expect(p35.eventType).toBe('REPAIR_TIMEOUT')

    await executeLocalSla(p34)
    await compensateLocalNotifications(34, 'M4-TEST-TIMEOUT')

    expect(calls.map((c) => `${c.method?.toUpperCase()} ${c.url}`)).toEqual([
      'GET /admin/sla-events',
      'GET /admin/sla-local-acceptance/34',
      'GET /admin/sla-local-acceptance/35',
      'POST /admin/sla-local-acceptance/34/execute',
      'POST /admin/sla-local-acceptance/34/compensate'
    ])
    expect(calls[1].params).toEqual({ orderNo: 'M4-TEST-TIMEOUT' })
    expect(calls[2].params).toEqual({ orderNo: 'M4-TEST-REPAIR-TIMEOUT' })
    expect(JSON.parse(String(calls[3].data))).toEqual({
      orderNo: 'M4-TEST-TIMEOUT',
      status: 'ASSIGNED',
      repairRound: 1,
      version: 2,
      deadline: '2026-12-14T01:34:04.943Z'
    })
    expect(JSON.parse(String(calls[4].data))).toEqual({ orderNo: 'M4-TEST-TIMEOUT' })
  })
})
