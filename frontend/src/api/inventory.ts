import { request } from './http'

export interface PageResult<T> {
  records: T[]
  total: number
  page: number
  size: number
}

export interface MaterialCategory {
  id: number
  name: string
  status: number
}

export interface Material {
  id: number
  sku: string
  categoryId: number
  name: string
  specification?: string
  unit: string
  unitPrice: number
  stockQuantity: number
  safeStock: number
  status: number
}

export interface StockRecordView {
  id: number
  materialId: number
  sku: string
  materialName: string
  unit: string
  movementType: 'INBOUND' | 'OUTBOUND' | 'RETURN'
  quantityDelta: number
  unitPrice: number
  operationKey: string
  operatorId: number
  balanceAfter: number
  createdAt: string
}

export interface MaterialRequestDetailView {
  detailId: number
  materialId: number
  sku: string
  materialName: string
  specification?: string
  unit: string
  quantity: number
  returnedQty: number
  consumedQty: number
  issueUnitPrice?: number
}

export interface MaterialRequestView {
  id: number
  repairRecordId: number
  orderId: number
  repairRound: number
  requesterId: number
  status: 'PENDING' | 'APPROVED' | 'ISSUED' | 'REJECTED' | 'CANCELLED'
  approverId?: number
  approvedAt?: string
  issuedAt?: string
  createdAt: string
  details: MaterialRequestDetailView[]
}

export interface MaterialQuery {
  categoryId?: number
  keyword?: string
  status?: number
  lowStockOnly?: boolean
  page?: number
  size?: number
}

export interface StockRecordQuery {
  materialId?: number
  movementType?: string
  from?: string
  to?: string
  page?: number
  size?: number
}

export interface MaterialRequestQuery {
  status?: string
  repairRecordId?: number
  orderId?: number
  page?: number
  size?: number
}

export interface MaterialPayload {
  sku: string
  categoryId: number
  name: string
  specification?: string
  unit: string
  unitPrice: number
  safeStock: number
}

export interface MaterialUpdatePayload {
  categoryId?: number
  name?: string
  specification?: string
  unit?: string
  unitPrice?: number
  safeStock?: number
  status?: number
}

export interface InboundPayload {
  materialId: number
  quantity: number
  unitPrice?: number
  operationKey: string
}

export interface MaterialRequestCreatePayload {
  repairRecordId: number
  details: Array<{ materialId: number; quantity: number }>
}

export interface MaterialReturnPayload {
  materialId: number
  quantity: number
  operationKey: string
  reason?: string
}

export function listCategories() {
  return request<MaterialCategory[]>({ url: '/material-categories', method: 'get' })
}

export function createCategory(payload: { name: string; status?: number }) {
  return request<MaterialCategory>({ url: '/material-categories', method: 'post', data: payload })
}

export function updateCategory(id: number, payload: { name: string; status?: number }) {
  return request<MaterialCategory>({ url: `/material-categories/${id}`, method: 'put', data: payload })
}

export function listMaterials(params: MaterialQuery) {
  return request<PageResult<Material>>({ url: '/materials', method: 'get', params })
}

export function createMaterial(payload: MaterialPayload) {
  return request<Material>({ url: '/materials', method: 'post', data: payload })
}

export function updateMaterial(id: number, payload: MaterialUpdatePayload) {
  return request<Material>({ url: `/materials/${id}`, method: 'put', data: payload })
}

export function inbound(payload: InboundPayload) {
  return request<StockRecordView>({ url: '/inventory/inbound', method: 'post', data: payload })
}

export function listStockRecords(params: StockRecordQuery) {
  return request<PageResult<StockRecordView>>({ url: '/inventory/records', method: 'get', params })
}

export function listLowStock() {
  return request<Material[]>({ url: '/inventory/alerts', method: 'get' })
}

export function listMaterialRequests(params: MaterialRequestQuery) {
  return request<PageResult<MaterialRequestView>>({ url: '/material-requests', method: 'get', params })
}

export function createMaterialRequest(payload: MaterialRequestCreatePayload) {
  return request<MaterialRequestView>({ url: '/material-requests', method: 'post', data: payload })
}

export function reviewMaterialRequest(id: number, approved: boolean, reason?: string) {
  return request<MaterialRequestView>({
    url: `/material-requests/${id}/review`,
    method: 'post',
    data: { approved, reason }
  })
}

export function outboundMaterialRequest(id: number) {
  return request<MaterialRequestView>({ url: `/material-requests/${id}/outbound`, method: 'post' })
}

export function returnMaterial(id: number, payload: MaterialReturnPayload) {
  return request<MaterialRequestView>({
    url: `/material-requests/${id}/return`,
    method: 'post',
    data: payload
  })
}
