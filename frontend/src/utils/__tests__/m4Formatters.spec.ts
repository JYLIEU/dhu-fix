import { describe, expect, it } from 'vitest'
import {
  canReporterEvaluate,
  canReporterInspect,
  canReporterUrge,
  extractErrorTraceId,
  formatCurrency,
  formatMetricRatio,
  formatMinutes,
  formatShanghaiDate,
  formatShanghaiTime,
  getDefaultShanghaiDateRange,
  isAdmin,
  isSysAdmin
} from '../m4Formatters'

describe('m4Formatters', () => {
  it('converts UTC ISO string to Asia/Shanghai time and computes Shanghai date ranges', () => {
    expect(formatShanghaiTime('2026-12-10T00:30:00Z')).toBe('2026-12-10 08:30:00')
    expect(formatShanghaiTime(null)).toBe('--')
    // 18:30 UTC is already the next day (02:30+08:00) in Asia/Shanghai
    const boundary = new Date('2026-12-01T18:30:00Z')
    expect(formatShanghaiDate(boundary)).toBe('2026-12-02')
    expect(getDefaultShanghaiDateRange(30, boundary)).toEqual(['2026-11-03', '2026-12-02'])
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
})
