import { request } from './http'

export interface FileInfo { fileId: number; mediaType: string; size: number }
export const MAX_IMAGE_BYTES = 5 * 1024 * 1024
export const UPLOAD_UNAVAILABLE_MESSAGE = '上传服务当前未启用或地址不可用（404），请联系管理员确认文件模块状态。'

// 只做选择时的快速反馈，内容与像素安全检查仍由后端执行。
export function imageSelectionError(file: Pick<File, 'size' | 'type'>): string | null {
  if (file.size === 0) return '请选择非空图片'
  if (file.size > MAX_IMAGE_BYTES) return '单张原始图片不能超过5 MiB'
  if (!['image/jpeg', 'image/png'].includes(file.type)) return '仅支持JPEG或PNG图片，实际内容仍由服务端验证'
  return null
}

export function uploadImage(file: File): Promise<FileInfo> {
  const data = new FormData()
  data.append('file', file)
  return request<FileInfo>({ url: '/files/upload', method: 'post', data, errorMessageByStatus: { 404: UPLOAD_UNAVAILABLE_MESSAGE } })
}

/** 私有文件内容。接口使用 JWT 鉴权，必须通过 axios 以 blob 形式读取，不能直接作为 img.src。 */
export function downloadFileContent(fileId: number): Promise<Blob> {
  return request<Blob>({
    url: `/files/${fileId}/content`,
    method: 'get',
    responseType: 'blob',
    errorMessageByStatus: { 404: '附件不存在或无权访问', 403: '无权访问该附件' }
  })
}
