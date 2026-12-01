export type OrderStatus =
  | 'PENDING_REVIEW'
  | 'NEED_INFO'
  | 'REJECTED'
  | 'CANCELLED'
  | 'TO_ASSIGN'
  | 'ASSIGNED'
  | 'PROCESSING'
  | 'TO_ACCEPT'
  | 'REWORK'
  | 'COMPLETED'

export const URGEABLE_STATUSES: ReadonlySet<OrderStatus> = new Set([
  'PENDING_REVIEW',
  'TO_ASSIGN',
  'ASSIGNED',
  'PROCESSING',
  'REWORK'
])

export const ORDER_STATUS_META: Record<
  OrderStatus,
  { label: string; tagType: 'info' | 'warning' | 'danger' | 'primary' | 'success' }
> = {
  PENDING_REVIEW: { label: '待审核', tagType: 'info' },
  NEED_INFO: { label: '待补充资料', tagType: 'warning' },
  REJECTED: { label: '已驳回', tagType: 'danger' },
  CANCELLED: { label: '已撤销', tagType: 'info' },
  TO_ASSIGN: { label: '待派单', tagType: 'warning' },
  ASSIGNED: { label: '待接单', tagType: 'primary' },
  PROCESSING: { label: '维修中', tagType: 'primary' },
  TO_ACCEPT: { label: '待验收', tagType: 'warning' },
  REWORK: { label: '待返修协调', tagType: 'danger' },
  COMPLETED: { label: '已完成', tagType: 'success' }
}

/**
 * 将后端返回的 UTC ISO 时间转为 Asia/Shanghai (UTC+8) 展示文本。
 */
export function formatShanghaiTime(utcIso?: string | null): string {
  if (!utcIso) return '--'
  const d = new Date(utcIso)
  if (Number.isNaN(d.getTime())) return '--'
  return new Intl.DateTimeFormat('zh-CN', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
    hour12: false
  })
    .format(d)
    .replace(/\//g, '-')
}

/**
 * 返回指定时间在 Asia/Shanghai 时区下的 YYYY-MM-DD 日期字符串。
 */
export function formatShanghaiDate(date: Date = new Date()): string {
  return new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit'
  }).format(date)
}

/**
 * 获取 Asia/Shanghai 时区下默认最近 N 天（含今天）日期区间 [startDate, endDate]。
 */
export function getDefaultShanghaiDateRange(
  days = 30,
  now: Date = new Date()
): [string, string] {
  const safeDays = Math.max(1, days)
  const start = new Date(now.getTime() - (safeDays - 1) * 86_400_000)
  return [formatShanghaiDate(start), formatShanghaiDate(now)]
}

/**
 * 零分母或无评价时统一显示 "-- / 暂无数据"。
 */
export function formatMetricRatio(value: number | null | undefined, unit = '%'): string {
  if (value === null || value === undefined || Number.isNaN(value)) {
    return '暂无数据'
  }
  return `${Number(value).toFixed(2)}${unit}`
}

export function formatMinutes(value: number | null | undefined): string {
  if (value === null || value === undefined || Number.isNaN(value)) {
    return '暂无数据'
  }
  return `${Number(value).toFixed(2)} 分钟`
}

export function formatCurrency(value: number | string | null | undefined): string {
  if (value === null || value === undefined || value === '') return '¥0.00'
  const num = Number(value)
  if (Number.isNaN(num)) return '¥0.00'
  return `¥${num.toFixed(2)}`
}

export function canReporterUrge(
  status: string,
  reporterId: number,
  currentUserId: number
): boolean {
  return reporterId === currentUserId && URGEABLE_STATUSES.has(status as OrderStatus)
}

export function canReporterInspect(
  status: string,
  reporterId: number,
  currentUserId: number
): boolean {
  return reporterId === currentUserId && status === 'TO_ACCEPT'
}

export function canReporterEvaluate(
  status: string,
  reporterId: number,
  currentUserId: number,
  alreadyEvaluated: boolean
): boolean {
  return reporterId === currentUserId && status === 'COMPLETED' && !alreadyEvaluated
}

export function isSysAdmin(roles: string[]): boolean {
  return roles.includes('SYS_ADMIN')
}

export function isAdmin(roles: string[]): boolean {
  return roles.includes('SYS_ADMIN') || roles.includes('LOGISTICS_ADMIN')
}

export function extractErrorTraceId(err: unknown): string | null {
  const anyErr = err as { response?: { data?: { traceId?: string } }; traceId?: string } | null
  return anyErr?.response?.data?.traceId ?? anyErr?.traceId ?? null
}
