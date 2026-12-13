const NOTIFICATION_SYNC_EVENT = 'dhu-fix:m4-notification-sync'

export function emitNotificationSync(): void {
  if (typeof window !== 'undefined') {
    window.dispatchEvent(new CustomEvent(NOTIFICATION_SYNC_EVENT))
  }
}

export function onNotificationSync(handler: () => void): () => void {
  if (typeof window === 'undefined') {
    return () => undefined
  }
  const listener = () => handler()
  window.addEventListener(NOTIFICATION_SYNC_EVENT, listener)
  return () => window.removeEventListener(NOTIFICATION_SYNC_EVENT, listener)
}
