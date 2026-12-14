import { describe, expect, it } from 'vitest'
import { appMenus, filterMenus } from '../appMenus'
import { m4Pages } from '../../router/modules/m4-quality'

const groupsOf = (roles: string[]) => filterMenus(roles).map((g) => g.title)

describe('统一外壳菜单按角色聚合过滤', () => {
  it('无角色时不显示质量业务菜单', () => {
    const groups = filterMenus([])
    expect(groups.map((g) => g.title)).toEqual(['账号与系统（M1）'])
  })

  it('WORKER 只看到维修任务入口，不看到物料与管理员统计菜单', () => {
    expect(groupsOf(['WORKER'])).toEqual(['维修执行（M3）', '验收与统计（M4）', '账号与系统（M1）'])
    const items = filterMenus(['WORKER']).flatMap((g) => g.items.map((i) => i.path))
    expect(items).toContain('/maintenance/tasks')
    expect(items).not.toContain('/inventory/materials')
    expect(items).not.toContain('/statistics/overview')
  })

  it('LOGISTICS_ADMIN 看到物料库存与服务总览，看不到维修任务', () => {
    const items = filterMenus(['LOGISTICS_ADMIN']).flatMap((g) => g.items.map((i) => i.path))
    expect(items).toEqual(expect.arrayContaining(['/inventory/materials', '/inventory/requests', '/inventory/stock', '/statistics/overview', '/quality/workbench']))
    expect(items).not.toContain('/maintenance/tasks')
  })

  it('M4 菜单复用路由元数据，仅 SYS_ADMIN 可见审计与性能入口', () => {
    const m4Paths = (roles: string[]) => filterMenus(roles)
      .find((group) => group.title === '验收与统计（M4）')?.items.map((item) => item.path)
    expect(m4Paths(['SYS_ADMIN'])).toEqual(m4Pages.map((page) => page.path))
    expect(m4Paths(['LOGISTICS_ADMIN'])).toEqual(
      m4Pages.filter((page) => (page.meta?.roles as string[]).includes('LOGISTICS_ADMIN')).map((page) => page.path)
    )
    expect(m4Paths(['REPORTER'])).toEqual(['/quality/workbench', '/notifications'])
    expect(m4Paths(['WORKER'])).toEqual(['/quality/workbench', '/notifications'])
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
