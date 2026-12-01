import type { RouteRecordRaw } from 'vue-router'

/**
 * M3 维修执行与物料库存路由，由主路由统一导入。
 */
const m3Routes: RouteRecordRaw[] = [
  {
    path: '/',
    component: () => import('@/layouts/M3Layout.vue'),
    redirect: '/maintenance/tasks',
    children: [
      {
        path: 'maintenance/tasks',
        name: 'maintenance-tasks',
        component: () => import('@/views/maintenance/TaskList.vue'),
        meta: { title: '维修任务' }
      },
      {
        path: 'maintenance/workspace/:orderId',
        name: 'repair-workspace',
        component: () => import('@/views/maintenance/RepairWorkspace.vue'),
        meta: { title: '维修工作台' }
      },
      {
        path: 'inventory/materials',
        name: 'material-catalog',
        component: () => import('@/views/inventory/MaterialCatalog.vue'),
        meta: { title: '物料目录' }
      },
      {
        path: 'inventory/requests',
        name: 'material-requests',
        component: () => import('@/views/inventory/MaterialRequests.vue'),
        meta: { title: '领用与库存' }
      },
      {
        path: 'inventory/stock',
        name: 'stock-records',
        component: () => import('@/views/inventory/StockRecords.vue'),
        meta: { title: '入库与库存流水' }
      }
    ]
  }
]

export default m3Routes
