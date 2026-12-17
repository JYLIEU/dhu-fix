import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { AxiosError, AxiosHeaders } from 'axios'
import http, { configureHttpAuth } from '../http'
import { cancelAccount, register, getCurrentUser } from '../auth'
import { uploadImage, imageSelectionError, MAX_IMAGE_BYTES, UPLOAD_UNAVAILABLE_MESSAGE } from '../files'
import { ElMessage } from 'element-plus'
import { listLocationOptions, previewWorkerArea, addWorkerArea } from '../system'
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

it('自主注销只提交当前密码，使用当前会话', async () => {
  http.defaults.adapter = async config => {
    expect(config.url).toBe('/users/me/cancel')
    expect(config.method).toBe('post')
    expect(config.headers.has('Authorization')).toBe(true)
    expect(JSON.parse(config.data)).toEqual({ currentPassword: 'test-password' })
    return { config, data: { code: 200, data: null }, status: 200, statusText: 'OK', headers: new AxiosHeaders() }
  }
  await cancelAccount('test-password')
})

it('预览仅查询，确认只提交核对过的地点，普通添加仍使用原请求', async () => {
  const calls: unknown[] = []
  http.defaults.adapter = async config => {
    calls.push([config.url, JSON.parse(config.data)])
    return { config, data: { code: 200, data: { name: '校区', covered: [{ locationId: 9 }] } },
      status: 200, statusText: 'OK', headers: new AxiosHeaders() }
  }
  const plan = await previewWorkerArea(11, 2)
  const path = '/admin/workers/11/areas'
  expect(calls).toEqual([[path + '/preview', { locationId: 2 }]])
  await addWorkerArea(11, 2, plan.covered.map(item => item.locationId))
  await addWorkerArea(11, 3)
  expect(calls.slice(1)).toEqual([[path, { locationId: 2, confirmedLocationIds: [9] }], [path, { locationId: 3 }]])
})

it('注销被未结束报修拦截时，保留失败结果并提示下一步', async () => {
  http.defaults.adapter = async config => {
    throw new AxiosError('Conflict', 'ERR_BAD_REQUEST', config, undefined, {
      config, status: 409, statusText: 'Conflict', headers: new AxiosHeaders(),
      data: { code: 409, message: '请先处理完所有未结束的报修工单' }
    })
  }
  await expect(cancelAccount('test-password')).rejects.toBeInstanceOf(AxiosError)
  expect(ElMessage.error).toHaveBeenCalledWith('还有未结束的报修，请到「我的工单」处理完后再注销。')
})
