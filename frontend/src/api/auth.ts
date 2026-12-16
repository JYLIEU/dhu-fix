import { request } from './http'
import type { CurrentUser, LoginRequest, LoginTokenResponse, RegisterRequest } from '../types/auth'

export function register(data: RegisterRequest): Promise<void> {
  return request<void>({ url: '/auth/register', method: 'post', data, authPolicy: 'public' })
}

export function login(data: LoginRequest): Promise<LoginTokenResponse> {
  return request<LoginTokenResponse>({
    url: '/auth/login',
    method: 'post',
    data,
    authPolicy: 'public',
    errorMessageByStatus: {
      401: '登录未成功，请核对账号和密码。若仍无法登录，请联系管理员确认账号是否可用。',
      429: '尝试次数过多，请稍后再登录。'
    }
  })
}

export function getCurrentUser(duringLogin = false): Promise<CurrentUser> {
  return request<CurrentUser>({
    url: '/auth/me',
    method: 'get',
    authPolicy: duringLogin ? 'login' : undefined
  })
}
export function logout(): Promise<void> {
  return request<void>({ url: '/auth/logout', method: 'post' })
}
export function changePassword(data: { oldPassword: string; newPassword: string }): Promise<void> {
  return request<void>({ url: '/users/me/password', method: 'put', data })
}

export function cancelAccount(currentPassword: string): Promise<void> {
  return request<void>({ url: '/users/me/cancel', method: 'post', data: { currentPassword } })
}
