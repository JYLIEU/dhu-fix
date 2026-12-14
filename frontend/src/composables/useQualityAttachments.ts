import { reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { downloadFileContent } from '@/api/files'
import type { QualityAttachment } from '@/api/evaluation'

export type AttachmentLoadStatus = 'idle' | 'loading' | 'loaded' | 'error'

export interface AttachmentLoadState {
  status: AttachmentLoadStatus
  fileId: number
  blobUrl: string | null
  blob: Blob | null
  errorMessage: string | null
}

const DEFAULT_STATE: AttachmentLoadState = {
  status: 'idle',
  fileId: 0,
  blobUrl: null,
  blob: null,
  errorMessage: null
}

function formatAttachmentError(err: unknown): string {
  const error = err as {
    response?: { status?: number }
    parsedResponseData?: { message?: string }
    message?: string
  } | null
  const status = error?.response?.status
  const serverMessage = error?.parsedResponseData?.message?.trim()

  if (status === 401) {
    return '登录状态已失效，请重新登录后查看附件（401）'
  }
  if (status === 403) {
    if (!serverMessage) return '无权访问该附件（403）'
    return serverMessage.includes('无权') ? `${serverMessage}（403）` : `无权访问该附件：${serverMessage}（403）`
  }
  if (status === 404) {
    if (!serverMessage) return '附件不存在或尚未绑定（404）'
    return serverMessage.includes('不存在') ? `${serverMessage}（404）` : `附件不存在或尚未绑定：${serverMessage}（404）`
  }
  if (status === 503) {
    if (!serverMessage) return '文件存储服务暂不可用，请稍后重试（503）'
    return serverMessage.includes('不可用') ? `${serverMessage}（503）` : `文件存储服务暂不可用：${serverMessage}（503）`
  }
  return serverMessage || error?.message || '附件加载失败，请重试'
}

function resolveFileExtension(blob: Blob): string {
  const mime = (blob.type || '').split(';')[0].trim().toLowerCase()
  if (mime === 'image/jpeg' || mime === 'image/jpg') return 'jpg'
  if (mime === 'image/png') return 'png'
  if (mime === 'image/webp') return 'webp'
  if (mime === 'image/gif') return 'gif'
  return 'bin'
}

/**
 * M4 质量面板私有附件 Blob 鉴权加载、防竞态、页内大图预览与下载生命周期管理。
 * 所有文件内容均通过 Axios 携带 Bearer JWT 以 Blob 形式读取，禁止将 /api/files/{id}/content 直接传入 img/el-image。
 */
export function useQualityAttachments() {
  const attachmentStates = reactive<Record<number, AttachmentLoadState>>({})
  const downloadingIds = ref<Record<number, boolean>>({})

  const previewVisible = ref(false)
  const previewAttachment = ref<QualityAttachment | null>(null)
  const previewUrl = ref<string | null>(null)
  const previewLoading = ref(false)
  const previewError = ref<string | null>(null)

  let activeOrderId: number | null = null
  let batchSeq = 0
  let previewSeq = 0
  let previewOwnedUrl: string | null = null
  let disposed = false
  const itemSeqMap = new Map<number, number>()

  function getAttachmentState(attId: number): AttachmentLoadState {
    return attachmentStates[attId] ?? DEFAULT_STATE
  }

  function isDownloading(attId: number): boolean {
    return Boolean(downloadingIds.value[attId])
  }

  function revokeUrlSafe(url: string | null | undefined) {
    if (url) {
      URL.revokeObjectURL(url)
    }
  }

  function revokePreviewOwnedOnly() {
    if (previewOwnedUrl) {
      revokeUrlSafe(previewOwnedUrl)
      previewOwnedUrl = null
    }
  }

  function closePreview() {
    previewSeq++
    previewVisible.value = false
    previewLoading.value = false
    previewError.value = null
    // 仅释放弹窗独占拉取的 URL；若复用缩略图 URL 则不误释。
    revokePreviewOwnedOnly()
    previewUrl.value = null
    previewAttachment.value = null
  }

  function clearAllThumbnails() {
    for (const key of Object.keys(attachmentStates)) {
      const id = Number(key)
      revokeUrlSafe(attachmentStates[id]?.blobUrl)
      delete attachmentStates[id]
    }
    itemSeqMap.clear()
  }

  function reset() {
    batchSeq++
    closePreview()
    clearAllThumbnails()
    activeOrderId = null
  }

  function dispose() {
    disposed = true
    reset()
  }

  async function fetchSingleAttachment(
    att: QualityAttachment,
    expectedBatchSeq: number,
    expectedItemSeq: number
  ): Promise<void> {
    const isStale = () =>
      disposed ||
      activeOrderId !== att.orderId ||
      batchSeq !== expectedBatchSeq ||
      itemSeqMap.get(att.id) !== expectedItemSeq

    const oldUrl = attachmentStates[att.id]?.blobUrl
    if (oldUrl) {
      revokeUrlSafe(oldUrl)
    }

    attachmentStates[att.id] = {
      status: 'loading',
      fileId: att.fileId,
      blobUrl: null,
      blob: null,
      errorMessage: null
    }

    try {
      const blob = await downloadFileContent(att.fileId)
      const url = URL.createObjectURL(blob)
      if (isStale()) {
        revokeUrlSafe(url)
        return
      }
      attachmentStates[att.id] = {
        status: 'loaded',
        fileId: att.fileId,
        blobUrl: url,
        blob,
        errorMessage: null
      }
    } catch (err: unknown) {
      if (isStale()) {
        return
      }
      attachmentStates[att.id] = {
        status: 'error',
        fileId: att.fileId,
        blobUrl: null,
        blob: null,
        errorMessage: formatAttachmentError(err)
      }
    }
  }

  async function syncAttachments(orderId: number, attachments: QualityAttachment[]): Promise<void> {
    if (disposed || !orderId) return

    const currentBatch = ++batchSeq
    const orderChanged = activeOrderId !== orderId

    if (orderChanged) {
      closePreview()
      clearAllThumbnails()
      activeOrderId = orderId
    } else {
      const nextReadyIds = new Set(
        attachments.filter((a) => a.accessStatus === 'READY').map((a) => a.id)
      )
      for (const key of Object.keys(attachmentStates)) {
        const id = Number(key)
        if (!nextReadyIds.has(id)) {
          revokeUrlSafe(attachmentStates[id]?.blobUrl)
          delete attachmentStates[id]
          itemSeqMap.delete(id)
        }
      }
    }

    const tasks: Promise<void>[] = []
    for (const att of attachments) {
      if (att.accessStatus !== 'READY') continue
      const existing = attachmentStates[att.id]
      if (
        !orderChanged &&
        existing &&
        existing.fileId === att.fileId &&
        existing.status === 'loaded' &&
        existing.blobUrl
      ) {
        continue
      }
      const nextItemSeq = (itemSeqMap.get(att.id) ?? 0) + 1
      itemSeqMap.set(att.id, nextItemSeq)
      tasks.push(fetchSingleAttachment(att, currentBatch, nextItemSeq))
    }

    await Promise.allSettled(tasks)
  }

  async function retryAttachment(att: QualityAttachment): Promise<void> {
    if (disposed || att.accessStatus !== 'READY' || activeOrderId !== att.orderId) return
    const nextItemSeq = (itemSeqMap.get(att.id) ?? 0) + 1
    itemSeqMap.set(att.id, nextItemSeq)
    await fetchSingleAttachment(att, batchSeq, nextItemSeq)
  }

  async function openPreview(att: QualityAttachment): Promise<void> {
    if (disposed || att.accessStatus !== 'READY') return
    if (activeOrderId === null) {
      activeOrderId = att.orderId
    }

    const seq = ++previewSeq
    revokePreviewOwnedOnly()
    previewAttachment.value = att
    previewVisible.value = true
    previewError.value = null

    const existing = attachmentStates[att.id]
    if (existing?.status === 'loaded' && existing.blobUrl && existing.fileId === att.fileId) {
      previewUrl.value = existing.blobUrl
      previewLoading.value = false
      return
    }

    previewUrl.value = null
    previewLoading.value = true

    const isStale = () =>
      disposed ||
      seq !== previewSeq ||
      !previewVisible.value ||
      (activeOrderId !== null && activeOrderId !== att.orderId)

    try {
      const blob = await downloadFileContent(att.fileId)
      const url = URL.createObjectURL(blob)
      if (isStale()) {
        revokeUrlSafe(url)
        return
      }
      previewOwnedUrl = url
      previewUrl.value = url
    } catch (err: unknown) {
      if (isStale()) return
      previewError.value = formatAttachmentError(err)
    } finally {
      if (seq === previewSeq && !disposed) {
        previewLoading.value = false
      }
    }
  }

  async function retryPreview(): Promise<void> {
    if (previewAttachment.value) {
      await openPreview(previewAttachment.value)
    }
  }

  async function downloadAttachment(att: QualityAttachment): Promise<void> {
    if (disposed || att.accessStatus !== 'READY' || isDownloading(att.id)) return
    downloadingIds.value = { ...downloadingIds.value, [att.id]: true }

    let tempDownloadUrl: string | null = null
    try {
      const existing = attachmentStates[att.id]
      const blob =
        existing?.status === 'loaded' && existing.fileId === att.fileId && existing.blob
          ? existing.blob
          : await downloadFileContent(att.fileId)

      tempDownloadUrl = URL.createObjectURL(blob)
      const ext = resolveFileExtension(blob)
      const filename = `order-${att.orderId}-round${att.repairRound}-${att.type}-${att.fileId}.${ext}`

      if (typeof document !== 'undefined') {
        const link = document.createElement('a')
        link.href = tempDownloadUrl
        link.download = filename
        link.style.display = 'none'
        document.body?.appendChild(link)
        link.click()
        document.body?.removeChild(link)
      }
    } catch (err: unknown) {
      ElMessage.error(formatAttachmentError(err))
    } finally {
      revokeUrlSafe(tempDownloadUrl)
      const next = { ...downloadingIds.value }
      delete next[att.id]
      downloadingIds.value = next
    }
  }

  return {
    attachmentStates,
    getAttachmentState,
    isDownloading,
    previewVisible,
    previewAttachment,
    previewUrl,
    previewLoading,
    previewError,
    syncAttachments,
    retryAttachment,
    openPreview,
    retryPreview,
    closePreview,
    downloadAttachment,
    reset,
    dispose
  }
}
