import type { RouteRecordRaw } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { isAdmin } from '@/utils/m4Formatters'

/**
 * M4 验收评价与自动化运维独立路由模块，由主路由 router/index.ts 导入。
 */
const m4Routes: RouteRecordRaw[] = [
  {
    path: '/m4',
    component: () => import('@/layouts/M4Layout.vue'),
    redirect: (to) => {
      const roles = useAuthStore().currentUser?.roles ?? []
      return { name: isAdmin(roles) ? 'statistics-overview' : 'quality-workbench', query: to.query }
    },
    children: [
      {
        path: '/quality/workbench',
        name: 'quality-workbench',
        component: () => import('@/views/quality/QualityWorkbenchView.vue'),
        meta: { title: '验收与评价工作台', roles: ['REPORTER', 'WORKER', 'LOGISTICS_ADMIN', 'SYS_ADMIN'] }
      },
      {
        path: '/notifications',
        name: 'notification-center',
        component: () => import('@/views/notification/NotificationCenter.vue'),
        meta: { title: '我的消息中心', roles: ['REPORTER', 'WORKER', 'LOGISTICS_ADMIN', 'SYS_ADMIN'] }
      },
      {
        path: '/statistics/overview',
        name: 'statistics-overview',
        component: () => import('@/views/analytics/OverviewDashboard.vue'),
        meta: { title: '报修服务总览', roles: ['LOGISTICS_ADMIN', 'SYS_ADMIN'] }
      },
      {
        path: '/statistics/workers',
        name: 'statistics-workers',
        component: () => import('@/views/analytics/WorkerEfficiencyView.vue'),
        meta: { title: '维修人员效率排行', roles: ['LOGISTICS_ADMIN', 'SYS_ADMIN'] }
      },
      {
        path: '/statistics/materials',
        name: 'statistics-materials',
        component: () => import('@/views/analytics/MaterialCostView.vue'),
        meta: { title: '物料成本分析', roles: ['LOGISTICS_ADMIN', 'SYS_ADMIN'] }
      },
      {
        path: '/admin/sla-rules',
        name: 'sla-rules',
        component: () => import('@/views/analytics/SlaRuleConfigView.vue'),
        meta: { title: '服务时限标准', roles: ['LOGISTICS_ADMIN', 'SYS_ADMIN'] }
      },
      {
        path: '/admin/sla-events',
        name: 'sla-events',
        component: () => import('@/views/analytics/SlaEventListView.vue'),
        meta: { title: '超时预警与处置', roles: ['LOGISTICS_ADMIN', 'SYS_ADMIN'] }
      },
      {
        path: '/admin/operation-logs',
        name: 'operation-logs',
        component: () => import('@/views/audit/OperationLogView.vue'),
        meta: { title: '系统操作日志', roles: ['SYS_ADMIN'] }
      },
      {
        path: '/admin/performance',
        name: 'performance-dashboard',
        component: () => import('@/views/audit/PerformanceDashboardView.vue'),
        meta: { title: '接口性能监控', roles: ['SYS_ADMIN'] }
      }
    ]
  }
]

export default m4Routes

export const m4Pages = m4Routes[0].children ?? []
