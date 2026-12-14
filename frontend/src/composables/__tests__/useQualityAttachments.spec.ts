import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { AxiosError, AxiosHeaders, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'
import http, { configureHttpAuth } from '@/api/http'
import type { QualityAttachment } from '@/api/evaluation'
import { useQualityAttachments } from '../useQualityAttachments'

vi.mock('element-plus', async () => {
  const actual = await vi.importActual<typeof import('element-plus')>('element-plus')
  return {
    ...actual,
    ElMessage: {
      error: vi.fn(),
      success: vi.fn(),
      warning: vi.fn()
    }
  }
})

function makeAttachment(overrides: Partial<QualityAttachment> = {}): QualityAttachment {
  return {
    id: 1,
    orderId: 55,
    fileId: 501,
    repairRound: 1,
    type: 'REPAIR_BEFORE',
    createdAt: '2026-12-10T06:10:00Z',
    accessUrl: '/api/files/501/content',
    accessStatus: 'READY',
    errorMessage: null,
    ...overrides
  }
}

function blobResponse(config: InternalAxiosRequestConfig, blob: Blob): AxiosResponse {
  return {
    config,
    data: blob,
    status: 200,
    statusText: 'OK',
    headers: new AxiosHeaders({ 'content-type': blob.type || 'image/png' })
  }
}

function blobError(config: InternalAxiosRequestConfig, status: number, message?: string): AxiosError {
  const blob = new Blob([JSON.stringify({ code: status, message: message ?? `HTTP ${status}` })], {
    type: 'application/json'
  })
  return new AxiosError(
    message ?? `Request failed with status code ${status}`,
    AxiosError.ERR_BAD_RESPONSE,
    config,
    undefined,
    {
      config,
      data: blob,
      status,
      statusText: String(status),
      headers: new AxiosHeaders({ 'content-type': 'application/json' })
    }
  )
}

describe('useQualityAttachments 私有附件 Blob 鉴权、竞态与生命周期管理', () => {
  const originalAdapter = http.defaults.adapter
  let urlSeq = 0
  let createdUrls: string[] = []
  let revokedUrls: string[] = []

  beforeEach(() => {
    vi.clearAllMocks()
    urlSeq = 0
    createdUrls = []
    revokedUrls = []
    configureHttpAuth({
      getAccessToken: () => 'real-jwt-token',
      getSessionVersion: () => 1,
      onUnauthorized: vi.fn()
    })
    vi.spyOn(URL, 'createObjectURL').mockImplementation(() => {
      const url = `blob:http://localhost:5173/mock-${++urlSeq}`
      createdUrls.push(url)
      return url
    })
    vi.spyOn(URL, 'revokeObjectURL').mockImplementation((url: string) => {
      revokedUrls.push(url)
    })
  })

  afterEach(() => {
    http.defaults.adapter = originalAdapter
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  it('READY 状态通过 downloadFileContent 携带 Bearer JWT 拉取真实 Blob，不拉取 BLOCKED/UNAVAILABLE', async () => {
    const requestedUrls: string[] = []
    http.defaults.adapter = async (config) => {
      expect(config.headers.get('Authorization')).toBe('Bearer real-jwt-token')
      expect(config.responseType).toBe('blob')
      requestedUrls.push(config.url ?? '')
      return blobResponse(config, new Blob(['png-bytes'], { type: 'image/png' }))
    }

    const mgr = useQualityAttachments()
    const ready = makeAttachment({ id: 10, fileId: 501, accessStatus: 'READY' })
    const blocked = makeAttachment({ id: 11, fileId: 502, accessStatus: 'BLOCKED_403', accessUrl: null, errorMessage: '无权访问' })
    const unavailable = makeAttachment({ id: 12, fileId: 503, accessStatus: 'UNAVAILABLE', accessUrl: null, errorMessage: '服务不可用' })

    await mgr.syncAttachments(55, [ready, blocked, unavailable])

    expect(requestedUrls).toEqual(['/files/501/content'])
    expect(mgr.getAttachmentState(10).status).toBe('loaded')
    expect(mgr.getAttachmentState(10).blobUrl).toBe('blob:http://localhost:5173/mock-1')
    expect(mgr.getAttachmentState(11).status).toBe('idle')
    expect(mgr.getAttachmentState(12).status).toBe('idle')

    // 同工单重复同步已加载附件时不重复拉取
    await mgr.syncAttachments(55, [ready, blocked, unavailable])
    expect(requestedUrls).toHaveLength(1)

    mgr.dispose()
    expect(revokedUrls).toEqual(['blob:http://localhost:5173/mock-1'])
  })

  it('大图预览复用缩略图 URL 时关闭弹窗不误释，弹窗独立拉取时关闭立即 revoke', async () => {
    http.defaults.adapter = async (config) => {
      if (config.url === '/files/501/content') {
        return blobResponse(config, new Blob(['thumb'], { type: 'image/png' }))
      }
      return blobResponse(config, new Blob(['standalone'], { type: 'image/jpeg' }))
    }

    const mgr = useQualityAttachments()
    const attReady = makeAttachment({ id: 20, fileId: 501, accessStatus: 'READY' })
    await mgr.syncAttachments(55, [attReady])

    // 1. 复用已加载缩略图 URL
    await mgr.openPreview(attReady)
    expect(mgr.previewVisible.value).toBe(true)
    expect(mgr.previewUrl.value).toBe('blob:http://localhost:5173/mock-1')
    expect(createdUrls).toHaveLength(1)

    mgr.closePreview()
    expect(mgr.previewVisible.value).toBe(false)
    expect(revokedUrls).toEqual([])
    expect(mgr.getAttachmentState(20).blobUrl).toBe('blob:http://localhost:5173/mock-1')

    // 2. 弹窗独立拉取（例如缩略图尚未加载成功时直接触发预览）
    const attUnloaded = makeAttachment({ id: 21, fileId: 509, accessStatus: 'READY' })
    await mgr.openPreview(attUnloaded)
    expect(mgr.previewUrl.value).toBe('blob:http://localhost:5173/mock-2')
    expect(createdUrls).toHaveLength(2)

    mgr.closePreview()
    expect(revokedUrls).toEqual(['blob:http://localhost:5173/mock-2'])
    // 缩略图 20 仍完好
    expect(mgr.getAttachmentState(20).blobUrl).toBe('blob:http://localhost:5173/mock-1')

    mgr.dispose()
    expect(revokedUrls).toEqual(['blob:http://localhost:5173/mock-2', 'blob:http://localhost:5173/mock-1'])
  })

  it('文件下载构造规范文件名并在触发后立即 revoke 临时下载 URL，不误释缩略图 URL', async () => {
    http.defaults.adapter = async (config) => {
      return blobResponse(config, new Blob(['jpeg-data'], { type: 'image/jpeg' }))
    }

    const anchor = { href: '', download: '', style: { display: '' }, click: vi.fn() }
    const appendChild = vi.fn()
    const removeChild = vi.fn()
    vi.stubGlobal('document', {
      createElement: vi.fn(() => anchor),
      body: { appendChild, removeChild }
    })

    const mgr = useQualityAttachments()
    const att = makeAttachment({ id: 30, orderId: 88, repairRound: 2, type: 'REPAIR_AFTER', fileId: 601 })
    await mgr.syncAttachments(88, [att])

    // 复用已有 Blob 下载，不产生额外 HTTP 请求
    const downloadSpy = vi.spyOn(http, 'request')
    await mgr.downloadAttachment(att)
    expect(downloadSpy).not.toHaveBeenCalled()
    expect(anchor.download).toBe('order-88-round2-REPAIR_AFTER-601.jpg')
    expect(anchor.href).toBe('blob:http://localhost:5173/mock-2')
    expect(anchor.click).toHaveBeenCalledTimes(1)
    expect(revokedUrls).toEqual(['blob:http://localhost:5173/mock-2'])
    // 缩略图 mock-1 未被误释
    expect(mgr.getAttachmentState(30).blobUrl).toBe('blob:http://localhost:5173/mock-1')

    mgr.dispose()
    expect(revokedUrls).toEqual(['blob:http://localhost:5173/mock-2', 'blob:http://localhost:5173/mock-1'])
  })

  it('按 401/403/404/503 区分异常文案并支持单张重试成功', async () => {
    const statuses = [401, 403, 404, 503]
    let failMode: number | null = 401
    http.defaults.adapter = async (config) => {
      if (failMode !== null) {
        throw blobError(config, failMode)
      }
      return blobResponse(config, new Blob(['ok'], { type: 'image/png' }))
    }

    const mgr = useQualityAttachments()
    const messages: Record<number, string | null> = {}
    for (const status of statuses) {
      failMode = status
      const att = makeAttachment({ id: 40 + status, orderId: 100 + status, fileId: 700 + status })
      await mgr.syncAttachments(100 + status, [att])
      const state = mgr.getAttachmentState(att.id)
      expect(state.status).toBe('error')
      messages[status] = state.errorMessage
    }

    expect(messages[401]).toContain('请重新登录')
    expect(messages[403]).toContain('无权')
    expect(messages[404]).toContain('不存在')
    expect(messages[503]).toContain('附件服务暂不可用')
    for (const status of statuses) expect(messages[status]).not.toContain(String(status))

    // 对 503 失败项进行单张重试恢复
    failMode = null
    const retryTarget = makeAttachment({ id: 40 + 503, orderId: 100 + 503, fileId: 700 + 503 })
    await mgr.retryAttachment(retryTarget)
    expect(mgr.getAttachmentState(retryTarget.id).status).toBe('loaded')
    expect(mgr.getAttachmentState(retryTarget.id).errorMessage).toBeNull()
    expect(mgr.getAttachmentState(retryTarget.id).blobUrl).toBe('blob:http://localhost:5173/mock-1')
    expect(ElMessage.error).toHaveBeenCalled()

    // 其他网络异常兜底提示
    http.defaults.adapter = async () => {
      throw new Error('Network Timeout')
    }
    const netErrAtt = makeAttachment({ id: 599, orderId: 699, fileId: 999 })
    await mgr.syncAttachments(699, [netErrAtt])
    expect(mgr.getAttachmentState(599).status).toBe('error')
    expect(mgr.getAttachmentState(599).errorMessage).toContain('请检查网络')

    mgr.dispose()
  })

  it('支持多轮次(repairRound=1,2)与多类型(REPORT/REPAIR_BEFORE/REPAIR_AFTER)并行加载与独立状态管理', async () => {
    http.defaults.adapter = async (config) => {
      return blobResponse(config, new Blob([config.url ?? 'img'], { type: 'image/png' }))
    }
    const mgr = useQualityAttachments()
    const items: QualityAttachment[] = [
      makeAttachment({ id: 1, orderId: 77, fileId: 101, repairRound: 1, type: 'REPORT' }),
      makeAttachment({ id: 2, orderId: 77, fileId: 102, repairRound: 1, type: 'REPAIR_BEFORE' }),
      makeAttachment({ id: 3, orderId: 77, fileId: 103, repairRound: 1, type: 'REPAIR_AFTER' }),
      makeAttachment({ id: 4, orderId: 77, fileId: 104, repairRound: 2, type: 'REPAIR_BEFORE' }),
      makeAttachment({ id: 5, orderId: 77, fileId: 105, repairRound: 2, type: 'REPAIR_AFTER' })
    ]
    await mgr.syncAttachments(77, items)
    for (const item of items) {
      expect(mgr.getAttachmentState(item.id).status).toBe('loaded')
      expect(mgr.getAttachmentState(item.id).blobUrl).toMatch(/^blob:/)
    }
    mgr.dispose()
    expect(revokedUrls).toHaveLength(5)
  })

  it('快速切换工单防竞态：迟到的旧响应丢弃且立即 revoke 其 Blob URL，不发生串单', async () => {
    let resolveOldOrder!: (res: AxiosResponse) => void
    http.defaults.adapter = (config) => {
      if (config.url === '/files/1001/content') {
        return new Promise<AxiosResponse>((resolve) => {
          resolveOldOrder = resolve
        })
      }
      return Promise.resolve(blobResponse(config, new Blob(['new-order-img'], { type: 'image/png' })))
    }

    const mgr = useQualityAttachments()
    const oldAtt = makeAttachment({ id: 1, orderId: 10, fileId: 1001 })
    const newAtt = makeAttachment({ id: 2, orderId: 20, fileId: 2001 })

    const oldPromise = mgr.syncAttachments(10, [oldAtt])
    // 立即切换到工单 20
    await mgr.syncAttachments(20, [newAtt])

    expect(mgr.getAttachmentState(2).status).toBe('loaded')
    expect(mgr.getAttachmentState(2).blobUrl).toBe('blob:http://localhost:5173/mock-1')

    // 迟到的工单 10 响应到达
    resolveOldOrder(
      blobResponse(
        { url: '/files/1001/content', headers: new AxiosHeaders() } as InternalAxiosRequestConfig,
        new Blob(['stale-order-img'], { type: 'image/png' })
      )
    )
    await oldPromise

    // 旧响应生成的 Blob URL (mock-2) 被立即 revoke，且不会写入新工单状态
    expect(revokedUrls).toContain('blob:http://localhost:5173/mock-2')
    expect(mgr.getAttachmentState(1).blobUrl).toBeNull()
    expect(mgr.getAttachmentState(2).blobUrl).toBe('blob:http://localhost:5173/mock-1')

    mgr.dispose()
    expect(revokedUrls).toContain('blob:http://localhost:5173/mock-1')
  })
})
