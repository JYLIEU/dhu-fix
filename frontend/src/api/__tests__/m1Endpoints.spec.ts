import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { AxiosError, AxiosHeaders } from 'axios'
import http, { configureHttpAuth } from '../http'
import { register, getCurrentUser } from '../auth'
import { uploadImage, imageSelectionError, MAX_IMAGE_BYTES, UPLOAD_UNAVAILABLE_MESSAGE } from '../files'
import { ElMessage } from 'element-plus'
import { listLocationOptions } from '../system'
vi.mock('element-plus', () => ({ ElMessage: { error: vi.fn() } }))
const adapter = http.defaults.adapter
beforeEach(() => { vi.clearAllMocks(); configureHttpAuth({ getAccessToken: () => 'test-memory', getSessionVersion: () => 1, onUnauthorized: vi.fn() }) })
afterEach(() => { http.defaults.adapter = adapter })

describe('M1真实接口适配', () => {
  it.each([undefined, 12])('复用启用位置查询并传正确校区父级%s', async parentId => {
    http.defaults.adapter = async config => {
      expect(config.url).toBe('/dictionaries/locations'); expect(config.params).toEqual({ page: 2, size: 100, parentId })
      return { config, data: { code: 200, data: { records: [], total: 0, page: 2, size: 100 } }, status: 200, statusText: 'OK', headers: new AxiosHeaders() }
    }
    await expect(listLocationOptions(2, parentId)).resolves.toEqual({ records: [], total: 0, page: 2, size: 100 })
  })
  it('注册走公共接口，不发送已有Token或角色', async () => {
    http.defaults.adapter = async config => {
      expect(config.url).toBe('/auth/register'); expect(config.method).toBe('post')
      expect(config.headers.has('Authorization')).toBe(false)
      expect(JSON.parse(config.data)).toEqual({ username: 'new-user', password: 'test-password', displayName: '测试' })
      return { config, data: { code: 200, data: null }, status: 200, statusText: 'OK', headers: new AxiosHeaders() }
    }
    await expect(register({ username: 'new-user', password: 'test-password', displayName: '测试' })).resolves.toBeNull()
  })
  it('个人信息保留后端VO字段和真实角色', async () => {
    const user = { userId: 22, username: 'worker', displayName: '维修', roles: ['WORKER'] }
    http.defaults.adapter = async config => {
      expect(config.url).toBe('/auth/me'); expect(config.headers.get('Authorization')).toBe('Bearer test-memory')
      return { config, data: { code: 200, data: user }, status: 200, statusText: 'OK', headers: new AxiosHeaders() }
    }
    await expect(getCurrentUser()).resolves.toEqual(user)
  })
  it('上传只发file部分，携带Bearer并返回真实FileInfo', async () => {
    const file = new File(['test-only'], 'example.png', { type: 'image/png' })
    http.defaults.adapter = async config => {
      expect(config.url).toBe('/files/upload'); expect(config.method).toBe('post')
      expect(config.headers.get('Authorization')).toBe('Bearer test-memory')
      expect(config.data).toBeInstanceOf(FormData)
      expect([...config.data.keys()]).toEqual(['file'])
      expect(config.data.get('file').name).toBe('example.png')
      return { config, data: { code: 200, data: { fileId: 77, mediaType: 'image/png', size: 9 } }, status: 200, statusText: 'OK', headers: new AxiosHeaders() }
    }
    await expect(uploadImage(file)).resolves.toEqual({ fileId: 77, mediaType: 'image/png', size: 9 })
  })
  it('模块关闭404保留Axios错误，不伪造上传成功', async () => {
    const file = new File(['test'], 'x.png', { type: 'image/png' })
    let original: AxiosError
    http.defaults.adapter = async config => {
      original = new AxiosError('not found', 'ERR_BAD_REQUEST', config, undefined, { config, data: { code: 404, message: '资源不存在', data: null }, status: 404, statusText: 'Not Found', headers: new AxiosHeaders() })
      throw original
    }
    try { await uploadImage(file); expect.fail('应拒绝上传') }
    catch (error) { expect(error).toBe(original!); expect((error as AxiosError).response?.status).toBe(404); expect((error as AxiosError).response?.data).toEqual({ code: 404, message: '资源不存在', data: null }) }
    expect(ElMessage.error).toHaveBeenLastCalledWith(UPLOAD_UNAVAILABLE_MESSAGE)
    expect(ElMessage.error).toHaveBeenCalledTimes(1)
  })
  it.each(['image/jpeg', 'image/png'])('允许5MiB边界的%s选择', type => expect(imageSelectionError({ type, size: MAX_IMAGE_BYTES })).toBeNull())
  it('拒绝超过5MiB', () => expect(imageSelectionError({ type: 'image/png', size: MAX_IMAGE_BYTES + 1 })).toContain('5 MiB'))
  it('拒绝空文件', () => expect(imageSelectionError({ type: 'image/png', size: 0 })).toContain('非空'))
  it.each(['image/svg+xml', 'text/plain', ''])('拒绝不支持类型%s，实际内容仍由后端复验', type => expect(imageSelectionError({ type, size: 1 })).toContain('JPEG'))
})
