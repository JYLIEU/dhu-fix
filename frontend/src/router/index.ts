import { createRouter, createWebHistory } from 'vue-router'
import m3Routes from './inventory.routes'

const router = createRouter({
  history: createWebHistory(),
  routes: m3Routes
})

export default router
