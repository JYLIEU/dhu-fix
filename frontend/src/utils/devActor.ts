/**
 * M1 认证前端接入前的开发身份配置。生产环境应由统一登录状态替换。
 */
export const devCurrentUser = {
  userId: Number(import.meta.env.VITE_DEV_USER_ID ?? 1),
  roles: (import.meta.env.VITE_DEV_ROLES ?? 'REPORTER')
    .split(',')
    .map((role: string) => role.trim())
    .filter(Boolean)
}
