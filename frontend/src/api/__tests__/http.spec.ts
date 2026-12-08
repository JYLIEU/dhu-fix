import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { AxiosError, AxiosHeaders, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'
import http, { configureHttpAuth, request } from '../http'

vi.mock('element-plus', () => ({ ElMessage: { error: vi.fn() } }))

type TestError = AxiosError<{ code: number; traceId?: string }> & { traceId?: string }

function response(config: InternalAxiosRequestConfig, data: unknown, status = 200): AxiosResponse {
  return { config, data, status, statusText: 'test', headers: new AxiosHeaders({ 'x-test': 'preserved' }) }
}

function failure(config: InternalAxiosRequestConfig, status: number, data = { code: status, message: '请求失败', traceId: 'test-trace' }) {
  return new AxiosError('request failed', 'ERR_BAD_RESPONSE', config, undefined, response(config, data, status))
}

type BlobError = AxiosError<Blob> & { traceId?: string; parsedResponseData?: { code?: number; message?: string; traceId?: string } }

function blobFailure(config: InternalAxiosRequestConfig, status: number, blob: Blob): BlobError {
  return new AxiosError('request failed', AxiosError.ERR_BAD_RESPONSE, config, { download: true }, response(config, blob, status))
}

function jsonBlob(status: number) {
  return new Blob([JSON.stringify({ code: status, message: '下载失败', traceId: 'download-trace' })], { type: 'application/json' })
}

describe('公共 Axios 认证', () => {
  let token: string
  let version: number
  let unauthorized: ReturnType<typeof vi.fn>
  const originalAdapter = http.defaults.adapter

  beforeEach(() => {
    vi.clearAllMocks()
    token = 'memory-token'
    version = 1
    unauthorized = vi.fn(() => {
      token = ''
      version++
      ElMessage.error('登录状态已失效，请重新登录')
    })
    configureHttpAuth({
      getAccessToken: () => token,
      getSessionVersion: () => version,
      onUnauthorized: unauthorized
    })
  })

  afterEach(() => { http.defaults.adapter = originalAdapter })

  it('注入内存Token并保持data解包', async () => {
    http.defaults.adapter = async (config) => {
      expect(config.headers.get('Authorization')).toBe('Bearer memory-token')
      return response(config, { code: 200, message: '操作成功', data: { id: 1 } })
    }
    await expect(request({ url: '/orders' })).resolves.toEqual({ id: 1 })
  })

  it('无Token时不发送伪造或遗留Bearer头', async () => {
    token = ''
    http.defaults.adapter = async (config) => {
      expect(config.headers.has('Authorization')).toBe(false)
      return response(config, { code: 200, data: null })
    }
    await request({ url: '/orders', headers: { Authorization: 'Bearer stale' } })
  })

  it('普通401只清理当前会话并通知一次', async () => {
    http.defaults.adapter = async (config) => { throw failure(config, 401) }
    await expect(request({ url: '/orders' })).rejects.toBeInstanceOf(AxiosError)
    expect(unauthorized).toHaveBeenCalledWith(1)
    expect(token).toBe('')
    expect(ElMessage.error).toHaveBeenCalledTimes(1)
  })

  it('多个并发401仅执行一次会话处理与提示', async () => {
    const pending: (() => void)[] = []
    http.defaults.adapter = (config) => new Promise((_, reject) => pending.push(() => reject(failure(config, 401))))
    const result = Promise.allSettled([1, 2, 3].map((id) => request({ url: `/orders/${id}` })))
    await vi.waitFor(() => expect(pending).toHaveLength(3))
    pending.forEach((reject) => reject())
    await result
    expect(unauthorized).toHaveBeenCalledTimes(1)
    expect(ElMessage.error).toHaveBeenCalledTimes(1)
  })

  it('旧会话的401不能清除新Token或弹过期提示', async () => {
    let rejectOld: (() => void) | undefined
    http.defaults.adapter = (config) => new Promise((_, reject) => { rejectOld = () => reject(failure(config, 401)) })
    const oldRequest = request({ url: '/orders' }).catch((error: unknown) => error)
    await vi.waitFor(() => expect(rejectOld).toBeTypeOf('function'))
    version++
    token = 'new-session-token'
    rejectOld!()
    await oldRequest
    expect(token).toBe('new-session-token')
    expect(unauthorized).not.toHaveBeenCalled()
    expect(ElMessage.error).not.toHaveBeenCalled()
  })

  it.each([403, 500, 503])('%i错误保留会话及完整AxiosError', async (status) => {
    let original: AxiosError | undefined
    http.defaults.adapter = async (config) => { original = failure(config, status); throw original }
    const error = await request<never>({ url: '/orders' }).catch((caught: TestError) => caught)
    expect(error).toBe(original)
    expect(error.response?.status).toBe(status)
    expect(error.response?.data.traceId).toBe('test-trace')
    expect(error.response?.headers['x-test']).toBe('preserved')
    expect(error.traceId).toBe('test-trace')
    expect(token).toBe('memory-token')
    expect(unauthorized).not.toHaveBeenCalled()
    expect(ElMessage.error).toHaveBeenCalledTimes(1)
  })

  it('网络异常不清除会话且保留原错误', async () => {
    const network = new AxiosError('Network Error', AxiosError.ERR_NETWORK)
    http.defaults.adapter = async () => { throw network }
    await expect(request({ url: '/orders' })).rejects.toBe(network)
    expect(token).toBe('memory-token')
    expect(unauthorized).not.toHaveBeenCalled()
  })

  it.each([409, 429])('保留M4使用的%i状态和响应数据', async (status) => {
    http.defaults.adapter = async (config) => { throw failure(config, status) }
    const error = await request<never>({ url: '/orders/1/urge' }).catch((caught: TestError) => caught)
    expect(error.response?.status).toBe(status)
    expect(error.response?.data.code).toBe(status)
    expect(unauthorized).not.toHaveBeenCalled()
  })

  it('登录401不携带旧Token且不触发全局跳转', async () => {
    http.defaults.adapter = async (config) => {
      expect(config.headers.has('Authorization')).toBe(false)
      throw failure(config, 401)
    }
    await expect(request({ url: '/auth/login', method: 'post' })).rejects.toBeInstanceOf(AxiosError)
    expect(unauthorized).not.toHaveBeenCalled()
    expect(ElMessage.error).toHaveBeenCalledTimes(1)
  })

  it('登录过程的me401交还登录流程清理', async () => {
    http.defaults.adapter = async (config) => { throw failure(config, 401) }
    await expect(request({ url: '/auth/me', authPolicy: 'login' })).rejects.toBeInstanceOf(AxiosError)
    expect(unauthorized).not.toHaveBeenCalled()
    expect(ElMessage.error).toHaveBeenCalledTimes(1)
  })

  it('业务code错误保留真实HTTP状态及响应体', async () => {
    http.defaults.adapter = async (config) => response(config, { code: 409, message: '业务冲突', data: null, traceId: 'business-trace' })
    const error = await request<never>({ url: '/orders' }).catch((caught: TestError) => caught)
    expect(error).toBeInstanceOf(AxiosError)
    expect(error.response?.status).toBe(200)
    expect(error.response?.data.code).toBe(409)
    expect(error.response?.headers['x-test']).toBe('preserved')
    expect(error.traceId).toBe('business-trace')
  })

  it('兼容200加null', async () => {
    http.defaults.adapter = async (config) => response(config, { code: 200, data: null })
    await expect(request({ url: '/orders/1/evaluation' })).resolves.toBeNull()
  })

  it('默认Axios导出保持Blob下载行为', async () => {
    const blob = new Blob(['report'], { type: 'text/csv' })
    http.defaults.adapter = async (config) => response(config, blob)
    await expect(http.request({ url: '/statistics/export', responseType: 'blob' })).resolves.toBe(blob)
  })

  it.each([400, 403, 409, 429, 500, 503])('JSON Blob %i保留原错误、状态、上下文并提取消息', async (status) => {
    const blob = jsonBlob(status)
    let original: BlobError | undefined
    http.defaults.adapter = async (config) => { original = blobFailure(config, status, blob); throw original }
    const error = await request<never>({ url: '/statistics/export', responseType: 'blob' }).catch((e: BlobError) => e)
    expect(error).toBe(original)
    expect(error.response?.data).toBe(blob)
    expect(error.response?.status).toBe(status)
    expect(error.response?.headers['x-test']).toBe('preserved')
    expect(error.config?.responseType).toBe('blob')
    expect(error.request).toEqual({ download: true })
    expect(error.traceId).toBe('download-trace')
    expect(error.parsedResponseData).toEqual({ code: status, message: '下载失败', traceId: 'download-trace' })
    expect(ElMessage.error).toHaveBeenCalledTimes(1)
    expect(ElMessage.error).toHaveBeenCalledWith('下载失败')
    expect(unauthorized).not.toHaveBeenCalled()
    expect(token).toBe('memory-token')
  })

  it('JSON Blob 401按原会话机制清理且保留错误', async () => {
    let original: BlobError | undefined
    http.defaults.adapter = async (config) => { original = blobFailure(config, 401, jsonBlob(401)); throw original }
    const error = await request({ url: '/statistics/export', responseType: 'blob' }).catch((e: BlobError) => e)
    expect(error).toBe(original)
    expect(unauthorized).toHaveBeenCalledTimes(1)
    expect(unauthorized).toHaveBeenCalledWith(1)
    expect(token).toBe('')
    expect(ElMessage.error).toHaveBeenCalledTimes(1)
  })

  it('并发JSON Blob 401仍只处理一次', async () => {
    http.defaults.adapter = async (config) => { throw blobFailure(config, 401, jsonBlob(401)) }
    await Promise.allSettled([1, 2, 3].map(() => request({ url: '/statistics/export', responseType: 'blob' })))
    expect(unauthorized).toHaveBeenCalledTimes(1)
    expect(ElMessage.error).toHaveBeenCalledTimes(1)
  })

  it('Blob异步解析期间建立新会话时旧401不清除新身份', async () => {
    let finish: ((value: string) => void) | undefined
    const blob = jsonBlob(401)
    vi.spyOn(blob, 'text').mockImplementation(() => new Promise((resolve) => { finish = resolve }))
    http.defaults.adapter = async (config) => { throw blobFailure(config, 401, blob) }
    const pending = request<never>({ url: '/statistics/export', responseType: 'blob' }).catch((e: BlobError) => e)
    await vi.waitFor(() => expect(finish).toBeTypeOf('function'))
    version++
    token = 'new-session-token'
    finish!(JSON.stringify({ message: '过期', traceId: 'old-trace' }))
    expect((await pending).response?.status).toBe(401)
    expect(unauthorized).not.toHaveBeenCalled()
    expect(ElMessage.error).not.toHaveBeenCalled()
    expect(token).toBe('new-session-token')
  })

  it.each(['text/plain', 'application/json'])('%s非JSON内容保留原错误不产生二次异常', async (type) => {
    const blob = new Blob(['not json'], { type })
    let original: BlobError | undefined
    http.defaults.adapter = async (config) => { original = blobFailure(config, 503, blob); throw original }
    const error = await request({ url: '/statistics/export', responseType: 'blob' }).catch((e: BlobError) => e)
    expect(error).toBe(original)
    expect(ElMessage.error).toHaveBeenCalledTimes(1)
    expect(ElMessage.error).toHaveBeenCalledWith('request failed')
  })

  it('Blob读取失败不替换原始AxiosError', async () => {
    const blob = jsonBlob(503)
    vi.spyOn(blob, 'text').mockRejectedValue(new Error('read failed'))
    let original: BlobError | undefined
    http.defaults.adapter = async (config) => { original = blobFailure(config, 503, blob); throw original }
    const error = await request({ url: '/statistics/export', responseType: 'blob' }).catch((e: BlobError) => e)
    expect(error).toBe(original)
    expect(ElMessage.error).toHaveBeenCalledTimes(1)
    expect(ElMessage.error).toHaveBeenCalledWith('request failed')
  })

  it('Blob无MIME时使用响应Content-Type并支持problem+json', async () => {
    http.defaults.adapter = async (config) => {
      const error = blobFailure(config, 400, new Blob(['{"message":"参数错误"}']))
      error.response!.headers['content-type'] = 'application/problem+json; charset=utf-8'
      throw error
    }
    await expect(request({ url: '/statistics/export', responseType: 'blob' })).rejects.toBeInstanceOf(AxiosError)
    expect(ElMessage.error).toHaveBeenCalledTimes(1)
    expect(ElMessage.error).toHaveBeenCalledWith('参数错误')
  })

  it('超过64KiB的错误Blob不读取', async () => {
    const blob = new Blob([new Uint8Array(64 * 1024 + 1)], { type: 'application/json' })
    const read = vi.spyOn(blob, 'text')
    http.defaults.adapter = async (config) => { throw blobFailure(config, 503, blob) }
    await expect(request({ url: '/statistics/export', responseType: 'blob' })).rejects.toBeInstanceOf(AxiosError)
    expect(read).not.toHaveBeenCalled()
  })

  it.each(['null', '[]', '{"message":{},"traceId":42}'])('非错误对象或字段类型异常时安全降级：%s', async (body) => {
    http.defaults.adapter = async (config) => { throw blobFailure(config, 503, new Blob([body], { type: 'application/json' })) }
    await expect(request({ url: '/statistics/export', responseType: 'blob' })).rejects.toBeInstanceOf(AxiosError)
    expect(ElMessage.error).toHaveBeenCalledTimes(1)
    expect(ElMessage.error).toHaveBeenCalledWith('request failed')
  })
})
