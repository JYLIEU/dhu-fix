import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth'

export function useAccountMenu() {
  const auth = useAuthStore(), router = useRouter(), busy = ref(false)
  async function command(value: string) {
    if (busy.value) return
    if (value === 'profile' || value === 'security') {
      const path = value === 'profile' ? '/account/profile' : '/account/security'
      const current = router.currentRoute?.value.fullPath
      if (current && /^\/(maintenance|inventory|quality|statistics|notifications|admin\/(sla-rules|sla-events|operation-logs))(\/|\?|#|$)/.test(current)) await router.push({ path, query: { returnTo: current } })
      else await router.push(path)
      return
    }
    if (value !== 'logout' && value !== 'switch') return
    busy.value = true
    try {
      if (value === 'logout') await auth.logout()
      else { auth.clearAuth(); await router.replace('/login') }
    } catch { /* 请求错误由公共HTTP提示；退出Store负责清理和跳转。 */ }
    finally { busy.value = false }
  }
  return { busy, command }
}
