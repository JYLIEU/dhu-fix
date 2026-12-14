import { describe, expect, it } from 'vitest'
import { appMenus, filterMenus } from '../appMenus'

const groupsOf = (roles: string[]) => filterMenus(roles).map((g) => g.title)

describe('统一外壳菜单按角色聚合过滤', () => {
  it('无角色时只看到不限制角色的菜单（报修工单、验收工作台、账号与系统）', () => {
    const groups = filterMenus([])
    expect(groups.map((g) => g.title)).toEqual(['报修与工单（M2）', '验收与统计（M4）', '账号与系统（M1）'])
  })

  it('WORKER 看到维修任务与抢单大厅，不看到物料与管理员统计菜单', () => {
    expect(groupsOf(['WORKER'])).toEqual(['维修执行（M3）', '报修与工单（M2）', '验收与统计（M4）', '账号与系统（M1）'])
    const items = filterMenus(['WORKER']).flatMap((g) => g.items.map((i) => i.path))
    expect(items).toContain('/maintenance/tasks')
    expect(items).toContain('/m2/claim')
    expect(items).not.toContain('/inventory/materials')
    expect(items).not.toContain('/statistics/overview')
    expect(items).not.toContain('/m2/review')
  })

  it('LOGISTICS_ADMIN 看到物料库存与服务总览，看不到维修任务', () => {
    const items = filterMenus(['LOGISTICS_ADMIN']).flatMap((g) => g.items.map((i) => i.path))
    expect(items).toEqual(expect.arrayContaining(['/inventory/materials', '/inventory/requests', '/inventory/stock', '/statistics/overview', '/quality/workbench']))
    expect(items).not.toContain('/maintenance/tasks')
  })

  it('SYS_ADMIN 与 LOGISTICS_ADMIN 菜单一致', () => {
    expect(filterMenus(['SYS_ADMIN'])).toEqual(filterMenus(['LOGISTICS_ADMIN']))
  })

  it('LOGISTICS_ADMIN 看到工单审核与调度中心，WORKER 看不到', () => {
    const items = filterMenus(['LOGISTICS_ADMIN']).flatMap((g) => g.items.map((i) => i.path))
    expect(items).toContain('/m2/review')
    expect(items).toContain('/m2/dispatch')
    expect(items).not.toContain('/m2/claim')
    expect(items).toContain('/m2/orders')
  })

  it('REPORTER 看到报修入口，看不到维修任务与物料库存', () => {
    const items = filterMenus(['REPORTER']).flatMap((g) => g.items.map((i) => i.path))
    expect(items).toEqual(expect.arrayContaining(['/m2/orders', '/m2/orders/create', '/quality/workbench']))
    expect(items).not.toContain('/maintenance/tasks')
    expect(items).not.toContain('/inventory/materials')
  })

  it('双角色并集可见，WORKER+LOGISTICS_ADMIN 同时看到任务与库存', () => {
    const items = filterMenus(['WORKER', 'LOGISTICS_ADMIN']).flatMap((g) => g.items.map((i) => i.path))
    expect(items).toContain('/maintenance/tasks')
    expect(items).toContain('/inventory/materials')
  })

  it('每个菜单项 path 唯一，避免侧栏出现重复入口', () => {
    const paths = appMenus.flatMap((g) => g.items.map((i) => i.path))
    expect(new Set(paths).size).toBe(paths.length)
  })
})
