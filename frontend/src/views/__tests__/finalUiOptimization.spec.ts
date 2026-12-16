import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it, afterEach, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { AxiosHeaders, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios'
import http from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import { useOrderDirectoryLabels } from '@/composables/useOrderDirectoryLabels'
import { deadlineLabelForStatus, formatOrderDeadline } from '@/utils/m2Formatters'
import { formatAuditAction, formatAuditTarget } from '@/utils/m4Formatters'

function okResponse(config: InternalAxiosRequestConfig, data: unknown): AxiosResponse {
  return { config, data: { code: 200, message: '操作成功', data }, status: 200, statusText: 'OK', headers: new AxiosHeaders() }
}

describe('M4 FINAL-01/02/03 界面优化、术语规范与可读信息回归', () => {
  const originalAdapter = http.defaults.adapter

  afterEach(() => {
    http.defaults.adapter = originalAdapter
    vi.restoreAllMocks()
  })

  it('FINAL-01: OrderDetailView 删除冗余验收按钮并保留质量工作台与下方验收/评价面板', () => {
    const source = readFileSync(resolve('src/views/workorder/OrderDetailView.vue'), 'utf8')
    expect(source).not.toContain('验收维修结果')
    expect(source).not.toContain('showInspectEntry')
    expect(source).toContain('<QualityActionPanel')
    expect(source).toContain('服务评价')
    expect(source).toContain('查看验收与评价')
    expect(source).toContain('状态流转时间线')
    expect(source).toContain('附件')
  })

  it('FINAL-02: M2/M3/M4 面向用户页面移除不必要 SLA 技术术语且保留排障术语', () => {
    const userFacingFiles = [
      'src/views/workorder/OrderDetailView.vue',
      'src/views/workorder/OrderListView.vue',
      'src/views/dispatch/DispatchBoardView.vue',
      'src/views/dispatch/ClaimHallView.vue',
      'src/views/maintenance/RepairWorkspace.vue',
      'src/views/maintenance/TaskList.vue',
      'src/views/analytics/OverviewDashboard.vue',
      'src/views/analytics/SlaEventListView.vue',
      'src/views/analytics/LocalSlaAcceptancePanel.vue'
    ]
    for (const rel of userFacingFiles) {
      const content = readFileSync(resolve(rel), 'utf8')
      expect(content).not.toContain('SLA 截止')
      expect(content).not.toContain('历史 SLA 快照')
      expect(content).not.toContain('自动调度已关闭')
      expect(content).not.toContain('自动调度已启用')
    }
    const slaEventsSource = readFileSync(resolve('src/views/analytics/SlaEventListView.vue'), 'utf8')
    expect(slaEventsSource).toContain('自动超时处置已关闭')
    expect(slaEventsSource).toContain('超时类型')
    expect(slaEventsSource).toContain('SLA 事件键')

    expect(formatAuditAction('SLA_LOCAL_EXECUTE')).toBe('单工单超时验收处置')
    expect(formatAuditTarget('SLA_EVENT', '34')).toBe('超时处置记录 #34')
  })

  it('FINAL-03: formatOrderDeadline 与 deadlineLabelForStatus 区分终态与未设置时限', () => {
    expect(deadlineLabelForStatus('ASSIGNED')).toBe('接单截止时间')
    expect(deadlineLabelForStatus('PROCESSING')).toBe('维修截止时间')
    expect(deadlineLabelForStatus('TO_ACCEPT')).toBe('当前阶段截止时间')

    expect(formatOrderDeadline(null, 'TO_ASSIGN')).toBe('未设置时限')
    expect(formatOrderDeadline(null, 'TO_ACCEPT')).toBe('未设置时限')
    expect(formatOrderDeadline(null, 'COMPLETED')).toBe('不适用')
    expect(formatOrderDeadline(null, 'CANCELLED')).toBe('不适用')
    expect(formatOrderDeadline(null, 'REJECTED')).toBe('不适用')
    expect(formatOrderDeadline('2026-12-16T07:26:31.582Z', 'ASSIGNED')).toBe('2026-12-16 15:26:31（北京时间）')
  })

  it('FINAL-03: OrderDetailView 默认折叠技术详情，主面板展示可读业务字段', () => {
    const source = readFileSync(resolve('src/views/workorder/OrderDetailView.vue'), 'utf8')
    expect(source).toContain('const techDetailsOpen = ref<string[]>([])')
    expect(source).toContain('<el-collapse v-model="techDetailsOpen"')
    expect(source).toContain('title="技术详情"')
    expect(source).toContain('label="当前版本号"')
    expect(source).toContain('label="报修人"')
    expect(source).toContain('label="维修人员"')
    expect(source).toContain('label="故障类别"')
    expect(source).toContain('label="报修位置"')
    expect(source).toContain('label="所属校区"')
    expect(source).toContain('label="当前阶段开始时间"')
  })

  it('FINAL-03: 非 SYS_ADMIN 不请求管理员目录接口，仍可解析字典、本人及已授权历史维修人员', async () => {
    setActivePinia(createPinia())
    const auth = useAuthStore()
    auth.currentUser = {
      userId: 2,
      username: 'reporter01',
      displayName: '报修用户01',
      roles: ['REPORTER']
    }
    auth.accessToken = 'jwt-reporter'

    const requestedUrls: string[] = []
    http.defaults.adapter = async (config) => {
      requestedUrls.push(config.url ?? '')
      if (config.url === '/dictionaries/fault-types') {
        return okResponse(config, {
          records: [{ id: 1, parentId: null, level: null, name: '水电维修', status: 'ENABLED' }],
          total: 1,
          page: 1,
          size: 100
        })
      }
      if (config.url === '/dictionaries/locations') {
        return okResponse(config, {
          records: [
            { id: 1, parentId: null, level: 1, name: '松江校区', status: 'ENABLED' },
            { id: 3, parentId: 1, level: 2, name: '第一教学楼', status: 'ENABLED' },
            { id: 6, parentId: 3, level: 3, name: '101 教室', status: 'ENABLED' }
          ],
          total: 3,
          page: 1,
          size: 100
        })
      }
      throw new Error(`Unexpected request: ${config.url}`)
    }

    const dir = useOrderDirectoryLabels()
    await dir.ensureLoaded()
    dir.registerRepairRecords([
      {
        recordId: 99,
        repairRound: 1,
        workerId: 5,
        workerName: '李师傅（历史档案）',
        progress: 'COMPLETED',
        startedAt: '2026-12-15T01:00:00Z',
        finishedAt: '2026-12-15T02:00:00Z'
      }
    ])

    expect(requestedUrls).toEqual(['/dictionaries/fault-types', '/dictionaries/locations'])
    expect(requestedUrls).not.toContain('/admin/users')
    expect(requestedUrls).not.toContain('/admin/workers')

    expect(dir.categoryLabel(1)).toBe('水电维修')
    expect(dir.locationLabel(6)).toBe('松江校区 / 第一教学楼 / 101 教室')
    expect(dir.campusLabel(1, 6)).toBe('松江校区')
    expect(dir.reporterLabel(2)).toBe('报修用户01（reporter01）')
    expect(dir.workerLabel(5)).toBe('李师傅（历史档案）')
    expect(dir.workerLabel(null)).toBe('暂未分派')
    expect(dir.actorLabel(null)).toBe('系统')
  })

  it('FINAL-03: SYS_ADMIN 可完整解析已停用历史维修人员及管理员用户目录', async () => {
    setActivePinia(createPinia())
    const auth = useAuthStore()
    auth.currentUser = {
      userId: 1,
      username: 'dhu_admin',
      displayName: '系统管理员',
      roles: ['SYS_ADMIN']
    }
    auth.accessToken = 'jwt-admin'

    http.defaults.adapter = async (config) => {
      if (config.url === '/dictionaries/fault-types' || config.url === '/admin/dictionaries/fault-types') {
        return okResponse(config, {
          records: [{ id: 2, parentId: null, level: null, name: '旧空调设备', status: 'DISABLED' }],
          total: 1,
          page: 1,
          size: 100
        })
      }
      if (config.url === '/dictionaries/locations' || config.url === '/admin/dictionaries/locations') {
        return okResponse(config, {
          records: [{ id: 1, parentId: null, level: 1, name: '松江校区', status: 'ENABLED' }],
          total: 1,
          page: 1,
          size: 100
        })
      }
      if (config.url === '/admin/workers') {
        return okResponse(config, {
          records: [
            {
              workerId: 9,
              userId: 19,
              username: 'retired_worker',
              displayName: '王老师傅',
              status: 'DISABLED',
              workerRole: true,
              baseLocationId: null,
              baseLocationName: null,
              campusId: null,
              onDuty: false,
              capacity: 3,
              activeCount: 0
            }
          ],
          total: 1,
          page: 1,
          size: 100
        })
      }
      if (config.url === '/admin/users') {
        return okResponse(config, [
          { id: 2, username: 'reporter01', displayName: '张同学', status: 'ENABLED', roles: ['REPORTER'], campusIds: [] }
        ])
      }
      throw new Error(`Unexpected request: ${config.url}`)
    }

    const dir = useOrderDirectoryLabels()
    await dir.ensureLoaded()

    expect(dir.categoryLabel(2)).toBe('旧空调设备（已停用）')
    expect(dir.workerLabel(9)).toBe('王老师傅（retired_worker）（已停用）')
    expect(dir.reporterLabel(2)).toBe('张同学（reporter01）')
  })
})
