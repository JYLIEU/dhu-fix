import axios, { AxiosError, type AxiosRequestConfig, type InternalAxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'

const http = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL ?? '/api',
  timeout: 15000
})

export interface AuthRequestConfig extends AxiosRequestConfig {
  authPolicy?: 'public' | 'login'
  authSessionVersion?: number
  errorMessageByStatus?: Partial<Record<number, string>>
}

interface AuthCallbacks {
  getAccessToken(): string
  getSessionVersion(): number
  onUnauthorized(version: number): void
}

let auth: AuthCallbacks | undefined
let handledUnauthorizedVersion: number | undefined

// 由 main.ts 在路由初始导航前接入，http 不依赖 store 或 router。
export function configureHttpAuth(callbacks: AuthCallbacks) {
  auth = callbacks
  handledUnauthorizedVersion = undefined
}

function isLoginRequest(config: AxiosRequestConfig): boolean {
  return config.url?.split('?')[0].replace(/\/$/, '').endsWith('/auth/login') ?? false
}

http.interceptors.request.use((config) => {
  const requestConfig = config as InternalAxiosRequestConfig & AuthRequestConfig
  requestConfig.authSessionVersion = auth?.getSessionVersion()
  if (requestConfig.authPolicy === 'public' || isLoginRequest(config)) {
    config.headers.delete('Authorization')
  } else {
    const token = auth?.getAccessToken()
    if (token) config.headers.set('Authorization', `Bearer ${token}`)
    else config.headers.delete('Authorization')
  }
  return config
})

interface ErrorDetails {
  code?: number
  message?: string
  traceId?: string
}

type HttpError = AxiosError & { traceId?: string; parsedResponseData?: ErrorDetails }

async function errorDetails(error: HttpError): Promise<ErrorDetails | undefined> {
  const data = error.response?.data
  if (error.config?.responseType !== 'blob' || !(data instanceof Blob)) return data as ErrorDetails | undefined
  const mediaType = (data.type || String(error.response?.headers['content-type'] ?? '')).split(';')[0].trim()
  // 仅读取小型JSON错误体；原始Blob和Axios响应上下文保持不变。
  if (data.size > 64 * 1024 || !/^application\/(?:json|[\w.+-]+\+json)$/i.test(mediaType)) return undefined
  try {
    const parsed: unknown = JSON.parse(await data.text())
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) return undefined
    const body = parsed as Record<string, unknown>
    const details: ErrorDetails = {
      code: typeof body.code === 'number' ? body.code : undefined,
      message: typeof body.message === 'string' ? body.message : undefined,
      traceId: typeof body.traceId === 'string' ? body.traceId : undefined
    }
    error.parsedResponseData = details
    return details
  } catch {
    return undefined
  }
}

async function rejectRequest(error: HttpError): Promise<never> {
  const config = error.config as AuthRequestConfig | undefined
  const body = await errorDetails(error)
  if (body?.traceId) error.traceId = body.traceId
  if (error.response?.status === 401 && auth && config) {
    const version = config.authSessionVersion
    if (version !== auth.getSessionVersion()) return Promise.reject(error)
    if (config.authPolicy !== 'public' && config.authPolicy !== 'login' && !isLoginRequest(config)) {
      if (version !== handledUnauthorizedVersion) {
        handledUnauthorizedVersion = version
        auth.onUnauthorized(version)
      }
      return Promise.reject(error)
    }
  }
  const contextualMessage = error.response?.status === undefined ? undefined : config?.errorMessageByStatus?.[error.response.status]
  const message = contextualMessage ?? (error.response?.status === 403
    ? body?.message || '无权限执行此操作'
    : body?.message || error.message || '网络异常')
  const m1Hints: Record<string, string> = {
    '容量不能低于当前负载': '容量不能低于正在处理的工单数，请重新查询后调整。',
    '人员容量更新冲突': '人员信息已变化，请重新查询后再保存。',
    '请先处理完所有未结束的报修工单': '还有未结束的报修，请到「我的工单」处理完后再注销。',
    '原密码不正确': '原密码不正确，请检查后重新输入。',
    '当前密码不正确': '当前密码不正确，请重新输入后再确认注销。',
    '凭证更新冲突，请重新登录': '登录信息已变化，请重新登录后再试。',
    '服务区域位置不存在、已停用或层级关系不合法': '该位置或上级已停用或设置有误，请先检查位置字典。',
    '技能类别不存在或已停用': '该故障类别已停用或不存在，请检查故障类别后再维护技能。',
    '同一范围内已有该名称（包含停用项）': '该名称已被使用，请换一个名称，或查找并启用原记录。'
  }
  const isM1 = /^\/(admin\/(workers|users|dictionaries)|users\/me)\//.test(config?.url ?? '')
  ElMessage.error(isM1 && Object.prototype.hasOwnProperty.call(m1Hints, message) ? m1Hints[message] : message.replace(/^用户名/, '登录账号'))
  return Promise.reject(error)
}

http.interceptors.response.use(
  (response) => {
    const body = response.data
    if (body && typeof body === 'object' && 'code' in body) {
      if (body.code === 200) {
        return body.data
      }
      return rejectRequest(new AxiosError(body.message || '请求失败', AxiosError.ERR_BAD_RESPONSE,
        response.config, response.request, response))
    }
    return body
  },
  (error: AxiosError) => rejectRequest(error)
)

export default http

/**
 * 响应拦截器已经把统一响应体解包为 data，这里用泛型还原调用方期望的类型。
 */
export function request<T>(config: AuthRequestConfig): Promise<T> {
  return http.request(config) as unknown as Promise<T>
}
