import { m4MenuItems } from '../router/modules/m4-quality'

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
}

export interface AppMenuGroup {
  title: string
  items: AppMenuItem[]
}

export const appMenus: AppMenuGroup[] = [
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
      { path: '/m2/orders', title: '工单管理', roles: ['LOGISTICS_ADMIN', 'SYS_ADMIN'], tabs: [
        { path: '/m2/orders', title: '工单列表' },
        { path: '/m2/review', title: '工单审核' },
        { path: '/m2/dispatch', title: '调度中心' },
        { path: '/m2/orders/create', title: '在线报修' }
      ] },
      { path: '/inventory/materials', title: '物料管理', roles: ['LOGISTICS_ADMIN', 'SYS_ADMIN'], tabs: [
        { path: '/inventory/materials', title: '物料目录' },
        { path: '/inventory/requests', title: '领用与库存' },
        { path: '/inventory/stock', title: '入库与库存流水' }
      ] }
    ]
  },
  {
    title: '验收与统计（M4）',
    items: m4MenuItems
  },
  {
    title: '账号与系统（M1）',
    items: [
      { path: '/account/profile', title: '个人账户', tabs: [
        { path: '/account/profile', title: '个人信息' },
        { path: '/account/security', title: '账号安全' }
      ] },
      { path: '/admin/system/users', title: '系统管理', roles: ['SYS_ADMIN'], tabs: [
        { path: '/admin/system/users', title: '账号管理' },
        { path: '/admin/system/directory', title: '字典与人员目录' }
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
  return appMenus
    .map((group) => {
      const items: AppMenuItem[] = []
      for (const item of group.items) {
        if (!visible(item)) continue
        const tabs = tabsOf(item)
        if (item.tabs && tabs.length === 0) continue
        const entryPath = item.tabs ? tabs[0].path : item.path
        const existing = items.find((menu) => menu.path === entryPath)
        if (!existing) {
          items.push({ ...item, path: entryPath, tabs: item.tabs ? tabs : undefined })
          continue
        }
        for (const tab of tabs) {
          if (!existing.tabs) existing.tabs = []
          if (!existing.tabs.some((current) => current.path === tab.path)) existing.tabs.push(tab)
        }
      }
      return { ...group, items }
    })
    .filter((group) => group.items.length > 0)
}

export function activeMenuSection(menus: AppMenuGroup[], path: string) {
  return menus.flatMap(group => group.items).find(item => item.tabs?.some(tab => tab.path === path))
}

export const activeM1Section = activeMenuSection

/**
 * 定位当前页面所属的一级入口：先按二级菜单精确匹配，
 * 再按路径前缀兜底（详情页、编辑页等未登记为 tab 的子页面）。
 */
export function activeSection(menus: AppMenuGroup[], path: string) {
  const items = menus.flatMap((group) => group.items)
  return items.find((item) => item.tabs?.some((tab) => tab.path === path))
    ?? items.find((item) => item.tabs?.some((tab) => path.startsWith(`${tab.path}/`)))
}
