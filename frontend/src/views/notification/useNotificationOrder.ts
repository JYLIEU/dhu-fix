import { onScopeDispose, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import type { NotificationItem } from '@/api/notification'
import { useAuthStore } from '@/stores/auth'
import { resolveNotificationOrder, type ReworkNotificationHistory } from '@/utils/m4Navigation'

export function useNotificationOrder() {
  const router = useRouter()
  const auth = useAuthStore()
  const history = ref<ReworkNotificationHistory | null>(null)
  const historyReturnTo = ref('/notifications')
  let openSequence = 0

  function clearNotificationOrder() {
    openSequence++
    history.value = null
  }

  watch(() => [auth.sessionVersion, auth.currentUser?.userId], clearNotificationOrder, { flush: 'sync' })
  onScopeDispose(clearNotificationOrder)

  async function openNotificationOrder(item: NotificationItem, returnTo: string, beforeOpen: () => Promise<void>) {
    if (!auth.isAuthenticated || item.receiverId !== auth.currentUser?.userId) return
    clearNotificationOrder()
    const sequence = openSequence
    try {
      await beforeOpen()
      if (sequence !== openSequence) return

      const target = await resolveNotificationOrder(item, returnTo)
      if (sequence !== openSequence) return
      if ('location' in target) {
        await router.push(target.location)
      } else {
        historyReturnTo.value = returnTo
        history.value = target.history
      }
    } catch {
      // API 错误由统一请求层提示，当前入口保留以便重试。
    }
  }

  async function returnToNotifications() {
    const returnTo = historyReturnTo.value
    clearNotificationOrder()
    await router.push(returnTo)
  }

  return { history, openNotificationOrder, clearNotificationOrder, returnToNotifications }
}
