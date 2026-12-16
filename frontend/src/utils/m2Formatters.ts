export const ORDER_STATUS_TEXT: Record<string, string> = {
  PENDING_REVIEW: '待审核',
  NEED_INFO: '待补充资料',
  REJECTED: '已驳回',
  TO_ASSIGN: '待派单',
  ASSIGNED: '待接单',
  PROCESSING: '维修中',
  TO_ACCEPT: '待验收',
  REWORK: '待返修',
  COMPLETED: '已完成',
  CANCELLED: '已撤销'
}

export const ORDER_STATUS_TAG: Record<string, 'primary' | 'success' | 'warning' | 'danger' | 'info'> = {
  PENDING_REVIEW: 'warning',
  NEED_INFO: 'warning',
  REJECTED: 'danger',
  TO_ASSIGN: 'primary',
  ASSIGNED: 'primary',
  PROCESSING: 'primary',
  TO_ACCEPT: 'warning',
  REWORK: 'danger',
  COMPLETED: 'success',
  CANCELLED: 'info'
}

export const PRIORITY_TEXT: Record<string, string> = {
  LOW: '低',
  NORMAL: '普通',
  HIGH: '紧急',
  URGENT: '特急'
}

export const FLOW_ACTION_TEXT: Record<string, string> = {
  REVIEW_APPROVE: '审核通过',
  REVIEW_REJECT: '审核驳回',
  REQUEST_INFO: '要求补充资料',
  RESUBMIT: '重新提交',
  CANCEL: '撤销工单',
  ASSIGN: '派单',
  CLAIM: '抢单',
  ACCEPT: '接单',
  DECLINE: '拒单',
  TRANSFER: '转派',
  COMPLETE_REPAIR: '完成维修',
  ACCEPT_RESULT: '验收通过',
  REQUEST_REWORK: '申请返修',
  REQUEUE_REWORK: '返修重派',
  REQUEUE_TIMEOUT: '超时重派'
}

export function statusText(status?: string) {
  return status ? (ORDER_STATUS_TEXT[status] ?? status) : '-'
}

export function statusTag(status?: string) {
  return status ? (ORDER_STATUS_TAG[status] ?? 'info') : 'info'
}

export function priorityText(priority?: string) {
  return priority ? (PRIORITY_TEXT[priority] ?? priority) : '-'
}

export function flowActionText(action?: string) {
  return action ? (FLOW_ACTION_TEXT[action] ?? action) : '-'
}

export { formatShanghaiTime as formatTime } from './m4Formatters'

import { formatShanghaiTime } from './m4Formatters'

const DEADLINE_NOT_APPLICABLE_STATUSES = new Set(['COMPLETED', 'CANCELLED', 'REJECTED'])

export function formatOrderDeadline(deadline?: string | null, status?: string): string {
  const formatted = formatShanghaiTime(deadline)
  if (formatted !== '--') return formatted
  return status && DEADLINE_NOT_APPLICABLE_STATUSES.has(status) ? '不适用' : '未设置时限'
}

export function deadlineLabelForStatus(status?: string): string {
  if (status === 'ASSIGNED') return '接单截止时间'
  if (status === 'PROCESSING') return '维修截止时间'
  return '当前阶段截止时间'
}
