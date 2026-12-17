import { describe, expect, it } from 'vitest'
import { appMenus, filterMenus } from '../appMenus'
import { m4Pages } from '../../router/modules/m4-quality'

const groupsOf = (roles: string[]) => filterMenus(roles).map((g) => g.title)
const itemsOf = (roles: string[]) => filterMenus(roles).flatMap((group) => group.items)
const pathsOf = (roles: string[]) => itemsOf(roles).map((item) => item.path)
const itemOf = (roles: string[], title: string) => itemsOf(roles).find((item) => item.title === title)
const tabPathsOf = (roles: string[], title: string) => itemOf(roles, title)?.tabs?.map((tab) => tab.path) ?? []
/** 「维修服务」分组下所有二级菜单（页内 tab）的路径集合。 */
const serviceTabs = (roles: string[]) => filterMenus(roles)
  .find((group) => group.title === '维修服务（M2/M3）')
  ?.items.flatMap((item) => item.tabs?.map((tab) => tab.path) ?? []) ?? []

describe('统一外壳菜单按角色聚合过滤', () => {
  it('无角色时仅显示 M1 账号与系统菜单', () => {
    expect(groupsOf([])).toEqual(['账号与系统（M1）'])
    expect(pathsOf([])).toEqual(['/account/profile'])
  })

  it('WORKER 侧栏保持不变：维修工作、验收与评价、消息中心、个人账户', () => {
    expect(groupsOf(['WORKER'])).toEqual(['维修服务（M2/M3）', '验收与统计（M4）', '账号与系统（M1）'])
    expect(pathsOf(['WORKER'])).toEqual(['/maintenance/tasks', '/quality/workbench', '/notifications', '/account/profile'])
    const tabs = serviceTabs(['WORKER'])
    expect(tabs).toEqual(expect.arrayContaining(['/maintenance/tasks', '/m2/orders', '/m2/claim', '/inventory/materials', '/m2/orders/create']))
    expect(tabs).not.toContain('/inventory/requests')
    expect(tabs).not.toContain('/inventory/stock')
    expect(tabs).not.toContain('/m2/review')
    expect(tabs).not.toContain('/m2/dispatch')
  })

  it('REPORTER 侧栏保持不变：报修服务、验收与评价、消息中心、个人账户', () => {
    expect(groupsOf(['REPORTER'])).toEqual(['维修服务（M2/M3）', '验收与统计（M4）', '账号与系统（M1）'])
    expect(pathsOf(['REPORTER'])).toEqual(['/m2/orders', '/quality/workbench', '/notifications', '/account/profile'])
    expect(serviceTabs(['REPORTER'])).toEqual(['/m2/orders', '/m2/orders/create'])
  })

  it('LOGISTICS_ADMIN 管理端收拢为数据概览、工单中心、物料管理、服务时限管理', () => {
    expect(pathsOf(['LOGISTICS_ADMIN'])).toEqual([
      '/statistics/overview', '/m2/orders', '/inventory/materials', '/notifications', '/admin/sla-rules', '/account/profile'
    ])
    expect(tabPathsOf(['LOGISTICS_ADMIN'], '数据概览')).toEqual(['/statistics/overview', '/statistics/workers', '/statistics/materials'])
    expect(itemOf(['LOGISTICS_ADMIN'], '工单中心')?.tabs?.map((t) => t.title)).toEqual(['报修工单', '工单审核', '派单调度', '验收与评价'])
    expect(tabPathsOf(['LOGISTICS_ADMIN'], '工单中心')).toEqual(['/m2/orders', '/m2/review', '/m2/dispatch', '/quality/workbench'])
    expect(itemOf(['LOGISTICS_ADMIN'], '物料管理')?.tabs?.map((t) => t.title)).toEqual(['备件库存', '领料申请与审批', '出入库流水'])
    expect(tabPathsOf(['LOGISTICS_ADMIN'], '物料管理')).toEqual(['/inventory/materials', '/inventory/requests', '/inventory/stock'])
    // 后勤管理员侧栏入口名为服务时限管理，看不到系统管理/账号/字典/日志/监控
    expect(itemOf(['LOGISTICS_ADMIN'], '系统管理')).toBeUndefined()
    expect(itemOf(['LOGISTICS_ADMIN'], '服务时限管理')?.path).toBe('/admin/sla-rules')
    expect(tabPathsOf(['LOGISTICS_ADMIN'], '服务时限管理')).toEqual(['/admin/sla-rules', '/admin/sla-events'])
    expect(pathsOf(['LOGISTICS_ADMIN'])).not.toContain('/maintenance/tasks')
    expect(pathsOf(['LOGISTICS_ADMIN'])).not.toContain('/admin/system/users')
    expect(pathsOf(['LOGISTICS_ADMIN'])).not.toContain('/admin/operation-logs')
    expect(pathsOf(['LOGISTICS_ADMIN'])).not.toContain('/admin/performance')
  })

  it('SYS_ADMIN 的工单中心与系统管理聚合管理页面，规则与运维为可折叠子菜单', () => {
    expect(pathsOf(['SYS_ADMIN'])).toEqual([
      '/statistics/overview', '/m2/orders', '/inventory/materials', '/notifications', '/admin/sla-rules', '/admin/system/users', '/account/profile'
    ])
    expect(itemOf(['SYS_ADMIN'], '系统管理')?.path).toBe('/admin/system/users')
    expect(itemOf(['SYS_ADMIN'], '系统管理')?.tabs?.map((t) => t.title)).toEqual(['账号与角色', '字典与人员目录'])
    expect(tabPathsOf(['SYS_ADMIN'], '系统管理')).toEqual(['/admin/system/users', '/admin/system/directory'])
    const ops = itemOf(['SYS_ADMIN'], '规则与运维')
    expect(ops?.children?.map((c) => c.title)).toEqual(['服务时限管理', '系统运维'])
    expect(ops?.children?.[0].tabs?.map((t) => t.title)).toEqual(['服务时限标准', '超时预警与处置'])
    expect(ops?.children?.[0].tabs?.map((t) => t.path)).toEqual(['/admin/sla-rules', '/admin/sla-events'])
    expect(ops?.children?.[1].tabs?.map((t) => t.title)).toEqual(['系统操作日志', '接口性能监控'])
    expect(ops?.children?.[1].tabs?.map((t) => t.path)).toEqual(['/admin/operation-logs', '/admin/performance'])
    expect(tabPathsOf(['SYS_ADMIN'], '工单中心')).toEqual(['/m2/orders', '/m2/review', '/m2/dispatch', '/quality/workbench'])
    // 后勤管理员不显示规则与运维（其服务时限仍在系统管理内）
    expect(itemOf(['LOGISTICS_ADMIN'], '规则与运维')).toBeUndefined()
  })

  it('验收与评价：报修人/维修员为一级入口，管理员并入工单中心的二级页面', () => {
    expect(itemOf(['REPORTER'], '验收与评价')?.path).toBe('/quality/workbench')
    expect(itemOf(['WORKER'], '验收与评价')?.path).toBe('/quality/workbench')
    expect(itemOf(['LOGISTICS_ADMIN'], '验收与评价')).toBeUndefined()
    expect(itemOf(['SYS_ADMIN'], '验收与评价')).toBeUndefined()
    expect(tabPathsOf(['LOGISTICS_ADMIN'], '工单中心')).toContain('/quality/workbench')
    expect(tabPathsOf(['SYS_ADMIN'], '工单中心')).toContain('/quality/workbench')
  })

  it('管理员各入口默认指向第一个有权限的二级页面', () => {
    expect(itemOf(['LOGISTICS_ADMIN'], '数据概览')?.path).toBe('/statistics/overview')
    expect(itemOf(['LOGISTICS_ADMIN'], '服务时限管理')?.path).toBe('/admin/sla-rules')
    expect(itemOf(['SYS_ADMIN'], '系统管理')?.path).toBe('/admin/system/users')
    expect(itemOf(['SYS_ADMIN'], '工单中心')?.path).toBe('/m2/orders')
  })

  it('在线报修保留在报修人与维修员入口，管理员工单中心不重复平铺', () => {
    expect(serviceTabs(['REPORTER'])).toContain('/m2/orders/create')
    expect(serviceTabs(['WORKER'])).toContain('/m2/orders/create')
    expect(tabPathsOf(['LOGISTICS_ADMIN'], '工单中心')).not.toContain('/m2/orders/create')
    expect(tabPathsOf(['SYS_ADMIN'], '工单中心')).not.toContain('/m2/orders/create')
  })

  it('多角色合并二级菜单，权限并集不丢入口', () => {
    const tabs = serviceTabs(['WORKER', 'LOGISTICS_ADMIN'])
    expect(tabs).toEqual(expect.arrayContaining(['/m2/claim', '/m2/review', '/m2/dispatch', '/inventory/requests']))
    const items = pathsOf(['WORKER', 'LOGISTICS_ADMIN'])
    expect(items).toContain('/maintenance/tasks')
    expect(items).toContain('/inventory/materials')
  })

  it('每个角色过滤后菜单项 path 唯一，避免侧栏出现重复入口', () => {
    for (const roles of [['REPORTER'], ['WORKER'], ['LOGISTICS_ADMIN'], ['SYS_ADMIN'], ['WORKER', 'LOGISTICS_ADMIN'], ['REPORTER', 'WORKER']]) {
      const paths = pathsOf(roles)
      expect(new Set(paths).size).toBe(paths.length)
    }
  })

  it.each([
    ['REPORTER', '/m2/orders', '报修服务'],
    ['WORKER', '/maintenance/tasks', '维修工作'],
    ['LOGISTICS_ADMIN', '/statistics/overview', '数据概览'],
    ['LOGISTICS_ADMIN', '/m2/orders', '工单中心'],
    ['LOGISTICS_ADMIN', '/inventory/materials', '物料管理'],
    ['SYS_ADMIN', '/m2/orders', '工单中心'],
    ['SYS_ADMIN', '/admin/system/users', '系统管理'],
    ['SYS_ADMIN', '/admin/sla-rules', '规则与运维']
  ])('%s 的一级入口 %s 标题为「%s」', (role, path, title) => {
    const item = itemsOf([role]).find((i) => i.path === path)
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

  it('M4 页面路由保持不变', () => {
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
})

it.each(['WORKER', 'REPORTER'])('M1 账户层级：%s 仅个人账户', role => {
  const group = filterMenus([role]).find(g => g.title.endsWith('（M1）'))
  expect(group?.items.map(item => item.title)).toEqual(['个人账户'])
  expect(group?.items[0].tabs).toEqual([
    { path: '/account/profile', title: '个人信息' },
    { path: '/account/security', title: '账号安全' }
  ])
})

it('M1 管理入口和账户层级：系统管理员为规则与运维 + 系统管理 + 个人账户，后勤管理员为服务时限管理 + 个人账户', () => {
  const logistics = filterMenus(['LOGISTICS_ADMIN']).find(g => g.title.endsWith('（M1）'))?.items
  expect(logistics?.map(item => item.title)).toEqual(['服务时限管理', '个人账户'])
  expect(logistics?.[0].tabs?.map(t => t.title)).toEqual(['服务时限标准', '超时预警与处置'])

  const sys = filterMenus(['SYS_ADMIN']).find(g => g.title.endsWith('（M1）'))?.items
  expect(sys?.map(item => item.title)).toEqual(['规则与运维', '系统管理', '个人账户'])
  expect(sys?.[0].children?.map(c => c.title)).toEqual(['服务时限管理', '系统运维'])
  expect(sys?.[1].tabs?.map(t => t.title)).toEqual(['账号与角色', '字典与人员目录'])
  expect(sys?.[2].tabs).toEqual([
    { path: '/account/profile', title: '个人信息' },
    { path: '/account/security', title: '账号安全' }
  ])
})

it('多角色合并 M1 权限且不重复', () => {
  const m1 = (roles: string[]) => filterMenus(roles).find(group => group.title.endsWith('（M1）'))?.items
  expect(m1(['WORKER', 'SYS_ADMIN'])).toEqual(m1(['SYS_ADMIN']))
  expect(m1(['WORKER', 'LOGISTICS_ADMIN'])).toEqual(m1(['LOGISTICS_ADMIN']))
})
