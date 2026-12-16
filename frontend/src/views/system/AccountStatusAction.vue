<script setup lang="ts">
defineProps<{ status: string; roles: string[]; busy: boolean }>()
defineEmits<{ change: [] }>()
</script>

<template>
  <template v-if="!roles.includes('SYS_ADMIN')">
    <el-button v-if="status === 'ENABLED'" plain type="danger" :disabled="busy" @click="$emit('change')">停用账号</el-button>
    <el-button v-else-if="status === 'DISABLED'" plain type="primary" :disabled="busy" @click="$emit('change')">启用账号</el-button>
  </template>
</template>
