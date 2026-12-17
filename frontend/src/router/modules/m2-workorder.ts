import type { RouteRecordRaw } from 'vue-router'

/**
 * M2 报修工单与智能调度路由，由主路由统一导入。
 *
 * 统一应用外壳：所有业务页面挂在 AppShell 下（顶栏=应用名+用户信息，
 * 侧栏=按角色聚合的全站菜单，见 layouts/appMenus.ts）。
 * 二级导航沿用 M1 模式：侧栏一级入口 + SectionLayout 渲染的页内 tab。
 */
const m2Routes: RouteRecordRaw[] = [
  {
    path: '/m2',
    component: () => import('@/layouts/AppShell.vue'),
    redirect: '/m2/orders',
    children: [
      {
        path: '',
        component: () => import('@/layouts/SectionLayout.vue'),
        children: [
          {
            path: 'orders',
            name: 'm2-orders',
            component: () => import('@/views/workorder/OrderListView.vue'),
            meta: { title: '工单列表' }
          },
          {
            path: 'orders/create',
            name: 'm2-order-create',
            component: () => import('@/views/workorder/CreateOrderView.vue'),
            meta: { title: '在线报修' }
          },
          {
            path: 'orders/:orderId',
            name: 'm2-order-detail',
            component: () => import('@/views/workorder/OrderDetailView.vue'),
            meta: { title: '工单详情' }
          },
          {
            path: 'orders/:orderId/edit',
            name: 'm2-order-edit',
            component: () => import('@/views/workorder/EditOrderView.vue'),
            meta: { title: '编辑工单' }
          },
          {
            path: 'review',
            name: 'm2-order-review',
            component: () => import('@/views/workorder/OrderReviewView.vue'),
            meta: { title: '工单审核', roles: ['LOGISTICS_ADMIN', 'SYS_ADMIN'] }
          },
          {
            path: 'dispatch',
            name: 'm2-dispatch',
            component: () => import('@/views/dispatch/DispatchBoardView.vue'),
            // 派单台与策略配置后端均为 RoleGuard.requireAdmin，前端同步收口。
            meta: { title: '调度中心', roles: ['LOGISTICS_ADMIN', 'SYS_ADMIN'] }
          },
          {
            path: 'claim',
            name: 'm2-claim-hall',
            component: () => import('@/views/dispatch/ClaimHallView.vue'),
            // 后端 listClaimable/claim 均为 RoleGuard.requireWorker，管理员不应看到此页面。
            meta: { title: '抢单大厅', roles: ['WORKER'] }
          }
        ]
      }
    ]
  }
]

export default m2Routes
