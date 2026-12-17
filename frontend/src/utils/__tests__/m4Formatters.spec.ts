import { describe, expect, it } from 'vitest'
import {
  canReporterEvaluate,
  canReporterInspect,
  canReporterUrge,
  extractErrorTraceId,
  formatAuditAction,
  formatNotificationContent,
  shanghaiPickerTimeToUtc,
  formatAuditOutcome,
  formatAuditTarget,
  formatCurrency,
  formatMetricRatio,
  formatMinutes,
  formatNotificationType,
  formatOrderStatus,
  formatRuleDuration,
  formatShanghaiDate,
  formatShanghaiTime,
  formatSlaEventStatus,
  formatSlaEventType,
  formatSlaPriority,
  formatUserRole,
  getDefaultShanghaiDateRange,
  isAdmin,
  isSysAdmin,
  parseSlaRuleMinutes
} from '../m4Formatters'

describe('m4Formatters', () => {
  it('validates unmodified SLA input before preview or publishing', () => {
    for (const invalid of ['', ' ', '-1', '0', '1.5', '1.0', '1e2', ' 1', '1\n', '2147483648']) {
      expect(parseSlaRuleMinutes(invalid)).toBeUndefined()
    }
    expect(parseSlaRuleMinutes('1')).toBe(1)
    expect(parseSlaRuleMinutes('2147483647')).toBe(2147483647)
    expect(formatRuleDuration(parseSlaRuleMinutes('61'))).toBe('61 分钟（约 1 小时）')
  })

  it('converts UTC ISO string to Asia/Shanghai time and computes Shanghai date ranges', () => {
    expect(formatShanghaiTime('2026-12-10T00:30:00Z')).toBe('2026-12-10 08:30:00')
    expect(formatShanghaiTime('2026-12-09T16:00:00.123Z')).toBe('2026-12-10 00:00:00')
    expect(formatShanghaiTime('2026-12-16T09:26:56Z')).toBe('2026-12-16 17:26:56')
    expect(formatShanghaiTime('2026-12-16T07:11:31Z')).toBe('2026-12-16 15:11:31')
    expect(formatShanghaiTime('2026-12-15T16:00:00Z')).toBe('2026-12-16 00:00:00')
    expect(formatShanghaiTime('2026-12-15T23:30:00+00:00')).toBe('2026-12-16 07:30:00')
    expect(formatShanghaiTime('2026-12-09T16:00:00')).toBe('--')
    expect(formatShanghaiTime(null)).toBe('--')
    // 18:30 UTC is already the next day (02:30+08:00) in Asia/Shanghai
    const boundary = new Date('2026-12-01T18:30:00Z')
    expect(formatShanghaiDate(boundary)).toBe('2026-12-02')
    expect(getDefaultShanghaiDateRange(30, boundary)).toEqual(['2026-11-03', '2026-12-02'])
    expect(shanghaiPickerTimeToUtc('2026-12-16T00:00:00')).toBe('2026-12-15T16:00:00.000Z')
    expect(shanghaiPickerTimeToUtc('2026-12-16T07:59:59')).toBe('2026-12-15T23:59:59.000Z')
  })

  it('handles zero-denominator null values gracefully', () => {
    expect(formatMetricRatio(null)).toBe('暂无数据')
    expect(formatMetricRatio(66.666)).toBe('66.67%')
    expect(formatMinutes(undefined)).toBe('暂无数据')
    expect(formatMinutes(34.167)).toBe('34.17 分钟')
    expect(formatCurrency(175)).toBe('¥175.00')
  })

  it('enforces urge, inspect and evaluate visibility rules', () => {
    expect(canReporterUrge('PROCESSING', 2001, 2001)).toBe(true)
    expect(canReporterUrge('TO_ACCEPT', 2001, 2001)).toBe(false)
    expect(canReporterUrge('NEED_INFO', 2001, 2001)).toBe(false)
    expect(canReporterUrge('COMPLETED', 2001, 2001)).toBe(false)
    expect(canReporterUrge('PROCESSING', 2001, 9999)).toBe(false)

    expect(canReporterInspect('TO_ACCEPT', 2001, 2001)).toBe(true)
    expect(canReporterInspect('COMPLETED', 2001, 2001)).toBe(false)

    expect(canReporterEvaluate('COMPLETED', 2001, 2001, false)).toBe(true)
    expect(canReporterEvaluate('COMPLETED', 2001, 2001, true)).toBe(false)
  })

  it('checks admin roles and extracts traceId', () => {
    expect(isSysAdmin(['SYS_ADMIN'])).toBe(true)
    expect(isSysAdmin(['LOGISTICS_ADMIN'])).toBe(false)
    expect(isAdmin(['LOGISTICS_ADMIN'])).toBe(true)
    expect(extractErrorTraceId({ response: { data: { traceId: 'abc-123' } } })).toBe('abc-123')
  })

  it('maps business enums and durations to friendly Chinese labels with safe fallbacks', () => {
    expect(formatOrderStatus('TO_ACCEPT')).toEqual({ label: '待验收', tagType: 'warning' })
    expect(formatOrderStatus('UNKNOWN_STATUS')).toEqual({ label: '状态待确认', tagType: 'info' })

    expect(formatUserRole('REPORTER')).toBe('普通报修用户')
    expect(formatUserRole('WORKER')).toBe('维修人员')
    expect(formatUserRole('LOGISTICS_ADMIN')).toBe('后勤管理员')
    expect(formatUserRole('SYS_ADMIN')).toBe('系统管理员')
    expect(formatUserRole('GUEST')).toBe('其他角色')

    expect(formatNotificationType('SLA_ALERT')).toEqual({ label: '超时预警', tagType: 'danger' })
    expect(formatNotificationType('ORDER_PROGRESS')).toEqual({ label: '工单进度', tagType: 'primary' })
    expect(formatNotificationType('CUSTOM')).toEqual({ label: '系统消息', tagType: 'info' })
    expect(formatNotificationContent('URGE', '报修人催办工单 #1（当前状态：PROCESSING）')).toContain('当前状态：维修中')
    expect(formatNotificationContent('ORDER_PROGRESS', '工单#48已分派给您，请前往维修工作台确认是否接单。', 'order:48:v2:ASSIGN'))
      .toBe('工单#48已分派给您，请前往维修工作台确认是否接单。')
    expect(formatNotificationContent('ORDER_PROGRESS', '工单#48已分派给您，请前往维修工作台确认是否接单。', 'order:48:v2:CLAIM'))
      .toBe('工单#48已分派给您，请前往维修工作台确认是否接单。')
    expect(formatNotificationContent('SLA_ALERT', '工单#48因接单超时已自动改派给您，请及时接单。', 'sla:reassigned:48:1:2:ACCEPT_TIMEOUT'))
      .toBe('工单#48因接单超时已自动改派给您，请及时接单。')

    expect(formatSlaPriority('URGENT')).toEqual({ label: '紧急', tagType: 'danger' })
    expect(formatSlaPriority('NORMAL')).toEqual({ label: '普通', tagType: 'info' })
    expect(formatSlaPriority('OTHER')).toEqual({ label: '优先级待确认', tagType: 'info' })

    expect(formatSlaEventType('ACCEPT_TIMEOUT').label).toBe('接单超时')
    expect(formatSlaEventType('TO_ACCEPT_REMIND').label).toBe('待验收提醒')
    expect(formatSlaEventType('UNKNOWN_EVT').label).toBe('其他预警')

    expect(formatSlaEventStatus('ESCALATED')).toEqual({ label: '需人工介入', tagType: 'danger' })
    expect(formatSlaEventStatus('REASSIGNED')).toEqual({ label: '已自动改派', tagType: 'success' })
    expect(formatSlaEventStatus('OTHER_ST')).toEqual({ label: '状态待确认', tagType: 'info' })

    expect(formatAuditAction('ORDER_INSPECTION')).toBe('工单验收')
    expect(formatAuditAction('SLA_RULE_PUBLISH')).toBe('调整服务时限标准')
    expect(formatAuditAction('AUTH_LOGIN')).toBe('用户登录')
    expect(formatAuditAction('AUTH_LOGOUT')).toBe('用户退出')
    expect(formatAuditAction('CUSTOM_ACTION')).toBe('其他操作')
    expect(shanghaiPickerTimeToUtc('2026-12-07T00:00:00')).toBe('2026-12-06T16:00:00.000Z')

    expect(formatAuditTarget('REPAIR_ORDER', '1024')).toBe('报修工单 #1024')
    expect(formatAuditTarget('REPAIR_ORDER', '1024', 'WX-098')).toBe('报修工单（WX-098）')
    expect(formatAuditTarget('SYS_USER', '42', '  ')).toBe('系统账号 #42')
    expect(formatAuditTarget('SLA_RULE', 'URGENT')).toBe('服务时限标准（紧急）')
    expect(formatAuditTarget('UNKNOWN_TYPE', null)).toBe('业务对象')

    expect(formatAuditOutcome('SUCCESS')).toEqual({ label: '执行成功', tagType: 'success' })
    expect(formatAuditOutcome('ROLLED_BACK')).toEqual({ label: '操作已回滚', tagType: 'warning' })
    expect(formatAuditOutcome('OTHER')).toEqual({ label: '结果未识别', tagType: 'info' })

    expect(formatRuleDuration(15)).toBe('15 分钟')
    expect(formatRuleDuration(60)).toBe('60 分钟（1 小时）')
    expect(formatRuleDuration(90)).toBe('90 分钟（1.5 小时）')
    expect(formatRuleDuration(2880)).toBe('2880 分钟（48 小时）')
    expect(formatRuleDuration(null)).toBe('暂无数据')
  })
})
