<script setup lang="ts">
import { onBeforeUnmount, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { imageSelectionError, uploadImage, UPLOAD_UNAVAILABLE_MESSAGE, type FileInfo } from '../../api/files'
const selected = ref<File | null>(null)
const preview = ref('')
const input = ref<HTMLInputElement>()
const busy = ref(false)
const result = ref<FileInfo | null>(null)
const failure = ref('')
function releasePreview() { if (preview.value) URL.revokeObjectURL(preview.value); preview.value = '' }
function clear() {
  if (busy.value) return
  releasePreview(); selected.value = null; result.value = null; failure.value = ''
  if (input.value) input.value.value = ''
}
function choose(event: Event) {
  const file = (event.target as HTMLInputElement).files?.[0]
  clear()
  if (!file) return
  const error = imageSelectionError(file)
  if (error) { failure.value = error; return }
  selected.value = file
  preview.value = URL.createObjectURL(file)
}
async function upload() {
  if (!selected.value || busy.value || result.value) return
  busy.value = true; failure.value = ''
  try { result.value = await uploadImage(selected.value); ElMessage.success('图片已上传') }
  catch (error) {
    const status = (error as { response?: { status?: number } }).response?.status
    failure.value = status === 404 ? UPLOAD_UNAVAILABLE_MESSAGE
      : '上传失败，已保留所选图片；请按错误提示处理后重试。'
  } finally { busy.value = false }
}
onBeforeUnmount(releasePreview)
</script>
<template>
  <el-card shadow="never">
    <template #header>文件服务测试（管理员）</template>
    <el-alert title="请选择不超过 5 MiB 的 JPEG 或 PNG 图片。测试上传的图片为私有文件，未绑定任何报修记录，本页不能关联工单或查看已上传的图片。" type="info" :closable="false" />
    <div class="upload-form">
      <label for="m1-image-input">选择图片</label>
      <input id="m1-image-input" ref="input" type="file" accept="image/jpeg,image/png" :disabled="busy" @change="choose" />
      <el-alert v-if="failure" :title="failure" type="error" :closable="false" />
      <template v-if="selected">
        <p class="filename">{{ selected.name }} · 原始大小 {{ selected.size }} 字节</p>
        <img :src="preview" alt="所选图片的本地预览" class="preview" @error="failure = '无法预览，请检查图片能否正常打开，或另选一张。'" />
        <p class="hint">这里显示的是本机原图，请在上传后查看下方结果。</p>
      </template>
      <el-empty v-else description="尚未选择图片" :image-size="72" />
      <div class="actions"><el-button type="primary" :loading="busy" :disabled="!selected || !!result" @click="upload">上传图片</el-button><el-button type="primary" plain :disabled="busy || !selected" @click="clear">重新选择</el-button></div>
    </div>
    <el-descriptions v-if="result" title="上传结果" :column="1" border>
      <el-descriptions-item label="文件ID">{{ result.fileId }}</el-descriptions-item>
      <el-descriptions-item label="图片格式">{{ result.mediaType }}</el-descriptions-item>
      <el-descriptions-item label="实际存储大小">{{ result.size }} 字节（图片处理后）</el-descriptions-item>
    </el-descriptions>
  </el-card>
</template>
<style scoped>
.upload-form { display: grid; gap: 16px; margin: 20px 0; }.upload-form input { max-width: 100%; }
.upload-form input::file-selector-button { height: 32px; padding: 0 15px; font-size: 14px; margin-right: 12px; background: var(--el-color-primary-light-9); color: var(--el-color-primary); border: 1px solid var(--el-color-primary-light-5); border-radius: var(--el-border-radius-base); cursor: pointer; }
.preview { max-width: 100%; max-height: 320px; object-fit: contain; justify-self: start; border: 1px solid var(--el-border-color-light); border-radius: var(--el-border-radius-base); }
.filename { overflow-wrap: anywhere; margin: 0; }.hint { color: var(--el-text-color-secondary); font-size: 13px; margin: 0; }
.actions { display: flex; flex-wrap: wrap; gap: 12px; }.actions :deep(.el-button) { margin-left: 0; }
</style>
