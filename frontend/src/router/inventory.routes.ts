import type { RouteRecordRaw } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

/**
 * 按当前登录用户角色分配默认首页（与 M1 约定的口径）：
 * WORKER → 维修任务；LOGISTICS_ADMIN/SYS_ADMIN → M4 统计总览；REPORTER → M2 我的工单列表。
 * 根地址没有业务来源，未登录时直接进入登录页，避免将个人信息页误记为来源。
 * 此处只决定落地页，各页面自身的 meta.roles 权限检查保持不变。
 */
function defaultHome(): string {
  const roles = useAuthStore().currentUser?.roles ?? []
  if (roles.includes('WORKER')) return '/maintenance/tasks'
  if (roles.includes('LOGISTICS_ADMIN') || roles.includes('SYS_ADMIN')) return '/statistics/overview'
  if (roles.includes('REPORTER')) return '/m2/orders'
  return '/account/profile'
}

/**
 * M3 维修执行与物料库存路由，由主路由统一导入。
 *
 * 统一应用外壳样板：所有业务页面挂在 AppShell 下（顶栏=应用名+用户信息，
 * 侧栏=按角色聚合的全站菜单，见 layouts/appMenus.ts），不再使用各模块私有的
 * Layout 外壳。其他成员接管时，把自己的路由顶层 component 换成 AppShell、
 * 在 appMenus.ts 登记自己的菜单分组，并删除各自的 MxLayout.vue 即可。
 *
 * meta.roles 按页面职责收敛：
 * - 维修任务与工作台后端 requireWorker，仅 WORKER 可访问。
 * - 物料目录可查询，WORKER 与两类管理员可见（维修员申请物料时需要查看库存）。
 * - 领用单管理与入库流水属于后勤管理职责（审批、出库、入库均仅管理员），仅两类管理员可见；
 *   维修员在本工单工作台内即可看到自己的领用记录，无需进入管理页。
 */
const m3Routes: RouteRecordRaw[] = [
  {
    path: '/',
    component: () => import('@/layouts/AppShell.vue'),
    children: [
      {
        // 与 M2 共用同一层页内二级导航：侧栏只留一级入口，页面内用 tab 切换
        path: '',
        component: () => import('@/layouts/SectionLayout.vue'),
        // redirect 必须挂在最终匹配的记录上，否则会被空路径子路由遮住而不生效
        redirect: () => useAuthStore().isAuthenticated ? defaultHome() : '/login',
        children: [
          {
            path: 'maintenance/tasks',
            name: 'maintenance-tasks',
            component: () => import('@/views/maintenance/TaskList.vue'),
            meta: { title: '维修任务', roles: ['WORKER'] }
          },
          {
            path: 'maintenance/workspace/:orderId',
            name: 'repair-workspace',
            component: () => import('@/views/maintenance/RepairWorkspace.vue'),
            // 工作台属于维修任务的下钻页面，二级导航仍高亮「维修任务」
            meta: { title: '维修工作台', roles: ['WORKER'], sectionTab: '/maintenance/tasks' }
          },
          {
            path: 'inventory/materials',
            name: 'material-catalog',
            component: () => import('@/views/inventory/MaterialCatalog.vue'),
            meta: { title: '物料目录', roles: ['WORKER', 'LOGISTICS_ADMIN', 'SYS_ADMIN'] }
          },
          {
            path: 'inventory/requests',
            name: 'material-requests',
            component: () => import('@/views/inventory/MaterialRequests.vue'),
            meta: { title: '领用与库存', roles: ['LOGISTICS_ADMIN', 'SYS_ADMIN'] }
          },
          {
            path: 'inventory/stock',
            name: 'stock-records',
            component: () => import('@/views/inventory/StockRecords.vue'),
            meta: { title: '入库与库存流水', roles: ['LOGISTICS_ADMIN', 'SYS_ADMIN'] }
          }
        ]
      }
    ]
  }
]

export default m3Routes
