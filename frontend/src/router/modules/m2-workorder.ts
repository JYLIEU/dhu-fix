import type { RouteRecordRaw } from 'vue-router'

/**
 * M2 报修工单与智能调度路由，由主路由统一导入。
 */
const m2Routes: RouteRecordRaw[] = [
  {
    path: '/m2',
    component: () => import('@/layouts/M2Layout.vue'),
    redirect: '/m2/orders',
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
        path: 'review',
        name: 'm2-order-review',
        component: () => import('@/views/workorder/OrderReviewView.vue'),
        meta: { title: '工单审核' }
      },
      {
        path: 'dispatch',
        name: 'm2-dispatch',
        component: () => import('@/views/dispatch/DispatchBoardView.vue'),
        meta: { title: '调度中心' }
      },
      {
        path: 'claim',
        name: 'm2-claim-hall',
        component: () => import('@/views/dispatch/ClaimHallView.vue'),
        meta: { title: '抢单大厅' }
      }
    ]
  }
]

export default m2Routes
