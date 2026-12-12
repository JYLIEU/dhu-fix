import { describe, expect, it, vi } from 'vitest'
import { listDictionary, type DictionaryItem } from '../../api/system'
import { loadLocationContext, locationSummary } from '../locationPresentation'
vi.mock('../../api/system', () => ({ listDictionary: vi.fn() }))
const rows: DictionaryItem[] = [
  { id: 1, parentId: null, level: 1, name: '校区A', status: 'ENABLED' },
  { id: 2, parentId: 1, level: 2, name: '教学楼', status: 'ENABLED' },
  { id: 3, parentId: 2, level: 3, name: '101教室', status: 'ENABLED' }
]
describe('位置名称展示', () => {
  it.each([[0, '-', '-', '校区'], [1, '校区A', '-', '楼栋'], [2, '校区A', '教学楼', '报修地点']])('正确展示第%s级记录的业务上级', (i, campus, building, kind) => {
    expect(locationSummary(rows[Number(i)], new Map(rows.map(x => [x.id, x])))).toEqual({ campus, building, kind, problem: '' })
  })
  it('缺上级仅提示，不补造名称或修改数据', () => {
    const copy = structuredClone(rows[2]); expect(locationSummary(copy, new Map()).problem).toContain('缺失'); expect(copy).toEqual(rows[2])
  })
  it('停用上级仍显示历史名称并明确警告', () => {
    const index = new Map(rows.map(x => [x.id, { ...x }])); index.get(1)!.status = 'DISABLED'
    expect(locationSummary(rows[2], index)).toEqual({ campus: '校区A', building: '教学楼', kind: '报修地点', problem: '上级已停用' })
  })
  it('非法根关系不能伪装为正确层级', () => expect(locationSummary({ ...rows[0], parentId: 8 }, new Map()).problem).toContain('异常'))
  it('缺父名称通过已有管理分页查询，包含停用历史，字段不变', async () => {
    vi.mocked(listDictionary).mockResolvedValueOnce({ records: [rows[0]], total: 2, page: 1, size: 1 }).mockResolvedValueOnce({ records: [rows[1]], total: 2, page: 2, size: 1 })
    const index = await loadLocationContext([rows[2]])
    expect(listDictionary).toHaveBeenLastCalledWith('locations', { page: 2, size: 100 })
    expect(locationSummary(rows[2], index).campus).toBe('校区A')
  })
})
