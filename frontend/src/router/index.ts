import { createRouter, createWebHistory } from 'vue-router'
import m3Routes from './inventory.routes'
import m4Routes from './modules/m4-quality'
import authRoutes from './modules/m1-auth'
import systemRoutes from './modules/m1-system'
import notFoundRoutes from './modules/not-found'

const router = createRouter({
  history: createWebHistory(),
  // 全局404必须最后注册，避免抢占M1、M3、M4的已知业务路由。
  routes: [...authRoutes, ...systemRoutes, ...m3Routes, ...m4Routes, ...notFoundRoutes]
})

export default router
