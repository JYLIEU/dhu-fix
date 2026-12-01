import axios, { type AxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'

// 临时的 Axios 封装：M1 公共前端壳接入后应替换为统一实例，避免重复维护错误处理。
const http = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL ?? '/api',
  timeout: 15000
})

http.interceptors.response.use(
  (response) => {
    const body = response.data
    if (body && typeof body === 'object' && 'code' in body) {
      if (body.code === 200) {
        return body.data
      }
      ElMessage.error(body.message || '请求失败')
      return Promise.reject(new Error(body.message || '请求失败'))
    }
    return body
  },
  (error) => {
    const message = error?.response?.data?.message || error?.message || '网络异常'
    ElMessage.error(message)
    return Promise.reject(error)
  }
)

export default http

/**
 * 响应拦截器已经把统一响应体解包为 data，这里用泛型还原调用方期望的类型。
 */
export function request<T>(config: AxiosRequestConfig): Promise<T> {
  return http.request(config) as unknown as Promise<T>
}
