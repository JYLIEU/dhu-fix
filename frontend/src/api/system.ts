import { request } from './http'

export type DictionaryType = 'locations' | 'fault-types'
export type DictionaryStatus = 'ENABLED' | 'DISABLED'
export interface DirectoryPage<T> { records: T[]; total: number; page: number; size: number }
export interface DictionaryItem { id: number; parentId: number | null; level: number | null; name: string; status: DictionaryStatus }
export function listLocationOptions(page: number, parentId?: number) {
  return request<DirectoryPage<DictionaryItem>>({ url: '/dictionaries/locations', params: { page, size: 100, parentId } })
}
export interface WorkerDirectoryItem {
  workerId: number; userId: number; username: string; displayName: string; status: DictionaryStatus
  workerRole: boolean; baseLocationId: number | null; baseLocationName: string | null; campusId: number | null
  onDuty: boolean; capacity: number; activeCount: number
}
export function listDictionary(type: DictionaryType, params: { page: number; size: number; keyword?: string; status?: DictionaryStatus }) {
  return request<DirectoryPage<DictionaryItem>>({ url: `/admin/dictionaries/${type}`, params })
}
export function setDictionaryStatus(type: DictionaryType, id: number, status: DictionaryStatus) {
  return request<void>({ url: `/admin/dictionaries/${type}/${id}/status`, method: 'put', data: { status } })
}
export function listWorkers(params: { page: number; size: number; keyword?: string; status?: DictionaryStatus }) {
  return request<DirectoryPage<WorkerDirectoryItem>>({ url: '/admin/workers', params })
}
export function createDictionary(type: DictionaryType, data: { name: string; parentId?: number; level?: number }) {
  return request<DictionaryItem>({ url: `/admin/dictionaries/${type}`, method: 'post', data })
}
export function renameDictionary(type: DictionaryType, id: number, name: string) {
  return request<DictionaryItem>({ url: `/admin/dictionaries/${type}/${id}/name`, method: 'put', data: { name } })
}
export function updateWorker(workerId: number, onDuty: boolean, capacity: number) {
  return request<void>({ url: '/admin/workers', method: 'put', data: { workerId, onDuty, capacity } })
}
export interface WorkerBaseLocation { id: number; name: string; campusId: number; campusName: string }
export function listWorkerBaseLocations(params: { page: number; size: number; keyword?: string }) {
  return request<DirectoryPage<WorkerBaseLocation>>({ url: '/admin/workers/base-locations', params })
}
export function changeWorkerBaseLocation(workerId: number, baseLocationId: number | null) {
  return request<void>({ url: `/admin/workers/${workerId}/base-location`, method: 'put', data: { baseLocationId } })
}
export interface WorkerSkillItem { categoryId: number; categoryName: string | null; categoryStatus: DictionaryStatus | null; proficiency: number }
export function listWorkerSkills(workerId: number) {
  return request<WorkerSkillItem[]>({ url: `/admin/workers/${workerId}/skills` })
}
export function addWorkerSkill(workerId: number, categoryId: number, proficiency: number) {
  return request<void>({ url: `/admin/workers/${workerId}/skills`, method: 'post', data: { categoryId, proficiency } })
}
export function changeWorkerSkill(workerId: number, categoryId: number, proficiency: number) {
  return request<void>({ url: `/admin/workers/${workerId}/skills/${categoryId}`, method: 'put', data: { proficiency } })
}
export function deleteWorkerSkill(workerId: number, categoryId: number) {
  return request<void>({ url: `/admin/workers/${workerId}/skills/${categoryId}`, method: 'delete' })
}
export function listActiveSkillCategories(page: number) {
  return request<DirectoryPage<DictionaryItem>>({ url: '/dictionaries/fault-types', params: { page, size: 100 } })
}
export interface WorkerAreaItem { locationId: number; name: string | null; level: number | null; parentId: number | null; status: DictionaryStatus | null; valid: boolean }
export function listWorkerAreas(workerId: number) {
  return request<WorkerAreaItem[]>({ url: `/admin/workers/${workerId}/areas` })
}
export function previewWorkerArea(workerId: number, locationId: number) {
  return request<{ name: string; registered: boolean; covered: WorkerAreaItem[] }>({
    url: `/admin/workers/${workerId}/areas/preview`, method: 'post', data: { locationId }
  })
}
export function addWorkerArea(workerId: number, locationId: number, confirmedLocationIds: number[] = []) {
  return request<void>({ url: `/admin/workers/${workerId}/areas`, method: 'post', data: confirmedLocationIds.length ? { locationId, confirmedLocationIds } : { locationId } })
}
export function deleteWorkerArea(workerId: number, locationId: number) {
  return request<void>({ url: `/admin/workers/${workerId}/areas/${locationId}`, method: 'delete' })
}
export interface WorkerAccount { userId: number; username: string; displayName: string; status: DictionaryStatus }
export function searchWorkerAccounts(params: { page: number; size: number; keyword?: string }) {
  return request<DirectoryPage<WorkerAccount>>({ url: '/admin/workers/accounts', params })
}

export interface WorkerAccountCreateRequest {
  username: string
  password: string
  displayName: string
}
export function createWorkerAccount(data: WorkerAccountCreateRequest) {
  return request<number>({ url: '/admin/workers/accounts', method: 'post', data })
}
export function createWorkerProfile(data: { userId: number; capacity: number; baseLocationId: number | null }) {
  return request<number>({ url: '/admin/workers', method: 'post', data })
}
