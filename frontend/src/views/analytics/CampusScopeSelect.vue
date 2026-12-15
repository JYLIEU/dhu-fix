<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { getCampusOptions, type CampusOption } from '@/api/analytics'

const campusId = defineModel<number>()
const emit = defineEmits<{ unavailable: [campusId: number] }>()
const options = ref<CampusOption[]>([])
const loading = ref(true)
const failed = ref(false)

function clearUnavailableCampus() {
  if (campusId.value === undefined) return
  emit('unavailable', campusId.value)
  campusId.value = undefined
}

async function loadOptions() {
  loading.value = true
  failed.value = false
  try {
    options.value = await getCampusOptions()
    if (campusId.value !== undefined && !options.value.some(({ id }) => id === campusId.value)) {
      clearUnavailableCampus()
    }
  } catch {
    options.value = []
    clearUnavailableCampus()
    failed.value = true
  } finally {
    loading.value = false
  }
}

onMounted(loadOptions)
</script>

<template>
  <div class="campus-filter">
    <el-select
      :model-value="campusId"
      :placeholder="loading ? '正在加载校区' : failed ? '校区加载失败' : options.length ? '全部授权校区' : '暂无可用的授权校区'"
      :loading="loading"
      :disabled="loading || options.length === 0"
      aria-label="校区筛选"
      clearable
      filterable
      @update:model-value="campusId = typeof $event === 'number' ? $event : undefined"
    >
      <el-option v-for="option in options" :key="option.id" :label="option.name" :value="option.id" />
    </el-select>
    <el-button v-if="failed" link type="primary" @click="loadOptions">重试校区加载</el-button>
  </div>
</template>

<style scoped>
.campus-filter {
  display: flex;
  align-items: center;
  gap: 8px;
}
.el-select {
  width: 185px;
}
</style>
