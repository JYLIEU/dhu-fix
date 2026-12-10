import { beforeEach, describe, expect, it, vi } from 'vitest'
import { reactive } from 'vue'
import { useLocationParents } from '../useLocationParents'
import { listLocationOptions, type DictionaryItem } from '../../api/system'
vi.mock('../../api/system', () => ({ listLocationOptions: vi.fn() }))
const campus = (id: number): DictionaryItem => ({ id, name: `校区${id}`, parentId: null, level: 1, status: 'ENABLED' })
const building = (id: number, parentId: number): DictionaryItem => ({ id, name: '楼栋', parentId, level: 2, status: 'ENABLED' })
const result = (records: DictionaryItem[], total = records.length, size = 100) => ({ records, total, page: 1, size })
beforeEach(() => vi.resetAllMocks())
describe('位置创建业务选择', () => {
  it('校区不需要父节点，也不发送选项查询', async () => {
    const form = reactive({ level: 1 }), parents = useLocationParents(form)
    await parents.changeLevel(); expect(parents.parentId.value).toBeUndefined(); expect(listLocationOptions).not.toHaveBeenCalled()
  })
  it('楼栋选择校区，末级地点选择校区内楼栋，过滤无效层级', async () => {
    const form = reactive({ level: 2, campusId: undefined as number | undefined, buildingId: undefined as number | undefined })
    const parents = useLocationParents(form)
    vi.mocked(listLocationOptions).mockResolvedValueOnce(result([campus(1), building(2, 1), { ...campus(3), status: 'DISABLED' }]))
    await parents.changeLevel(); expect(parents.campuses.value.map(x => x.id)).toEqual([1])
    form.campusId = 1; await parents.changeCampus(); expect(parents.parentId.value).toBe(1)
    form.level = 3
    vi.mocked(listLocationOptions).mockResolvedValueOnce(result([building(2, 1), building(4, 9), { ...building(5, 1), status: 'DISABLED' }]))
    await parents.changeCampus(); expect(listLocationOptions).toHaveBeenLastCalledWith(1, 1)
    expect(parents.buildings.value.map(x => x.id)).toEqual([2]); form.buildingId = 2
    expect(parents.validBuilding.value).toBe(true); expect(parents.parentId.value).toBe(2)
  })
  it('更换校区清空原楼栋，旧异步返回不能覆盖新校区', async () => {
    const form = reactive({ level: 3, campusId: undefined as number | undefined, buildingId: 2 as number | undefined })
    const parents = useLocationParents(form)
    vi.mocked(listLocationOptions).mockResolvedValueOnce(result([campus(1), campus(9)])); await parents.loadCampuses()
    let oldResponse!: (value: ReturnType<typeof result>) => void
    vi.mocked(listLocationOptions).mockImplementationOnce(() => new Promise(resolve => { oldResponse = resolve }))
    form.campusId = 1; const first = parents.changeCampus(); expect(form.buildingId).toBeUndefined()
    vi.mocked(listLocationOptions).mockResolvedValueOnce(result([building(10, 9)])); form.campusId = 9; await parents.changeCampus()
    oldResponse(result([building(2, 1)])); await first
    expect(parents.buildings.value.map(x => x.id)).toEqual([10]); expect(form.buildingId).toBeUndefined()
  })
  it('关闭/重开时重置选择，旧校区查询不回填', async () => {
    const form = reactive({ level: 3, campusId: 1 as number | undefined, buildingId: 2 as number | undefined }), parents = useLocationParents(form)
    let finish!: (value: ReturnType<typeof result>) => void
    vi.mocked(listLocationOptions).mockImplementationOnce(() => new Promise(resolve => { finish = resolve }))
    const pending = parents.loadCampuses(); parents.reset(); finish(result([campus(1)])); await pending
    expect(form.campusId).toBeUndefined(); expect(form.buildingId).toBeUndefined(); expect(parents.campuses.value).toEqual([])
  })
  it('跨页查找校区，不把100条普通位置当成全部校区', async () => {
    const form = reactive({ level: 2 }), parents = useLocationParents(form)
    vi.mocked(listLocationOptions).mockResolvedValueOnce(result([building(2, 1)], 101)).mockResolvedValueOnce(result([campus(8)], 101))
    await parents.changeLevel(); expect(parents.campusMore.value).toBe(true); expect(parents.campuses.value).toEqual([])
    await parents.loadCampuses(true); expect(listLocationOptions).toHaveBeenLastCalledWith(2)
    expect(parents.campuses.value[0].id).toBe(8); expect(parents.campusMore.value).toBe(false)
  })
  it('楼栋分页与失败重试保留所选校区', async () => {
    const form = reactive({ level: 3, campusId: undefined as number | undefined }), parents = useLocationParents(form)
    vi.mocked(listLocationOptions).mockResolvedValueOnce(result([campus(1)])); await parents.loadCampuses(); form.campusId = 1
    vi.mocked(listLocationOptions).mockResolvedValueOnce(result([building(2, 1)], 101)); await parents.changeCampus()
    vi.mocked(listLocationOptions).mockRejectedValueOnce(new Error('network')); await parents.loadBuildings(true)
    expect(form.campusId).toBe(1); expect(parents.buildingFailed.value).toBe(true)
    vi.mocked(listLocationOptions).mockResolvedValueOnce(result([building(3, 1)], 101)); await parents.loadBuildings(true)
    expect(listLocationOptions).toHaveBeenLastCalledWith(2, 1); expect(parents.buildings.value.map(x => x.id)).toEqual([2, 3])
    expect(parents.buildingFailed.value).toBe(false)
  })
  it('未知校区不发楼栋请求', async () => {
    const parents = useLocationParents(reactive({ level: 3, campusId: 999 }))
    await parents.changeCampus(); expect(listLocationOptions).not.toHaveBeenCalled()
  })
})
