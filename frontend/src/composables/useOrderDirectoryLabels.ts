import { ref } from 'vue'
import { request } from '@/api/http'
import type { QualityRepairRecordView } from '@/api/evaluation'
import type { OrderView } from '@/api/orders'
import {
  listActiveSkillCategories,
  listDictionary,
  listLocationOptions,
  listWorkers,
  type DictionaryItem,
  type WorkerDirectoryItem
} from '@/api/system'
import { useAuthStore } from '@/stores/auth'

interface AdminUserBrief {
  id: number
  username: string
  displayName: string
  status: string
}

function formatPerson(displayName?: string | null, username?: string | null, status?: string | null): string {
  const name = displayName?.trim() || username?.trim() || '未知用户'
  const account = username?.trim()
  const base = account && account !== name ? `${name}（${account}）` : name
  return status === 'DISABLED' ? `${base}（已停用）` : base
}

export function useOrderDirectoryLabels() {
  const authStore = useAuthStore()
  const categories = ref<Map<number, DictionaryItem>>(new Map())
  const locations = ref<Map<number, DictionaryItem>>(new Map())
  const categoryOptions = ref<DictionaryItem[]>([])
  const userLabels = ref<Map<number, string>>(new Map())
  const workerLabels = ref<Map<number, string>>(new Map())
  const loadedSessionVersion = ref<number>(-1)
  let loadingPromise: Promise<void> | null = null

  function resetIfSessionChanged() {
    if (loadedSessionVersion.value !== authStore.sessionVersion) {
      categories.value = new Map()
      locations.value = new Map()
      categoryOptions.value = []
      userLabels.value = new Map()
      workerLabels.value = new Map()
      loadedSessionVersion.value = authStore.sessionVersion
      loadingPromise = null
    }
  }

  function seedCurrentUser() {
    const user = authStore.currentUser
    if (!user?.userId) return
    const next = new Map(userLabels.value)
    if (!next.has(user.userId)) {
      next.set(user.userId, formatPerson(user.displayName, user.username))
      userLabels.value = next
    }
  }

  async function fetchAllPages<T>(
    loader: (page: number) => Promise<{ records: T[]; total: number; size: number }>
  ): Promise<T[]> {
    const first = await loader(1)
    const items = [...first.records]
    const pageSize = first.size > 0 ? first.size : 100
    const totalPages = Math.ceil(first.total / pageSize)
    if (totalPages > 1) {
      const rest = await Promise.all(
        Array.from({ length: totalPages - 1 }, (_, idx) => loader(idx + 2))
      )
      for (const page of rest) {
        items.push(...page.records)
      }
    }
    return items
  }

  async function ensureLoaded(): Promise<void> {
    resetIfSessionChanged()
    seedCurrentUser()
    if (!authStore.isAuthenticated) return
    if (loadingPromise) return loadingPromise

    const targetSession = authStore.sessionVersion
    loadingPromise = (async () => {
      const roles = authStore.currentUser?.roles ?? []
      const isSysAdmin = roles.includes('SYS_ADMIN')

      const tasks: Promise<void>[] = [
        fetchAllPages((page) => listActiveSkillCategories(page))
          .then((items) => {
            if (authStore.sessionVersion !== targetSession) return
            const map = new Map(categories.value)
            for (const item of items) map.set(item.id, item)
            categories.value = map
            categoryOptions.value = items
          })
          .catch(() => undefined),
        fetchAllPages((page) => listLocationOptions(page))
          .then((items) => {
            if (authStore.sessionVersion !== targetSession) return
            const map = new Map(locations.value)
            for (const item of items) map.set(item.id, item)
            locations.value = map
          })
          .catch(() => undefined)
      ]

      if (isSysAdmin) {
        tasks.push(
          fetchAllPages((page) => listDictionary('fault-types', { page, size: 100 }))
            .then((items) => {
              if (authStore.sessionVersion !== targetSession) return
              const map = new Map(categories.value)
              for (const item of items) map.set(item.id, item)
              categories.value = map
              if (categoryOptions.value.length === 0) {
                categoryOptions.value = items.filter((item) => item.status === 'ENABLED')
              }
            })
            .catch(() => undefined),
          fetchAllPages((page) => listDictionary('locations', { page, size: 100 }))
            .then((items) => {
              if (authStore.sessionVersion !== targetSession) return
              const map = new Map(locations.value)
              for (const item of items) map.set(item.id, item)
              locations.value = map
            })
            .catch(() => undefined),
          fetchAllPages<WorkerDirectoryItem>((page) => listWorkers({ page, size: 100 }))
            .then((items) => {
              if (authStore.sessionVersion !== targetSession) return
              const map = new Map(workerLabels.value)
              for (const item of items) {
                map.set(item.workerId, formatPerson(item.displayName, item.username, item.status))
              }
              workerLabels.value = map
            })
            .catch(() => undefined),
          request<AdminUserBrief[]>({ url: '/admin/users', method: 'get' })
            .then((items) => {
              if (authStore.sessionVersion !== targetSession) return
              const map = new Map(userLabels.value)
              for (const item of items) {
                map.set(item.id, formatPerson(item.displayName, item.username, item.status))
              }
              userLabels.value = map
            })
            .catch(() => undefined)
        )
      }

      await Promise.allSettled(tasks)
    })()

    return loadingPromise
  }

  function registerOrderWorker(order?: OrderView | null) {
    if (!order?.worker?.id) return
    const currentUser = authStore.currentUser
    if (currentUser?.userId && order.worker.userId === currentUser.userId) {
      const next = new Map(workerLabels.value)
      if (!next.has(order.worker.id)) {
        next.set(order.worker.id, formatPerson(currentUser.displayName, currentUser.username))
        workerLabels.value = next
      }
    }
  }

  function registerRepairRecords(records: QualityRepairRecordView[]) {
    if (!records || records.length === 0) return
    const next = new Map(workerLabels.value)
    let changed = false
    for (const record of records) {
      const name = record.workerName?.trim()
      if (record.workerId > 0 && name && !next.has(record.workerId)) {
        next.set(record.workerId, name)
        changed = true
      }
    }
    if (changed) {
      workerLabels.value = next
    }
  }

  function categoryLabel(categoryId?: number | null): string {
    if (categoryId == null) return '--'
    const item = categories.value.get(categoryId)
    if (!item) return `类别 #${categoryId}`
    return item.status === 'DISABLED' ? `${item.name}（已停用）` : item.name
  }

  function locationLabel(locationId?: number | null): string {
    if (locationId == null) return '--'
    const leaf = locations.value.get(locationId)
    if (!leaf) return `位置 #${locationId}`
    const names: string[] = []
    const visited = new Set<number>()
    let current: DictionaryItem | undefined = leaf
    let guard = 0
    while (current && !visited.has(current.id) && guard < 10) {
      visited.add(current.id)
      names.unshift(current.name)
      current = current.parentId != null ? locations.value.get(current.parentId) : undefined
      guard++
    }
    const path = names.join(' / ')
    return leaf.status === 'DISABLED' ? `${path}（已停用）` : path
  }

  function campusLabel(campusId?: number | null, locationId?: number | null): string {
    if (campusId != null) {
      const direct = locations.value.get(campusId)
      if (direct) {
        return direct.status === 'DISABLED' ? `${direct.name}（已停用）` : direct.name
      }
    }
    if (locationId != null) {
      const visited = new Set<number>()
      let current = locations.value.get(locationId)
      let guard = 0
      while (current && !visited.has(current.id) && guard < 10) {
        if (current.level === 1 && current.parentId == null) {
          return current.status === 'DISABLED' ? `${current.name}（已停用）` : current.name
        }
        visited.add(current.id)
        current = current.parentId != null ? locations.value.get(current.parentId) : undefined
        guard++
      }
    }
    if (campusId == null) return '未关联校区'
    return `校区 #${campusId}`
  }

  function reporterLabel(reporterId?: number | null): string {
    if (reporterId == null) return '--'
    return userLabels.value.get(reporterId) ?? `报修用户（#${reporterId}）`
  }

  function workerLabel(workerId?: number | null, workerUserId?: number | null): string {
    if (workerId == null) return '暂未分派'
    const direct = workerLabels.value.get(workerId)
    if (direct) return direct
    if (workerUserId != null) {
      const byUser = userLabels.value.get(workerUserId)
      if (byUser) return byUser
    }
    return `维修人员（#${workerId}）`
  }

  function actorLabel(actorUserId?: number | null): string {
    if (actorUserId == null) return '系统'
    return userLabels.value.get(actorUserId) ?? `用户（#${actorUserId}）`
  }

  return {
    categoryOptions,
    ensureLoaded,
    registerOrderWorker,
    registerRepairRecords,
    categoryLabel,
    locationLabel,
    campusLabel,
    reporterLabel,
    workerLabel,
    actorLabel
  }
}
