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
    authPolicy: 'public'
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
