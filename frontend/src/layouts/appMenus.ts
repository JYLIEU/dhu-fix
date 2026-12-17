/**
 * 统一应用外壳的侧栏菜单配置（样板，M3 侧先行）。
 *
 * 约定（供各成员按此接管）：
 * - 每个菜单项 = { path, title, roles }，path 对应各自模块已注册的路由。
 * - roles 只用于菜单项的显示过滤；页面访问权限始终以路由 meta.roles 为准。
 * - 谁的模块谁维护自己分组内的菜单项；新增页面时同步在这里登记。
 * - 最终形态可演进为从各模块路由 meta 自动生成，当前先用显式配置，简单直观。
 */
export interface AppMenuTab {
  path: string
  title: string
  /** 二级菜单可见角色；不填表示一级入口的可见角色均可访问。 */
  roles?: string[]
}

export interface AppMenuItem {
  path: string
  title: string
  /** 可见角色；不填表示所有已登录用户可见。 */
  roles?: string[]
  tabs?: AppMenuTab[]
  /** 可折叠子菜单（如「规则与运维」），子项各自携带 tabs。 */
  children?: AppMenuItem[]
}

export interface AppMenuGroup {
  title: string
  items: AppMenuItem[]
}

/** 管理端角色（后勤管理员 / 系统管理员）共用的四个一级入口。 */
const ADMIN_ROLES = ['LOGISTICS_ADMIN', 'SYS_ADMIN']

export const appMenus: AppMenuGroup[] = [
  {
    // 管理端首页：进入系统后默认落地数据概览
    title: '数据概览（M4）',
    items: [
      { path: '/statistics/overview', title: '数据概览', roles: ADMIN_ROLES, tabs: [
        { path: '/statistics/overview', title: '报修服务总览' },
        { path: '/statistics/workers', title: '维修人员效率排行' },
        { path: '/statistics/materials', title: '物料成本分析' }
      ] }
    ]
  },
  {
    title: '维修服务（M2/M3）',
    items: [
      { path: '/m2/orders', title: '报修服务', roles: ['REPORTER'], tabs: [
        { path: '/m2/orders', title: '工单列表' },
        { path: '/m2/orders/create', title: '在线报修' }
      ] },
      { path: '/maintenance/tasks', title: '维修工作', roles: ['WORKER'], tabs: [
        { path: '/maintenance/tasks', title: '维修任务' },
        { path: '/m2/orders', title: '工单列表' },
        { path: '/m2/claim', title: '抢单大厅' },
        { path: '/inventory/materials', title: '物料目录' },
        { path: '/m2/orders/create', title: '在线报修' }
      ] },
      { path: '/m2/orders', title: '工单中心', roles: ADMIN_ROLES, tabs: [
        { path: '/m2/orders', title: '报修工单' },
        { path: '/m2/review', title: '工单审核' },
        { path: '/m2/dispatch', title: '派单调度' },
        { path: '/quality/workbench', title: '验收与评价' }
      ] },
      { path: '/inventory/materials', title: '物料管理', roles: ADMIN_ROLES, tabs: [
        { path: '/inventory/materials', title: '备件库存' },
        { path: '/inventory/requests', title: '领料申请与审批' },
        { path: '/inventory/stock', title: '出入库流水' }
      ] }
    ]
  },
  {
    title: '验收与统计（M4）',
    items: [
      { path: '/quality/workbench', title: '验收与评价', roles: ['REPORTER', 'WORKER'] },
      { path: '/notifications', title: '消息中心', roles: ['REPORTER', 'WORKER', 'LOGISTICS_ADMIN', 'SYS_ADMIN'] }
    ]
  },
  {
    title: '账号与系统（M1）',
    items: [
      // 系统管理员：规则与运维（可折叠）-> 服务时限管理 / 系统运维
      { path: '/admin/sla-rules', title: '规则与运维', roles: ['SYS_ADMIN'], children: [
        { path: '/admin/sla-rules', title: '服务时限管理', tabs: [
          { path: '/admin/sla-rules', title: '服务时限标准' },
          { path: '/admin/sla-events', title: '超时预警与处置' }
        ] },
        { path: '/admin/operation-logs', title: '系统运维', tabs: [
          { path: '/admin/operation-logs', title: '系统操作日志' },
          { path: '/admin/performance', title: '接口性能监控' }
        ] }
      ] },
      // 系统管理员：系统管理只保留账号与角色、字典与人员目录
      { path: '/admin/system/users', title: '系统管理', roles: ['SYS_ADMIN'], tabs: [
        { path: '/admin/system/users', title: '账号与角色' },
        { path: '/admin/system/directory', title: '字典与人员目录' }
      ] },
      // 后勤管理员：侧栏入口名为服务时限管理
      { path: '/admin/sla-rules', title: '服务时限管理', roles: ['LOGISTICS_ADMIN'], tabs: [
        { path: '/admin/sla-rules', title: '服务时限标准' },
        { path: '/admin/sla-events', title: '超时预警与处置' }
      ] },
      { path: '/account/profile', title: '个人账户', tabs: [
        { path: '/account/profile', title: '个人信息' },
        { path: '/account/security', title: '账号安全' }
      ] }
    ]
  }
]

/**
 * 按角色过滤菜单：返回不含空分组的菜单副本。
 * 含二级菜单的入口默认指向第一个有权限的二级页面；
 * 同一 path 出现多个入口时（多角色并集）只保留一个并合并其二级菜单，
 * 保证多角色用户的权限并集不会因去重而丢失入口。
 */
export function filterMenus(roles: string[]): AppMenuGroup[] {
  const visible = (item: { roles?: string[] }) => !item.roles || item.roles.some((r) => roles.includes(r))
  const tabsOf = (item: AppMenuItem) => (item.tabs ?? []).filter(visible)
  const filterItems = (items: AppMenuItem[]): AppMenuItem[] => {
    const result: AppMenuItem[] = []
    for (const item of items) {
      if (!visible(item)) continue
      if (item.children) {
        const children = filterItems(item.children)
        if (children.length === 0) continue
        result.push({ ...item, path: children[0].path, children })
        continue
      }
      const tabs = tabsOf(item)
      if (item.tabs && tabs.length === 0) continue
      const entryPath = item.tabs ? tabs[0].path : item.path
      const existing = result.find((menu) => menu.path === entryPath)
      if (!existing) {
        result.push({ ...item, path: entryPath, tabs: item.tabs ? tabs : undefined })
        continue
      }
      for (const tab of tabs) {
        if (!existing.tabs) existing.tabs = []
        if (!existing.tabs.some((current) => current.path === tab.path)) existing.tabs.push(tab)
      }
    }
    return result
  }
  return appMenus
    .map((group) => ({ ...group, items: filterItems(group.items) }))
    .filter((group) => group.items.length > 0)
}

/** 展开可折叠子菜单后的全部叶子入口（用于定位当前页面归属的入口）。 */
function leafItems(menus: AppMenuGroup[]): AppMenuItem[] {
  return menus.flatMap((group) => group.items).flatMap((item) => item.children ?? [item])
}

export function activeMenuSection(menus: AppMenuGroup[], path: string) {
  return leafItems(menus).find(item => item.tabs?.some(tab => tab.path === path))
}

export const activeM1Section = activeMenuSection

/**
 * 定位当前页面所属的一级入口：先按二级菜单精确匹配，
 * 再按路径前缀兜底（详情页、编辑页等未登记为 tab 的子页面）。
 */
export function activeSection(menus: AppMenuGroup[], path: string) {
  const items = leafItems(menus)
  return items.find((item) => item.tabs?.some((tab) => tab.path === path))
    ?? items.find((item) => item.tabs?.some((tab) => path.startsWith(`${tab.path}/`)))
}
