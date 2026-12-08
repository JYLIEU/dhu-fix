import { computed, ref } from 'vue'
import { listLocationOptions, type DictionaryItem } from '../api/system'

export interface LocationCreationForm { level: number; campusId?: number; buildingId?: number }

// 复用既有分页API；根查询会返回多层记录，不能把第一页当作全部校区。
export function useLocationParents(form: LocationCreationForm) {
  const campuses = ref<DictionaryItem[]>([]), buildings = ref<DictionaryItem[]>([])
  const campusesLoading = ref(false), buildingsLoading = ref(false)
  const campusFailed = ref(false), buildingFailed = ref(false)
  const campusMore = ref(false), buildingMore = ref(false)
  let campusPage = 0, buildingPage = 0, campusVersion = 0, buildingVersion = 0
  function clearBuildings() {
    buildingVersion++; form.buildingId = undefined; buildings.value = []; buildingPage = 0
    buildingsLoading.value = false; buildingFailed.value = false; buildingMore.value = false
  }
  function reset() {
    campusVersion++; clearBuildings(); form.campusId = undefined; campuses.value = []; campusPage = 0
    campusesLoading.value = false; campusFailed.value = false; campusMore.value = false
  }
  async function loadCampuses(append = false) {
    if (campusesLoading.value) return
    const version = ++campusVersion, page = append ? campusPage + 1 : 1
    campusesLoading.value = true; campusFailed.value = false
    try {
      const result = await listLocationOptions(page)
      if (version !== campusVersion) return
      const valid = result.records.filter(x => x.level === 1 && x.parentId === null && x.status === 'ENABLED')
      campuses.value = append ? [...campuses.value, ...valid] : valid
      campusPage = page; campusMore.value = page * result.size < result.total
    } catch { if (version === campusVersion) campusFailed.value = true }
    finally { if (version === campusVersion) campusesLoading.value = false }
  }
  const validCampus = computed(() => campuses.value.some(x => x.id === form.campusId))
  const validBuilding = computed(() => buildings.value.some(x => x.id === form.buildingId && x.parentId === form.campusId))
  async function loadBuildings(append = false) {
    if (buildingsLoading.value || !validCampus.value) return
    const version = ++buildingVersion, campus = form.campusId, page = append ? buildingPage + 1 : 1
    buildingsLoading.value = true; buildingFailed.value = false
    try {
      const result = await listLocationOptions(page, campus)
      if (version !== buildingVersion || campus !== form.campusId) return
      const valid = result.records.filter(x => x.level === 2 && x.parentId === campus && x.status === 'ENABLED')
      buildings.value = append ? [...buildings.value, ...valid] : valid
      buildingPage = page; buildingMore.value = page * result.size < result.total
    } catch { if (version === buildingVersion) buildingFailed.value = true }
    finally { if (version === buildingVersion) buildingsLoading.value = false }
  }
  async function changeCampus() { clearBuildings(); if (form.level === 3) await loadBuildings() }
  async function changeLevel() { reset(); if (form.level > 1) await loadCampuses() }
  const parentId = computed(() => form.level === 2 ? form.campusId : form.level === 3 ? form.buildingId : undefined)
  return { campuses, buildings, campusesLoading, buildingsLoading, campusFailed, buildingFailed, campusMore, buildingMore,
    validCampus, validBuilding, parentId, reset, loadCampuses, loadBuildings, changeCampus, changeLevel }
}
