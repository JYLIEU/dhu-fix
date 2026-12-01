import { createRouter, createWebHistory } from 'vue-router'
import m3Routes from './inventory.routes'
import m4Routes from './modules/m4-quality'

const router = createRouter({
  history: createWebHistory(),
  routes: [...m3Routes, ...m4Routes]
})

export default router
