import { describe, expect, it } from 'vitest'
import { appMenus, filterMenus } from '../appMenus'
import { m4Pages } from '../../router/modules/m4-quality'

const groupsOf = (roles: string[]) => filterMenus(roles).map((g) => g.title)
const pathsOf = (roles: string[]) => filterMenus(roles).flatMap((group) => group.items.map((item) => item.path))
/** 合并后「维修服务」分组下所有二级菜单（页内 tab）的路径集合。 */
const serviceTabs = (roles: string[]) => filterMenus(roles)
  .find((group) => group.title === '维修服务（M2/M3）')
  ?.items.flatMap((item) => item.tabs?.map((tab) => tab.path) ?? []) ?? []

describe('统一外壳菜单按角色聚合过滤', () => {
  it('无角色时仅显示 M1 账号与系统菜单', () => {
    expect(groupsOf([])).toEqual(['账号与系统（M1）'])
    expect(pathsOf([])).toEqual(['/account/profile'])
  })

  it('WORKER 只有维修工作入口，二级含维修工单、抢单大厅与物料目录，看不到管理页面', () => {
    expect(groupsOf(['WORKER'])).toEqual(['维修服务（M2/M3）', '验收与统计（M4）', '账号与系统（M1）'])
    const items = pathsOf(['WORKER'])
    expect(items).toContain('/maintenance/tasks')
    expect(items).not.toContain('/inventory/materials')
    expect(items).not.toContain('/statistics/overview')
    const tabs = serviceTabs(['WORKER'])
    expect(tabs).toEqual(expect.arrayContaining(['/maintenance/tasks', '/m2/orders', '/m2/claim', '/inventory/materials', '/m2/orders/create']))
    expect(tabs).not.toContain('/inventory/requests')
    expect(tabs).not.toContain('/inventory/stock')
    expect(tabs).not.toContain('/m2/review')
    expect(tabs).not.toContain('/m2/dispatch')
  })

  it('LOGISTICS_ADMIN 看到工单管理与物料管理，看不到维修任务', () => {
    const items = pathsOf(['LOGISTICS_ADMIN'])
    expect(items).toEqual(expect.arrayContaining(['/m2/orders', '/inventory/materials', '/statistics/overview', '/quality/workbench']))
    expect(items).not.toContain('/maintenance/tasks')
    const tabs = serviceTabs(['LOGISTICS_ADMIN'])
    expect(tabs).toEqual(expect.arrayContaining(['/m2/orders', '/inventory/requests', '/inventory/stock']))
  })

  it('M4 一级菜单按角色展示并正确聚合二级页面，仅 SYS_ADMIN 可见系统运维', () => {
    const m4Items = (roles: string[]) => filterMenus(roles)
      .find((group) => group.title === '验收与统计（M4）')?.items ?? []
    const m4Paths = (roles: string[]) => m4Items(roles).map((item) => item.path)

    expect(m4Items(['REPORTER']).map((i) => ({ title: i.title, path: i.path, tabs: i.tabs }))).toEqual([
      { title: '验收与评价', path: '/quality/workbench', tabs: undefined },
      { title: '消息中心', path: '/notifications', tabs: undefined }
    ])
    expect(m4Paths(['WORKER'])).toEqual(['/quality/workbench', '/notifications'])

    expect(m4Items(['LOGISTICS_ADMIN']).map((i) => ({
      title: i.title,
      path: i.path,
      tabPaths: i.tabs?.map((t) => t.path)
    }))).toEqual([
      { title: '验收与评价', path: '/quality/workbench', tabPaths: undefined },
      { title: '消息中心', path: '/notifications', tabPaths: undefined },
      { title: '数据统计', path: '/statistics/overview', tabPaths: ['/statistics/overview', '/statistics/workers', '/statistics/materials'] },
      { title: '服务时限管理', path: '/admin/sla-rules', tabPaths: ['/admin/sla-rules', '/admin/sla-events'] }
    ])

    expect(m4Items(['SYS_ADMIN']).map((i) => ({
      title: i.title,
      path: i.path,
      tabPaths: i.tabs?.map((t) => t.path)
    }))).toEqual([
      { title: '验收与评价', path: '/quality/workbench', tabPaths: undefined },
      { title: '消息中心', path: '/notifications', tabPaths: undefined },
      { title: '数据统计', path: '/statistics/overview', tabPaths: ['/statistics/overview', '/statistics/workers', '/statistics/materials'] },
      { title: '服务时限管理', path: '/admin/sla-rules', tabPaths: ['/admin/sla-rules', '/admin/sla-events'] },
      { title: '系统运维', path: '/admin/operation-logs', tabPaths: ['/admin/operation-logs', '/admin/performance'] }
    ])

    expect(m4Pages.map((p) => p.path)).toEqual([
      '/quality/workbench',
      '/notifications',
      '/statistics/overview',
      '/statistics/workers',
      '/statistics/materials',
      '/admin/sla-rules',
      '/admin/sla-events',
      '/admin/operation-logs',
      '/admin/performance'
    ])
  })

  it('二级导航按角色过滤后自动将一级菜单默认指向第一个有权限的二级页面', () => {
    const m4Items = filterMenus(['LOGISTICS_ADMIN']).find((group) => group.title === '验收与统计（M4）')?.items ?? []
    expect(m4Items.find((i) => i.title === '数据统计')?.path).toBe('/statistics/overview')
    expect(m4Items.find((i) => i.title === '服务时限管理')?.path).toBe('/admin/sla-rules')
    expect(m4Items.find((i) => i.title === '系统运维')).toBeUndefined()
  })

  it.each(['LOGISTICS_ADMIN', 'SYS_ADMIN'])('%s 的工单管理入口包含工单审核与调度中心', (role) => {
    const tabs = serviceTabs([role])
    expect(tabs).toEqual(expect.arrayContaining(['/m2/orders', '/m2/review', '/m2/dispatch', '/m2/orders/create']))
    expect(tabs).not.toContain('/m2/claim')
  })

  it.each(['REPORTER', 'WORKER', 'LOGISTICS_ADMIN', 'SYS_ADMIN'])('%s 的入口内都能在线报修', (role) => {
    expect(serviceTabs([role])).toContain('/m2/orders/create')
  })

  it('报修人的一级入口即我的报修，管理员在工单管理里看工单列表', () => {
    expect(pathsOf(['REPORTER'])).toContain('/m2/orders')
    expect(serviceTabs(['REPORTER'])).toEqual(expect.arrayContaining(['/m2/orders', '/m2/orders/create']))
    expect(serviceTabs(['LOGISTICS_ADMIN'])).toContain('/m2/orders')
  })

  it('REPORTER 只看到报修服务，看不到维修与物料入口', () => {
    const items = pathsOf(['REPORTER'])
    expect(items).toContain('/quality/workbench')
    expect(items).not.toContain('/maintenance/tasks')
    expect(items).not.toContain('/inventory/materials')
    const tabs = serviceTabs(['REPORTER'])
    expect(tabs).not.toContain('/m2/claim')
    expect(tabs).not.toContain('/m2/review')
    expect(tabs).not.toContain('/m2/dispatch')
  })

  it('多角色合并二级菜单，权限并集不丢入口', () => {
    const tabs = serviceTabs(['WORKER', 'LOGISTICS_ADMIN'])
    expect(tabs).toEqual(expect.arrayContaining(['/m2/claim', '/m2/review', '/m2/dispatch', '/inventory/requests']))
  })

  it('双角色并集可见，WORKER+LOGISTICS_ADMIN 同时看到任务与库存', () => {
    const items = pathsOf(['WORKER', 'LOGISTICS_ADMIN'])
    expect(items).toContain('/maintenance/tasks')
    expect(items).toContain('/inventory/materials')
  })

  it('每个角色过滤后菜单项 path 唯一，避免侧栏出现重复入口', () => {
    for (const roles of [['REPORTER'], ['WORKER'], ['LOGISTICS_ADMIN'], ['SYS_ADMIN'], ['WORKER', 'LOGISTICS_ADMIN']]) {
      const paths = pathsOf(roles)
      expect(new Set(paths).size).toBe(paths.length)
    }
  })

  it.each([
    ['REPORTER', '/m2/orders', '报修服务'],
    ['WORKER', '/maintenance/tasks', '维修工作'],
    ['LOGISTICS_ADMIN', '/m2/orders', '工单管理'],
    ['SYS_ADMIN', '/m2/orders', '工单管理']
  ])('%s 的一级入口 %s 标题为「%s」', (role, path, title) => {
    const item = filterMenus([role]).flatMap((group) => group.items).find((i) => i.path === path)
    expect(item?.title).toBe(title)
  })

  it('一级入口名称不与下属二级 tab 重名', () => {
    for (const group of appMenus) {
      for (const item of group.items) {
        for (const tab of item.tabs ?? []) {
          expect(tab.title).not.toBe(item.title)
        }
      }
    }
  })
})

it.each(['WORKER', 'SYS_ADMIN', 'LOGISTICS_ADMIN', 'REPORTER'])('M1 管理入口和账户层级 %s', role => {
  const group = filterMenus([role]).find(g => g.title.endsWith('（M1）'))
  const admin = role === 'SYS_ADMIN'
  expect(group?.items.map(item => item.title)).toEqual(admin ? ['个人账户', '系统管理'] : ['个人账户'])
  expect(group?.items.map(item => item.path)).toEqual(admin ? ['/account/profile', '/admin/system/users'] : ['/account/profile'])
  expect(group?.items[0].tabs).toEqual([
    { path: '/account/profile', title: '个人信息' },
    { path: '/account/security', title: '账号安全' }
  ])
  if (admin) expect(group?.items[1].tabs).toEqual([
    { path: '/admin/system/users', title: '账号管理' },
    { path: '/admin/system/directory', title: '字典与人员目录' }
  ])
})

it('多角色合并 M1 权限且不重复', () => {
  const m1 = (roles: string[]) => filterMenus(roles).find(group => group.title.endsWith('（M1）'))?.items
  expect(m1(['WORKER', 'SYS_ADMIN'])).toEqual(m1(['SYS_ADMIN']))
  expect(m1(['WORKER', 'LOGISTICS_ADMIN'])).toEqual(m1(['WORKER']))
})
