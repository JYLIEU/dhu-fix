import { describe, expect, it } from 'vitest'
import { appMenus, filterMenus } from '../appMenus'

const groupsOf = (roles: string[]) => filterMenus(roles).map((g) => g.title)

describe('统一外壳菜单按角色聚合过滤', () => {
  it('无角色时只看到不限制角色的菜单（验收工作台、账号与系统）', () => {
    const groups = filterMenus([])
    expect(groups.map((g) => g.title)).toEqual(['验收与统计（M4）', '账号与系统（M1）'])
  })

  it('WORKER 看到维修任务与物料库存入口，不看到管理员统计菜单（与后端 requireInventoryReader 对齐）', () => {
    expect(groupsOf(['WORKER'])).toEqual(['维修执行（M3）', '验收与统计（M4）', '账号与系统（M1）'])
    const items = filterMenus(['WORKER']).flatMap((g) => g.items.map((i) => i.path))
    expect(items).toContain('/maintenance/tasks')
    expect(items).toContain('/inventory/materials')
    expect(items).toContain('/inventory/requests')
    expect(items).toContain('/inventory/stock')
    expect(items).not.toContain('/statistics/overview')
  })

  it('LOGISTICS_ADMIN 看到物料库存与服务总览，看不到维修任务', () => {
    const items = filterMenus(['LOGISTICS_ADMIN']).flatMap((g) => g.items.map((i) => i.path))
    expect(items).toEqual(expect.arrayContaining(['/inventory/materials', '/inventory/requests', '/inventory/stock', '/statistics/overview', '/quality/workbench']))
    expect(items).not.toContain('/maintenance/tasks')
  })

  it('SYS_ADMIN 与 LOGISTICS_ADMIN 菜单一致', () => {
    expect(filterMenus(['SYS_ADMIN'])).toEqual(filterMenus(['LOGISTICS_ADMIN']))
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
