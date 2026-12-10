import type { RouteRecordRaw } from 'vue-router'

const authRoutes: RouteRecordRaw[] = [
  {
    path: '/register', name: 'register',
    component: () => import('../../views/auth/RegisterView.vue'),
    meta: { title: '注册', public: true }
  },
  {
    path: '/login',
    name: 'login',
    component: () => import('../../views/auth/LoginView.vue'),
    meta: { title: '登录', public: true }
  }
]

export default authRoutes
