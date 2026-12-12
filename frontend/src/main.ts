import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus, { ElMessage } from 'element-plus'
import 'element-plus/dist/index.css'
import App from './App.vue'
import router from './router'
import { useAuthStore, configureAuthNavigation } from './stores/auth'
import { configureHttpAuth } from './api/http'
import { installAuthGuard, LOGIN_PATH } from './router/authGuard'

const app = createApp(App)
const pinia = createPinia()
app.use(pinia)
const auth = useAuthStore(pinia)
configureAuthNavigation(async () => {
  if (router.currentRoute.value.name !== 'login') await router.replace(LOGIN_PATH)
})
configureHttpAuth({
  getAccessToken: () => auth.accessToken,
  getSessionVersion: () => auth.sessionVersion,
  onUnauthorized: (version) => {
    if (!auth.clearAuth(version)) return
    ElMessage.error('登录状态已失效，请重新登录')
    const current = router.currentRoute.value
    if (current.name !== 'login' && current.path !== LOGIN_PATH) {
      void router.replace({ path: LOGIN_PATH, query: { redirect: current.fullPath } })
        .catch(() => ElMessage.error('无法跳转至登录页面，请刷新后重试'))
    }
  }
})
installAuthGuard(router, auth)

app
  .use(router)
  .use(ElementPlus)
  .mount('#app')
