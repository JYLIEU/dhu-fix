import { request } from './http'

export interface InspectionSubmitPayload {
  expectedVersion: number
  passed: boolean
  reason?: string
}

export interface AcceptanceRecord {
  id: number
  orderId: number
  repairRound: number
  reporterId: number
  passed: boolean
  reason: string | null
  createdAt: string
}

export interface EvaluationSubmitPayload {
  speedScore: number
  attitudeScore: number
  qualityScore: number
  content?: string
}

export interface EvaluationRecord {
  id: number
  orderId: number
  reporterId: number
  workerId: number
  speedScore: number
  attitudeScore: number
  qualityScore: number
  avgScore: number
  content: string | null
  createdAt: string
}

const USE_MOCK = import.meta.env.VITE_USE_MOCK === 'true'

export async function submitInspection(
  orderId: number,
  payload: InspectionSubmitPayload
): Promise<AcceptanceRecord> {
  if (USE_MOCK) {
    return {
      id: Date.now(),
      orderId,
      repairRound: 1,
      reporterId: 2001,
      passed: payload.passed,
      reason: payload.reason ?? null,
      createdAt: new Date().toISOString()
    }
  }
  return request<AcceptanceRecord>({
    url: `/orders/${orderId}/inspection`,
    method: 'POST',
    data: payload
  })
}

export async function listAcceptances(orderId: number): Promise<AcceptanceRecord[]> {
  if (USE_MOCK) {
    return [
      {
        id: 1,
        orderId,
        repairRound: 1,
        reporterId: 2001,
        passed: false,
        reason: '水龙头接口仍有渗水',
        createdAt: '2026-12-01T02:00:00Z'
      }
    ]
  }
  return request<AcceptanceRecord[]>({
    url: `/orders/${orderId}/acceptances`,
    method: 'GET'
  })
}

export async function submitEvaluation(
  orderId: number,
  payload: EvaluationSubmitPayload
): Promise<EvaluationRecord> {
  if (USE_MOCK) {
    const avg = Number(
      ((payload.speedScore + payload.attitudeScore + payload.qualityScore) / 3).toFixed(2)
    )
    return {
      id: Date.now(),
      orderId,
      reporterId: 2001,
      workerId: 101,
      ...payload,
      avgScore: avg,
      content: payload.content ?? null,
      createdAt: new Date().toISOString()
    }
  }
  return request<EvaluationRecord>({
    url: `/orders/${orderId}/evaluation`,
    method: 'POST',
    data: payload
  })
}

export async function getEvaluation(orderId: number): Promise<EvaluationRecord | null> {
  if (USE_MOCK) {
    return null
  }
  return request<EvaluationRecord | null>({
    url: `/orders/${orderId}/evaluation`,
    method: 'GET'
  })
}
