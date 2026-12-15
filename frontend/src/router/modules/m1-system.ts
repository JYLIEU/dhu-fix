import type { RouteRecordRaw } from 'vue-router'

const routes: RouteRecordRaw[] = [{
  path: '/m1',
  component: () => import('../../layouts/AppShell.vue'),
  children: [{
    path: '',
    redirect: '/account/profile',
    component: () => import('../../layouts/M1Layout.vue'),
    children: [
      { path: '/admin/system/users', name: 'system-users', component: () => import('../../views/system/AccountManagementView.vue'),
        meta: { title: '账号管理', roles: ['SYS_ADMIN'] } },
      { path: '/m1/home', name: 'm1-home', redirect: '/account/profile' },
      { path: '/account/profile', name: 'account-profile', component: () => import('../../views/auth/ProfileView.vue'), meta: { title: '个人信息' } },
      { path: '/account/security', name: 'account-security', component: () => import('../../views/auth/AccountSecurityView.vue'), meta: { title: '账号安全' } },
      { path: '/files/upload', name: 'file-upload', component: () => import('../../views/files/FileUploadView.vue'), meta: { title: '文件服务测试', roles: ['SYS_ADMIN'] } },
      { path: '/admin/system/directory', name: 'system-directory',
        component: () => import('../../views/system/DirectoryManagementView.vue'),
        meta: { title: '基础字典与维修人员目录', roles: ['SYS_ADMIN'] } }
    ]
  }]
}]
export default routes
