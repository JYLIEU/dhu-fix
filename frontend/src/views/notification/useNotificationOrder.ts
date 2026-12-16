import { computed, onScopeDispose, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import type { NotificationItem } from '@/api/notification'
import { useAuthStore } from '@/stores/auth'
import {
  isHistoricalReleaseNotification,
  notificationOrderDetailLocation,
  resolveNotificationAccess,
  type NotificationBusinessAction,
  type NotificationRouteTarget
} from '@/utils/m4Navigation'

export function useNotificationOrder() {
  const router = useRouter()
  const auth = useAuthStore()
  const activeNotification = ref<NotificationItem | null>(null)
  const canAccessOrder = ref(false)
  const checkingAccess = ref(false)
  const businessAction = ref<NotificationBusinessAction | null>(null)
  const detailReturnTo = ref('/notifications')
  let detailOrderLocation: NotificationRouteTarget | null = null
  let openSequence = 0

  const historicalRelease = computed(() =>
    activeNotification.value ? isHistoricalReleaseNotification(activeNotification.value) : false
  )

  function clearNotificationDetail() {
    openSequence++
    activeNotification.value = null
    canAccessOrder.value = false
    checkingAccess.value = false
    businessAction.value = null
    detailOrderLocation = null
  }

  watch(() => [auth.sessionVersion, auth.currentUser?.userId], clearNotificationDetail, { flush: 'sync' })
  onScopeDispose(clearNotificationDetail)

  async function openNotificationDetail(
    item: NotificationItem,
    returnTo: string,
    beforeOpen: () => Promise<void>,
    beforeNavigate?: (targetReturnTo: string) => void
  ) {
    if (!auth.isAuthenticated || item.receiverId !== auth.currentUser?.userId) return
    clearNotificationDetail()
    const sequence = openSequence
    detailReturnTo.value = returnTo
    activeNotification.value = item
    checkingAccess.value = Boolean(item.orderId)
    try {
      await beforeOpen()
      if (sequence !== openSequence) return
      const roles = auth.currentUser?.roles ?? []
      const resolved = await resolveNotificationAccess(item, returnTo, roles)
      if (sequence !== openSequence) return
      canAccessOrder.value = resolved.orderAccessible
      businessAction.value = resolved.businessAction
      detailOrderLocation = resolved.orderLocation
    } catch {
      if (sequence === openSequence) {
        canAccessOrder.value = false
        businessAction.value = null
        detailOrderLocation = null
      }
    } finally {
      if (sequence === openSequence) {
        checkingAccess.value = false
      }
    }
    void beforeNavigate
  }

  async function openRelatedOrder(
    item: NotificationItem,
    returnTo: string,
    beforeOpen: () => Promise<void>,
    beforeNavigate?: (targetReturnTo: string) => void
  ) {
    if (!auth.isAuthenticated || item.receiverId !== auth.currentUser?.userId || !item.orderId) return
    const sequence = ++openSequence
    try {
      await beforeOpen()
      if (sequence !== openSequence) return
      const roles = auth.currentUser?.roles ?? []
      const resolved = await resolveNotificationAccess(item, returnTo, roles)
      if (sequence !== openSequence) return
      if (!resolved.orderAccessible) {
        detailReturnTo.value = returnTo
        activeNotification.value = item
        canAccessOrder.value = false
        checkingAccess.value = false
        businessAction.value = null
        detailOrderLocation = null
        return
      }
      clearNotificationDetail()
      beforeNavigate?.(returnTo)
      await router.push(resolved.orderLocation)
    } catch {
      // API 错误由统一请求层提示，当前入口保留以便重试。
    }
  }

  async function navigateToRelatedOrder(beforeNavigate?: (targetReturnTo: string) => void) {
    const item = activeNotification.value
    if (!item?.orderId || !canAccessOrder.value) return
    const returnTo = detailReturnTo.value
    const target = detailOrderLocation ?? notificationOrderDetailLocation(item, returnTo)
    clearNotificationDetail()
    beforeNavigate?.(returnTo)
    await router.push(target)
  }

  async function navigateToBusinessAction(beforeNavigate?: (targetReturnTo: string) => void) {
    const action = businessAction.value
    if (!action || !canAccessOrder.value) return
    const returnTo = detailReturnTo.value
    clearNotificationDetail()
    beforeNavigate?.(returnTo)
    await router.push(action.location)
  }

  async function returnToNotifications() {
    const returnTo = detailReturnTo.value
    clearNotificationDetail()
    await router.push(returnTo)
  }

  return {
    activeNotification,
    canAccessOrder,
    checkingAccess,
    historicalRelease,
    businessAction,
    openNotificationDetail,
    openRelatedOrder,
    navigateToRelatedOrder,
    navigateToBusinessAction,
    clearNotificationDetail,
    returnToNotifications
  }
}
