import { beforeEach, describe, expect, it, vi } from 'vitest'
import { listActiveSkillCategories, listLocationOptions, type DictionaryItem } from '../../api/system'

vi.mock('../../api/system', () => ({
  listActiveSkillCategories: vi.fn(),
  listLocationOptions: vi.fn()
}))

const category = (id: number): DictionaryItem => ({ id, name: `类别${id}`, parentId: null, level: null, status: 'ENABLED' })
const room = (id: number): DictionaryItem => ({ id, name: `位置${id}`, parentId: 1, level: 3, status: 'ENABLED' })
const campus = (id: number): DictionaryItem => ({ id, name: `校区${id}`, parentId: null, level: 1, status: 'ENABLED' })
const page = (records: DictionaryItem[]) => ({ records, total: records.length, page: 1, size: 100 })

// composable 使用会话级模块缓存，每个用例用独立模块实例避免互相污染。
async function freshNames() {
  vi.resetModules()
  const { useDictionaryNames } = await import('../useDictionaryNames')
  return useDictionaryNames()
}

beforeEach(() => vi.resetAllMocks())

describe('字典ID名称解析', () => {
  it('把类别、位置、校区ID解析为中文名称', async () => {
    vi.mocked(listActiveSkillCategories).mockResolvedValueOnce(page([category(7), category(8)]) as never)
    vi.mocked(listLocationOptions).mockResolvedValueOnce(page([campus(1), room(9), room(10)]) as never)
    const names = await freshNames()
    await names.loadPromise

    expect(names.categoryName(7)).toBe('类别7')
    expect(names.categoryName(8)).toBe('类别8')
    expect(names.locationName(9)).toBe('位置9')
    expect(names.campusName(1)).toBe('校区1')
    expect(names.failed.value).toBe(false)
  })

  it('未知ID降级展示带编号的占位文本，nullID返回占位符', async () => {
    vi.mocked(listActiveSkillCategories).mockResolvedValueOnce(page([category(7)]) as never)
    vi.mocked(listLocationOptions).mockResolvedValueOnce(page([campus(1)]) as never)
    const names = await freshNames()
    await names.loadPromise

    expect(names.categoryName(999)).toBe('类别#999')
    expect(names.locationName(null)).toBe('-')
    expect(names.campusName(undefined)).toBe('-')
  })

  it('字典超过一页时继续翻页加载全部记录', async () => {
    vi.mocked(listActiveSkillCategories)
      .mockResolvedValueOnce(({ records: [category(1)], total: 2, page: 1, size: 1 }) as never)
      .mockResolvedValueOnce(({ records: [category(2)], total: 2, page: 2, size: 1 }) as never)
    vi.mocked(listLocationOptions)
      .mockResolvedValueOnce(({ records: [campus(1)], total: 3, page: 1, size: 1 }) as never)
      .mockResolvedValueOnce(({ records: [room(2)], total: 3, page: 2, size: 1 }) as never)
      .mockResolvedValueOnce(({ records: [room(3)], total: 3, page: 3, size: 1 }) as never)
    const names = await freshNames()
    await names.loadPromise

    expect(names.categoryName(2)).toBe('类别2')
    expect(names.locationName(3)).toBe('位置3')
    expect(listActiveSkillCategories).toHaveBeenCalledTimes(2)
    expect(listLocationOptions).toHaveBeenCalledTimes(3)
  })

  it('加载失败时failed置位且占位文本降级，下次调用自动重试', async () => {
    vi.mocked(listActiveSkillCategories).mockRejectedValueOnce(new Error('网络异常') as never)
    const names = await freshNames()
    await names.loadPromise

    expect(names.failed.value).toBe(true)
    expect(names.categoryName(7)).toBe('类别#7')

    vi.mocked(listActiveSkillCategories).mockResolvedValueOnce(page([category(7)]) as never)
    vi.mocked(listLocationOptions).mockResolvedValueOnce(page([campus(1)]) as never)
    const names2 = await freshNames()
    await names2.loadPromise

    expect(names2.categoryName(7)).toBe('类别7')
  })

  it('会话内复用已加载字典，不重复请求', async () => {
    vi.mocked(listActiveSkillCategories).mockResolvedValue(page([category(7)]) as never)
    vi.mocked(listLocationOptions).mockResolvedValue(page([campus(1)]) as never)
    vi.resetModules()
    const { useDictionaryNames } = await import('../useDictionaryNames')
    await useDictionaryNames().loadPromise
    await useDictionaryNames().loadPromise

    expect(listActiveSkillCategories).toHaveBeenCalledTimes(1)
    expect(listLocationOptions).toHaveBeenCalledTimes(1)
  })
})
