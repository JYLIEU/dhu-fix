import type { RouteRecordRaw } from 'vue-router'
import { defineComponent, h, type Component } from 'vue'
import { ElConfigProvider } from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import { useAuthStore } from '@/stores/auth'
import { isAdmin } from '@/utils/m4Formatters'

function localizedPage(load: () => Promise<{ default: Component }>) {
  return async () => {
    const { default: Page } = await load()
    return defineComponent({
      setup: () => () => h(ElConfigProvider, { locale: zhCn }, { default: () => h(Page) })
    })
  }
}

/**
 * M4 验收评价与自动化运维独立路由模块，由主路由 router/index.ts 导入。
 */
const m4Routes: RouteRecordRaw[] = [
  {
    path: '/m4',
    component: () => import('@/layouts/AppShell.vue'),
    redirect: (to) => {
      const roles = useAuthStore().currentUser?.roles ?? []
      return { name: isAdmin(roles) ? 'statistics-overview' : 'quality-workbench', query: to.query }
    },
    children: [
      {
        path: '/quality/workbench',
        name: 'quality-workbench',
        component: localizedPage(() => import('@/views/quality/QualityWorkbenchView.vue')),
        meta: { title: '验收与评价工作台', roles: ['REPORTER', 'WORKER', 'LOGISTICS_ADMIN', 'SYS_ADMIN'] }
      },
      {
        path: '/notifications',
        name: 'notification-center',
        component: localizedPage(() => import('@/views/notification/NotificationCenter.vue')),
        meta: { title: '我的消息中心', roles: ['REPORTER', 'WORKER', 'LOGISTICS_ADMIN', 'SYS_ADMIN'] }
      },
      {
        path: '/statistics/overview',
        name: 'statistics-overview',
        component: localizedPage(() => import('@/views/analytics/OverviewDashboard.vue')),
        meta: { title: '报修服务总览', roles: ['LOGISTICS_ADMIN', 'SYS_ADMIN'] }
      },
      {
        path: '/statistics/workers',
        name: 'statistics-workers',
        component: localizedPage(() => import('@/views/analytics/WorkerEfficiencyView.vue')),
        meta: { title: '维修人员效率排行', roles: ['LOGISTICS_ADMIN', 'SYS_ADMIN'] }
      },
      {
        path: '/statistics/materials',
        name: 'statistics-materials',
        component: localizedPage(() => import('@/views/analytics/MaterialCostView.vue')),
        meta: { title: '物料成本分析', roles: ['LOGISTICS_ADMIN', 'SYS_ADMIN'] }
      },
      {
        path: '/admin/sla-rules',
        name: 'sla-rules',
        component: localizedPage(() => import('@/views/analytics/SlaRuleConfigView.vue')),
        meta: { title: '服务时限标准', roles: ['LOGISTICS_ADMIN', 'SYS_ADMIN'] }
      },
      {
        path: '/admin/sla-events',
        name: 'sla-events',
        component: localizedPage(() => import('@/views/analytics/SlaEventListView.vue')),
        meta: { title: '超时预警与处置', roles: ['LOGISTICS_ADMIN', 'SYS_ADMIN'] }
      },
      {
        path: '/admin/operation-logs',
        name: 'operation-logs',
        component: localizedPage(() => import('@/views/audit/OperationLogView.vue')),
        meta: { title: '系统操作日志', roles: ['SYS_ADMIN'] }
      },
      {
        path: '/admin/performance',
        name: 'performance-dashboard',
        component: localizedPage(() => import('@/views/audit/PerformanceDashboardView.vue')),
        meta: { title: '接口性能监控', roles: ['SYS_ADMIN'] }
      }
    ]
  }
]

export default m4Routes

export const m4Pages = m4Routes[0].children ?? []
