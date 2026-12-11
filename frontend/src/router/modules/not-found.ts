import type { RouteRecordRaw } from 'vue-router'

/**
 * 全局404兜底路由。
 * 必须在M1、M3、M4所有业务路由之后注册。
 * 404页面允许匿名访问，避免未知地址被认证守卫错误重定向到登录页。
 */
const notFoundRoutes: RouteRecordRaw[] = [
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('../../views/common/NotFoundView.vue'),
    meta: { title: '页面不存在', public: true }
  }
]

export default notFoundRoutes
