export interface LoginRequest {
  username: string
  password: string
}

export interface RegisterRequest {
  username: string
  password: string
  displayName: string
}

export interface LoginTokenResponse {
  accessToken: string
  expiresInSeconds: number
}

export interface CurrentUser {
  userId: number
  username: string
  displayName: string
  roles: string[]
}
