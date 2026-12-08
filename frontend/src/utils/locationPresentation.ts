import { listDictionary, type DictionaryItem } from '../api/system'

// 仅查询当前展示记录缺少的上级；使用管理端接口以保留停用历史位置名称。
export async function loadLocationContext(rows: DictionaryItem[]) {
  const index = new Map(rows.map(row => [row.id, row]))
  const missingParents = () => [...index.values()].some(row => row.parentId !== null && !index.has(row.parentId))
  for (let page = 1; missingParents(); page++) {
    const result = await listDictionary('locations', { page, size: 100 })
    for (const row of result.records) index.set(row.id, row)
    if (!result.records.length || result.size <= 0 || page * result.size >= result.total) break
  }
  return index
}

export function locationSummary(row: DictionaryItem, index: Map<number, DictionaryItem>) {
  const parent = row.parentId === null ? undefined : index.get(row.parentId)
  const campus = row.level === 2 ? parent : parent?.parentId == null ? undefined : index.get(parent.parentId)
  const kind = row.level === 1 ? '校区' : row.level === 2 ? '楼栋' : row.level === 3 ? '报修地点' : '未知类型'
  const valid = row.level === 1 ? row.parentId === null
    : row.level === 2 ? parent?.level === 1 && parent.parentId === null
    : row.level === 3 && parent?.level === 2 && campus?.level === 1 && campus.parentId === null
  const problem = !valid ? '层级关系异常或上级缺失' : parent?.status === 'DISABLED' || campus?.status === 'DISABLED' ? '上级已停用' : ''
  return {
    kind, campus: row.level === 1 ? '-' : campus?.name ?? '未找到所属校区',
    building: row.level === 3 ? parent?.name ?? '未找到所属楼栋' : '-', problem
  }
}
