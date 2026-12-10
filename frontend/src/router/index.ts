import { createRouter, createWebHistory } from 'vue-router'
import m3Routes from './inventory.routes'
import m4Routes from './modules/m4-quality'
import authRoutes from './modules/m1-auth'
import systemRoutes from './modules/m1-system'

const router = createRouter({
  history: createWebHistory(),
  routes: [...authRoutes, ...systemRoutes, ...m3Routes, ...m4Routes]
})

export default router
