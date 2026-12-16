import { ref } from 'vue'
import { listActiveSkillCategories, listLocationOptions, type DictionaryItem } from '../api/system'

export type NameResolver = (id?: number | null) => string

const categoryItems = ref<DictionaryItem[]>([])
const locationItems = ref<DictionaryItem[]>([])
const failed = ref(false)
let loaded = false
let loading: Promise<void> | null = null

async function loadAll() {
  const [categoryPage, locationPage] = await Promise.all([
    listActiveSkillCategories(1),
    listLocationOptions(1)
  ])
  const categories = [...categoryPage.records]
  const locations = [...locationPage.records]
  for (let page = 2; categories.length < categoryPage.total; page++) {
    categories.push(...(await listActiveSkillCategories(page)).records)
  }
  for (let page = 2; locations.length < locationPage.total; page++) {
    locations.push(...(await listLocationOptions(page)).records)
  }
  categoryItems.value = categories
  locationItems.value = locations
}

function findName(items: DictionaryItem[], id: number | null | undefined, fallbackLabel: string): string {
  if (id == null) return '-'
  const item = items.find(x => x.id === id)
  return item ? item.name : `${fallbackLabel}#${id}`
}

/**
 * 把类别/位置/校区 ID 解析成中文名称。字典在登录会话内基本不变，
 * 多个页面共享一次会话级加载；失败后下次调用自动重试。
 */
export function useDictionaryNames() {
  if (!loaded && !loading) {
    failed.value = false
    loading = loadAll()
      .then(() => { loaded = true })
      .catch(() => { failed.value = true })
      .finally(() => { loading = null })
  }
  const categoryName: NameResolver = id => findName(categoryItems.value, id, '类别')
  const locationName: NameResolver = id => findName(locationItems.value, id, '位置')
  const campusName: NameResolver = id => findName(locationItems.value, id, '校区')
  return { categoryName, locationName, campusName, categoryItems, locationItems, failed, loadPromise: loading ?? Promise.resolve() }
}
