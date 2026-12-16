export type TagType = 'info' | 'warning' | 'danger' | 'primary' | 'success'

export interface DisplayMeta {
  label: string
  tagType: TagType
  description?: string
}

export interface SelectOptionItem {
  label: string
  value: string
}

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

export const ORDER_STATUS_META: Record<OrderStatus, DisplayMeta> = {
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

export function formatOrderStatus(status: string): DisplayMeta {
  return ORDER_STATUS_META[status as OrderStatus] ?? { label: '状态待确认', tagType: 'info' }
}

export const USER_ROLE_LABELS: Record<string, string> = {
  REPORTER: '普通报修用户',
  WORKER: '维修人员',
  LOGISTICS_ADMIN: '后勤管理员',
  SYS_ADMIN: '系统管理员'
}

export function formatUserRole(role: string): string {
  return USER_ROLE_LABELS[role] ?? '其他角色'
}

export const NOTIFICATION_TYPE_META: Record<string, DisplayMeta> = {
  ORDER_PROGRESS: { label: '工单进度', tagType: 'primary' },
  URGE: { label: '报修催办', tagType: 'warning' },
  SLA_ALERT: { label: '超时预警', tagType: 'danger' },
  SYSTEM: { label: '系统通知', tagType: 'info' }
}

export const NOTIFICATION_TYPE_OPTIONS: SelectOptionItem[] = [
  { label: '工单进度', value: 'ORDER_PROGRESS' },
  { label: '报修催办', value: 'URGE' },
  { label: '超时预警', value: 'SLA_ALERT' },
  { label: '系统通知', value: 'SYSTEM' }
]

export function formatNotificationType(type: string): DisplayMeta {
  return NOTIFICATION_TYPE_META[type] ?? { label: '系统消息', tagType: 'info' }
}

export function formatNotificationContent(type: string, content: string, eventKey = ''): string {
  if ((/^order:\d+:v\d+:(ASSIGN|CLAIM)$/.test(eventKey) || eventKey.startsWith('sla:reassigned:'))
      && !content.includes('以当前维修任务为准')) {
    return `${content} 请以当前维修任务为准。`
  }
  if (type !== 'URGE') return content
  return content.replace(/（当前状态：([A-Z_]+)）/, (_, status: string) => `（当前状态：${formatOrderStatus(status).label}）`)
}

export const SLA_PRIORITY_META: Record<string, DisplayMeta> = {
  URGENT: { label: '紧急', tagType: 'danger' },
  HIGH: { label: '高优先级', tagType: 'warning' },
  NORMAL: { label: '普通', tagType: 'info' }
}

export function formatSlaPriority(priority: string): DisplayMeta {
  return SLA_PRIORITY_META[priority] ?? { label: '优先级待确认', tagType: 'info' }
}

export const SLA_EVENT_TYPE_META: Record<string, DisplayMeta> = {
  ACCEPT_TIMEOUT: {
    label: '接单超时',
    tagType: 'warning',
    description: '维修人员超过规定时限未确认接单'
  },
  REPAIR_TIMEOUT: {
    label: '维修超时',
    tagType: 'danger',
    description: '工单超过规定维修时限尚未完工'
  },
  TO_ASSIGN_REMIND: {
    label: '待派单提醒',
    tagType: 'info',
    description: '工单长时间处于待派单状态'
  },
  TO_ACCEPT_REMIND: {
    label: '待验收提醒',
    tagType: 'primary',
    description: '维修已完成，提醒报修人尽快验收'
  }
}

export const SLA_EVENT_TYPE_OPTIONS: SelectOptionItem[] = [
  { label: '接单超时', value: 'ACCEPT_TIMEOUT' },
  { label: '维修超时', value: 'REPAIR_TIMEOUT' },
  { label: '待派单提醒', value: 'TO_ASSIGN_REMIND' },
  { label: '待验收提醒', value: 'TO_ACCEPT_REMIND' }
]

export function formatSlaEventType(eventType: string): DisplayMeta {
  return SLA_EVENT_TYPE_META[eventType] ?? { label: '其他预警', tagType: 'info' }
}

export const SLA_EVENT_STATUS_META: Record<string, DisplayMeta> = {
  PENDING: { label: '待处理', tagType: 'warning' },
  PROCESSING: { label: '处理中', tagType: 'primary' },
  RETRY_WAIT: { label: '等待重试', tagType: 'warning' },
  NOTIFIED: { label: '已发送提醒', tagType: 'info' },
  REASSIGNED: { label: '已自动改派', tagType: 'success' },
  SKIPPED_CONFLICT: { label: '状态变更已跳过', tagType: 'info' },
  ESCALATED: { label: '需人工介入', tagType: 'danger' },
  FAILED: { label: '处理失败', tagType: 'danger' }
}

export const SLA_EVENT_STATUS_OPTIONS: SelectOptionItem[] = [
  { label: '已自动改派', value: 'REASSIGNED' },
  { label: '需人工介入', value: 'ESCALATED' },
  { label: '等待重试', value: 'RETRY_WAIT' },
  { label: '处理失败', value: 'FAILED' },
  { label: '状态变更已跳过', value: 'SKIPPED_CONFLICT' },
  { label: '已发送提醒', value: 'NOTIFIED' },
  { label: '待处理', value: 'PENDING' },
  { label: '处理中', value: 'PROCESSING' }
]

export function formatSlaEventStatus(status: string): DisplayMeta {
  return SLA_EVENT_STATUS_META[status] ?? { label: '状态待确认', tagType: 'info' }
}

export const AUDIT_ACTION_LABELS: Record<string, string> = {
  AUTH_LOGIN: '用户登录',
  AUTH_LOGOUT: '用户退出',
  AUTH_REGISTER: '注册账号',
  AUTH_PASSWORD_CHANGE: '修改密码',
  ADMIN_CAMPUS_GRANT_REQUEST: '授予校区管理权限',
  ADMIN_CAMPUS_REVOKE_REQUEST: '撤销校区管理权限',
  DICTIONARY_CREATE: '新增基础目录项',
  DICTIONARY_RENAME: '修改基础目录名称',
  DICTIONARY_STATUS_CHANGE: '启用或停用基础目录项',
  WORKER_ACCOUNT_CREATE: '创建维修人员账号',
  WORKER_PROFILE_CREATE: '创建维修人员档案',
  WORKER_PROFILE_UPDATE: '更新维修人员档案',
  WORKER_BASE_LOCATION_CHANGE: '调整维修人员驻点',
  WORKER_SKILL_ADD: '添加维修技能',
  WORKER_SKILL_UPDATE: '更新维修技能',
  WORKER_SKILL_DELETE: '移除维修技能',
  WORKER_AREA_ADD: '添加维修服务区域',
  WORKER_AREA_DELETE: '移除维修服务区域',
  ORDER_INSPECTION: '工单验收',
  ORDER_EVALUATE: '服务评价',
  ORDER_URGE: '工单催办',
  SLA_RULE_PUBLISH: '调整服务时限标准',
  ORDER_CREATE: '提交报修工单',
  ORDER_TRANSITION: '工单状态流转',
  ORDER_ATTACHMENT_BIND: '绑定工单附件',
  ORDER_AUTO_DISPATCH: '自动派单',
  ORDER_MANUAL_DISPATCH: '人工派单',
  ORDER_CLAIM: '维修抢单',
  ORDER_TRANSFER: '维修转派',
  ORDER_REASSIGN_EXPIRED: '超时自动重派',
  SLA_LOCAL_EXECUTE: '单工单 SLA 验收处置',
  NOTIFICATION_LOCAL_COMPENSATE: '单工单通知补偿',
  ORDER_REDISPATCH_REWORK: '返修重新派单',
  ORDER_BATCH_DISPATCH: '批量自动派单',
  REPAIR_ACCEPT: '确认接单',
  REPAIR_DECLINE: '维修拒单',
  REPAIR_PROGRESS: '登记维修进度',
  REPAIR_COMPLETE: '提交维修完工',
  MATERIAL_CREATE: '新增物料',
  MATERIAL_UPDATE: '更新物料',
  MATERIAL_CATEGORY_CREATE: '新增物料分类',
  MATERIAL_CATEGORY_UPDATE: '更新物料分类',
  STOCK_INBOUND: '物料入库',
  MATERIAL_REQUEST_CREATE: '提交领料申请',
  MATERIAL_REQUEST_REVIEW: '审核领料申请',
  MATERIAL_REQUEST_OUTBOUND: '物料出库',
  MATERIAL_REQUEST_RETURN: '物料退库'
}

export const AUDIT_ACTION_OPTIONS: SelectOptionItem[] = Object.entries(AUDIT_ACTION_LABELS).map(
  ([value, label]) => ({ value, label })
)

export function formatAuditAction(action: string): string {
  return AUDIT_ACTION_LABELS[action] ?? '其他操作'
}

export const AUDIT_TARGET_TYPE_LABELS: Record<string, string> = {
  REPAIR_ORDER: '报修工单',
  SLA_RULE: '服务时限标准',
  SLA_EVENT: '超时预警事件',
  NOTIFICATION: '站内消息',
  FILE_METADATA: '附件',
  MATERIAL: '维修物料',
  MATERIAL_CATEGORY: '物料分类',
  MATERIAL_REQUEST: '领料申请',
  SYS_USER: '系统账号',
  SYS_USER_CAMPUS: '校区管理权限',
  DICTIONARY: '基础目录',
  WORKER_PROFILE: '维修人员档案',
  WORKER_SKILL: '维修技能',
  WORKER_AREA: '维修服务区域'
}

export function formatAuditTarget(targetType: string, targetId?: string | null, targetName?: string | null): string {
  const typeLabel = AUDIT_TARGET_TYPE_LABELS[targetType] ?? '业务对象'
  if (targetName?.trim()) {
    return `${typeLabel}（${targetName.trim()}）`
  }
  if (!targetId?.trim()) {
    return typeLabel
  }
  if (targetType === 'SLA_RULE' && SLA_PRIORITY_META[targetId]) {
    return `${typeLabel}（${SLA_PRIORITY_META[targetId].label}）`
  }
  return `${typeLabel} #${targetId}`
}

export const AUDIT_OUTCOME_META: Record<string, DisplayMeta> = {
  SUCCESS: { label: '执行成功', tagType: 'success' },
  ROLLED_BACK: { label: '操作已回滚', tagType: 'warning' },
  FAILED: { label: '执行失败', tagType: 'danger' }
}

export const AUDIT_OUTCOME_OPTIONS: SelectOptionItem[] = [
  { label: '执行成功', value: 'SUCCESS' },
  { label: '操作已回滚', value: 'ROLLED_BACK' },
  { label: '执行失败', value: 'FAILED' }
]

export function formatAuditOutcome(outcome: string): DisplayMeta {
  return AUDIT_OUTCOME_META[outcome] ?? { label: '结果未识别', tagType: 'info' }
}

export function shanghaiPickerTimeToUtc(value?: string): string | undefined {
  if (!value) return undefined
  const date = new Date(`${value}+08:00`)
  return Number.isNaN(date.getTime()) ? undefined : date.toISOString()
}

export const MAX_SLA_RULE_MINUTES = 2_147_483_647

export function parseSlaRuleMinutes(input: string): number | undefined {
  if (!input || /[^0-9]/.test(input)) return undefined
  const minutes = Number(input)
  return minutes >= 1 && minutes <= MAX_SLA_RULE_MINUTES ? minutes : undefined
}

export function formatRuleDuration(minutes: number | null | undefined): string {
  if (minutes === null || minutes === undefined || Number.isNaN(minutes)) {
    return '暂无数据'
  }
  const value = Math.round(Number(minutes))
  if (value < 60) {
    return `${value} 分钟`
  }
  const hours = Number((value / 60).toFixed(1))
  const approximation = value % 6 === 0 ? '' : '约 '
  return `${value} 分钟（${approximation}${hours} 小时）`
}

/**
 * 将后端返回的 UTC ISO 时间转为 Asia/Shanghai (UTC+8) 展示文本。
 */
export function formatShanghaiTime(utcIso?: string | null): string {
  if (!utcIso || !/(?:Z|[+-]\d{2}:?\d{2})$/i.test(utcIso)) return '--'
  const d = new Date(utcIso)
  if (Number.isNaN(d.getTime())) return '--'
  const parts = new Intl.DateTimeFormat('en-GB', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
    hourCycle: 'h23'
  }).formatToParts(d)
  const map = Object.fromEntries(parts.map((part) => [part.type, part.value]))
  const hour = map.hour === '24' ? '00' : map.hour
  return `${map.year}-${map.month}-${map.day} ${hour}:${map.minute}:${map.second}（北京时间）`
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
