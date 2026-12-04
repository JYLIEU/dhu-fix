import { createRouter, createWebHistory } from 'vue-router'
import m3Routes from './inventory.routes'
import m4Routes from './modules/m4-quality'
import m2Routes from './modules/m2-workorder'

const router = createRouter({
  history: createWebHistory(),
  routes: [...m3Routes, ...m4Routes, ...m2Routes]
})

export default router
