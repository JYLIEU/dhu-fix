import { computed, reactive, ref } from 'vue'

interface SlaEventFilters {
  orderId?: number
  campusId?: number
  keyword: string
  eventType?: string
  status?: string
}

export function useSlaEventFilters(initial: SlaEventFilters, initialPage: number) {
  const filters = reactive({ ...initial })
  const query = reactive({ ...initial, page: initialPage, size: 20 })
  const unavailableCampusId = ref<number>()
  const sourceCampusUnavailable = computed(() => (
    unavailableCampusId.value !== undefined && query.campusId === unavailableCampusId.value
  ))

  function markUnavailableCampus(campusId: number) {
    unavailableCampusId.value = campusId
  }

  function applyFilters() {
    if (filters.campusId !== undefined) unavailableCampusId.value = undefined
    Object.assign(query, filters, { page: 1, campusId: filters.campusId ?? unavailableCampusId.value })
  }

  function clearCampusScope() {
    unavailableCampusId.value = undefined
    filters.campusId = undefined
    applyFilters()
  }

  return { filters, query, sourceCampusUnavailable, markUnavailableCampus, applyFilters, clearCampusScope }
}
