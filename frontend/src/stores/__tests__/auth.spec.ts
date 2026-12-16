import { createPinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { AxiosError, AxiosHeaders, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios'
import { useAuthStore, configureAuthNavigation } from '../auth'
import http, { configureHttpAuth } from '../../api/http'
import type { CurrentUser } from '../../types/auth'

vi.mock('element-plus', () => ({ ElMessage: { error: vi.fn() } }))

const user: CurrentUser = { userId: 2001, username: 'real-user', displayName: '服务端姓名', roles: ['WORKER', 'REPORTER'] }
const credentials = { username: 'real-user', password: 'test-only-password' }
function response(config: InternalAxiosRequestConfig, data: unknown): AxiosResponse {
  return { config, data: { code: 200, message: '操作成功', data }, status: 200, statusText: 'OK', headers: new AxiosHeaders() }
}

describe('Pinia纯内存登录态', () => {
  let auth: ReturnType<typeof useAuthStore>
  let unauthorized: ReturnType<typeof vi.fn>
  let navigate: ReturnType<typeof vi.fn>
  const originalAdapter = http.defaults.adapter

  beforeEach(() => {
    vi.clearAllMocks()
    auth = useAuthStore(createPinia())
    navigate = vi.fn()
    configureAuthNavigation(navigate)
    unauthorized = vi.fn((version: number) => auth.clearAuth(version))
    configureHttpAuth({
      getAccessToken: () => auth.accessToken,
      getSessionVersion: () => auth.sessionVersion,
      onUnauthorized: unauthorized
    })
    http.defaults.adapter = async (config) => response(config, config.url === '/auth/login'
      ? { accessToken: 'server-token', expiresInSeconds: 900 } : user)
  })

  afterEach(() => {
    http.defaults.adapter = originalAdapter
    vi.unstubAllGlobals()
    vi.useRealTimers()
  })

  it('真实接口调用顺序为login再me，参数、Bearer和用户信息正确', async () => {
    const paths: string[] = []
    http.defaults.adapter = async (config) => {
      paths.push(config.url!)
      if (config.url === '/auth/login') {
        expect(config.method).toBe('post')
        expect(JSON.parse(config.data)).toEqual(credentials)
        expect(config.headers.has('Authorization')).toBe(false)
        expect(auth.isLoading).toBe(true)
        expect(auth.isAuthenticated).toBe(false)
        return response(config, { accessToken: 'server-token', expiresInSeconds: 900 })
      }
      expect(config.method).toBe('get')
      expect(config.headers.get('Authorization')).toBe('Bearer server-token')
      expect(auth.accessToken).toBe('server-token')
      expect(auth.isAuthenticated).toBe(false)
      return response(config, user)
    }
    await expect(auth.login(credentials)).resolves.toBe(true)
    expect(paths).toEqual(['/auth/login', '/auth/me'])
    expect(auth.currentUser).toEqual(user)
    expect(auth.currentUser?.roles).toEqual(['WORKER', 'REPORTER'])
    expect(auth.isAuthenticated).toBe(true)
    expect(auth.isLoading).toBe(false)
  })

  it.each([401, 403, 500, 503])('登录时me失败%i清理临时Token且不触发全局401跳转', async (status) => {
    http.defaults.adapter = async (config) => {
      if (config.url === '/auth/login') return response(config, { accessToken: 'temporary', expiresInSeconds: 900 })
      throw new AxiosError('failed', 'ERR_BAD_RESPONSE', config, undefined,
        { ...response(config, null), status, data: { code: status, message: '失败' } })
    }
    await expect(auth.login(credentials)).rejects.toBeInstanceOf(AxiosError)
    expect(auth.accessToken).toBe('')
    expect(auth.currentUser).toBeNull()
    expect(auth.isAuthenticated).toBe(false)
    expect(auth.isLoading).toBe(false)
    expect(unauthorized).not.toHaveBeenCalled()
  })

  it('me网络失败同样清理临时Token', async () => {
    http.defaults.adapter = async (config) => {
      if (config.url === '/auth/login') return response(config, { accessToken: 'temporary', expiresInSeconds: 900 })
      throw new AxiosError('Network Error', AxiosError.ERR_NETWORK, config)
    }
    await expect(auth.login(credentials)).rejects.toBeInstanceOf(AxiosError)
    expect(auth.accessToken).toBe('')
    expect(auth.currentUser).toBeNull()
    expect(auth.isLoading).toBe(false)
  })

  it('登录接口失败清理状态且不请求me', async () => {
    const adapter = vi.fn(async (config: InternalAxiosRequestConfig) => {
      throw new AxiosError('failed', 'ERR_BAD_RESPONSE', config, undefined,
        { ...response(config, null), status: 401, data: { code: 401, message: '用户名或密码错误' } })
    })
    http.defaults.adapter = adapter
    await expect(auth.login(credentials)).rejects.toBeInstanceOf(AxiosError)
    expect(adapter).toHaveBeenCalledTimes(1)
    expect(auth.accessToken).toBe('')
    expect(auth.isLoading).toBe(false)
    expect(unauthorized).not.toHaveBeenCalled()
  })

  it('新Pinia实例模拟刷新和重开后没有旧身份', async () => {
    await auth.login(credentials)
    const fresh = useAuthStore(createPinia())
    expect(fresh.accessToken).toBe('')
    expect(fresh.currentUser).toBeNull()
    expect(fresh.isAuthenticated).toBe(false)
  })

  it('logout先调用服务端撤销再清理内存并导航', async () => {
    const requests: string[] = []
    http.defaults.adapter = async (config) => {
      requests.push(config.url!)
      return response(config, config.url === '/auth/login' ? { accessToken: 'token', expiresInSeconds: 900 } : user)
    }
    await auth.login(credentials)
    const version = auth.sessionVersion
    await auth.logout()
    expect(auth.sessionVersion).toBeGreaterThan(version)
    expect(auth.accessToken).toBe('')
    expect(auth.currentUser).toBeNull()
    expect(requests).toEqual(['/auth/login', '/auth/me', '/auth/logout'])
    expect(navigate).toHaveBeenCalledTimes(1)
  })

  it('不读写任何本地存储或Cookie', async () => {
    const forbidden = vi.fn(() => { throw new Error('持久化被禁止') })
    const storage = { getItem: forbidden, setItem: forbidden, removeItem: forbidden, clear: forbidden }
    vi.stubGlobal('localStorage', storage)
    vi.stubGlobal('sessionStorage', storage)
    vi.stubGlobal('document', Object.defineProperty({}, 'cookie', { get: forbidden, set: forbidden }))
    await auth.login(credentials)
    await auth.logout()
    expect(forbidden).not.toHaveBeenCalled()
  })

  it('退出失败仍清理本地身份并导航，但向调用方保留失败', async () => {
    await auth.login(credentials)
    http.defaults.adapter = async (config) => {
      expect(config.headers.get('Authorization')).toBe('Bearer server-token')
      throw new AxiosError('failed', 'ERR_BAD_RESPONSE', config, undefined, { ...response(config, null), status: 503 })
    }
    await expect(auth.logout()).rejects.toBeInstanceOf(AxiosError)
    expect(auth.accessToken).toBe('')
    expect(auth.currentUser).toBeNull()
    expect(navigate).toHaveBeenCalledTimes(1)
  })

  it('注销失败保留登录，成功后清理会话并返回登录页', async () => {
    await auth.login(credentials)
    http.defaults.adapter = async config => {
      throw new AxiosError('conflict', 'ERR_BAD_RESPONSE', config, undefined, { ...response(config, null), status: 409 })
    }
    await expect(auth.cancelAccount('password')).rejects.toBeInstanceOf(AxiosError)
    expect(auth.isAuthenticated).toBe(true)
    http.defaults.adapter = async config => response(config, null)
    await auth.cancelAccount('password')
    expect(auth.isAuthenticated).toBe(false)
    expect(navigate).toHaveBeenCalledTimes(1)
  })

  it('修改密码成功才清理身份并导航，失败保留会话', async () => {
    await auth.login(credentials)
    http.defaults.adapter = async (config) => {
      expect(config.url).toBe('/users/me/password')
      expect(config.method).toBe('put')
      expect(JSON.parse(config.data)).toEqual({ oldPassword: 'old', newPassword: 'test-only-next-password' })
      throw new AxiosError('wrong old password', 'ERR_BAD_RESPONSE', config, undefined, { ...response(config, null), status: 400 })
    }
    await expect(auth.changePassword({ oldPassword: 'old', newPassword: 'test-only-next-password' })).rejects.toBeInstanceOf(AxiosError)
    expect(auth.isAuthenticated).toBe(true)
    expect(navigate).not.toHaveBeenCalled()
    http.defaults.adapter = async (config) => response(config, null)
    await auth.changePassword({ oldPassword: 'old', newPassword: 'test-only-next-password' })
    expect(auth.isAuthenticated).toBe(false)
    expect(navigate).toHaveBeenCalledTimes(1)
  })

  it('旧退出响应不清除新登录会话或触发导航', async () => {
    await auth.login(credentials)
    let finish: (() => void) | undefined
    http.defaults.adapter = async (config) => {
      if (config.url === '/auth/logout') return new Promise((resolve) => { finish = () => resolve(response(config, null)) })
      return response(config, config.url === '/auth/login' ? { accessToken: 'new-token', expiresInSeconds: 900 } : user)
    }
    const pending = auth.logout()
    await vi.waitFor(() => expect(finish).toBeTypeOf('function'))
    await auth.login(credentials)
    finish!()
    await pending
    expect(auth.accessToken).toBe('new-token')
    expect(navigate).not.toHaveBeenCalled()
  })

  it('不根据expiresInSeconds设置强制退出定时器', async () => {
    vi.useFakeTimers()
    await auth.login(credentials)
    await vi.advanceTimersByTimeAsync(901_000)
    expect(auth.isAuthenticated).toBe(true)
  })

  it('已有会话的me服务器故障不误清理登录态', async () => {
    await auth.login(credentials)
    http.defaults.adapter = async (config) => {
      throw new AxiosError('failed', 'ERR_BAD_RESPONSE', config, undefined,
        { ...response(config, null), status: 503, data: { code: 503, message: '依赖不可用' } })
    }
    await expect(auth.fetchCurrentUser()).rejects.toBeInstanceOf(AxiosError)
    expect(auth.isAuthenticated).toBe(true)
    expect(auth.currentUser).toEqual(user)
  })

  it.each(['success', '401'])('旧登录流程me迟到%s不覆盖或清除新会话', async (outcome) => {
    let finishOld: (() => void) | undefined
    http.defaults.adapter = async (config) => {
      if (config.url === '/auth/login') {
        const name = JSON.parse(config.data).username
        return response(config, { accessToken: name, expiresInSeconds: 900 })
      }
      if (config.headers.get('Authorization') === 'Bearer old') {
        return new Promise((resolve, reject) => {
          finishOld = () => outcome === 'success'
            ? resolve(response(config, { ...user, username: 'old' }))
            : reject(new AxiosError('failed', 'ERR_BAD_RESPONSE', config, undefined,
              { ...response(config, null), status: 401, data: { code: 401, message: '失效' } }))
        })
      }
      return response(config, { ...user, username: 'new' })
    }
    const old = auth.login({ ...credentials, username: 'old' }).catch((error: unknown) => error)
    await vi.waitFor(() => expect(finishOld).toBeTypeOf('function'))
    await auth.login({ ...credentials, username: 'new' })
    finishOld!()
    await old
    expect(auth.accessToken).toBe('new')
    expect(auth.currentUser?.username).toBe('new')
    expect(auth.isAuthenticated).toBe(true)
    expect(unauthorized).not.toHaveBeenCalled()
  })
})
