<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  getUnreadCount,
  listNotifications,
  markNotificationRead,
  type NotificationItem
} from '@/api/notification'
import { emitNotificationSync } from '@/utils/m4NotificationSync'
import { useAuthStore } from '@/stores/auth'
import { optionQueryValue, positiveQueryInteger } from '@/utils/m4Navigation'
import ReworkNotificationDialog from './ReworkNotificationDialog.vue'
import { useNotificationOrder } from './useNotificationOrder'
import {
  formatNotificationContent,
  formatNotificationType,
  formatShanghaiTime,
  NOTIFICATION_TYPE_OPTIONS
} from '@/utils/m4Formatters'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()
const { history, openNotificationOrder, clearNotificationOrder, returnToNotifications } = useNotificationOrder()
const loading = ref(false)
const loadError = ref<string | null>(null)
const unreadTotal = ref(0)
const total = ref(0)
const records = ref<NotificationItem[]>([])
let loadSeq = 0

const query = reactive({
  type: optionQueryValue(route.query.type, NOTIFICATION_TYPE_OPTIONS),
  unreadOnly: route.query.unreadOnly === '1',
  page: positiveQueryInteger(route.query.page) ?? 1,
  size: 20
})

async function fetchList() {
  const seq = ++loadSeq
  const session = auth.sessionVersion
  loading.value = true
  loadError.value = null
  try {
    const [pageRes, countRes] = await Promise.all([
      listNotifications({
        type: query.type || undefined,
        unreadOnly: query.unreadOnly || undefined,
        page: query.page,
        size: query.size
      }),
      getUnreadCount()
    ])
    if (seq !== loadSeq || session !== auth.sessionVersion) return
    if (query.unreadOnly && pageRes.records.length === 0 && query.page > 1) {
      query.page -= 1
      await fetchList()
      return
    }
    records.value = pageRes.records
    total.value = pageRes.total
    unreadTotal.value = countRes.unreadCount
  } catch {
    if (seq !== loadSeq || session !== auth.sessionVersion) return
    records.value = []
    loadError.value = '站内消息加载失败，请重试'
  } finally {
    if (seq === loadSeq) {
      loading.value = false
    }
  }
}

async function handleMarkRead(row: NotificationItem) {
  if (row.read) return
  const session = auth.sessionVersion
  try {
    const updated = await markNotificationRead(row.id)
    if (session !== auth.sessionVersion) return
    row.read = updated.read
    row.readAt = updated.readAt
    emitNotificationSync()
    ElMessage.success('已标记为已读')
    await fetchList()
  } catch {
    if (session === auth.sessionVersion) ElMessage.error('标记已读失败，请稍后重试')
  }
}

async function handleOpenOrder(row: NotificationItem) {
  const returnTo = router.resolve({
    name: 'notification-center',
    query: { type: query.type || undefined, unreadOnly: query.unreadOnly ? '1' : undefined, page: query.page }
  }).fullPath
  await openNotificationOrder(row, returnTo, () => handleMarkRead(row))
}

function resetSearch() {
  query.page = 1
  fetchList()
}

watch(() => [route.query.type, route.query.unreadOnly, route.query.page], ([type, unreadOnly, page]) => {
  if (route.name !== 'notification-center') return
  query.type = optionQueryValue(type, NOTIFICATION_TYPE_OPTIONS)
  query.unreadOnly = unreadOnly === '1'
  query.page = positiveQueryInteger(page) ?? 1
  fetchList()
})

watch(() => auth.sessionVersion, () => {
  loadSeq++
  records.value = []
  unreadTotal.value = 0
  total.value = 0
  loading.value = false
  loadError.value = null
  if (auth.isAuthenticated) void fetchList()
})

onMounted(fetchList)
</script>

<template>
  <el-card shadow="never">
    <template #header>
      <div class="header-bar">
        <span>我的消息中心</span>
        <el-tag type="danger" effect="plain">未读 {{ unreadTotal }} 条</el-tag>
      </div>
    </template>

    <div class="filter-bar">
      <el-select v-model="query.type" placeholder="全部消息类型" clearable style="width: 180px" @change="resetSearch">
        <el-option
          v-for="opt in NOTIFICATION_TYPE_OPTIONS"
          :key="opt.value"
          :label="opt.label"
          :value="opt.value"
        />
      </el-select>
      <el-checkbox v-model="query.unreadOnly" @change="resetSearch">仅看未读</el-checkbox>
      <el-button type="primary" plain :loading="loading" @click="fetchList">刷新</el-button>
    </div>

    <el-skeleton v-if="loading" :rows="4" animated />
    <el-alert v-else-if="loadError" type="error" show-icon :closable="false" :title="loadError">
      <template #default>
        <el-button type="primary" link @click="fetchList">重新加载</el-button>
      </template>
    </el-alert>
    <el-empty v-else-if="records.length === 0" :description="query.unreadOnly ? '当前筛选条件下没有未读消息' : '当前筛选条件下暂无消息记录'" />
    <el-table v-else :data="records" stripe>
      <el-table-column label="阅读状态" width="100">
        <template #default="{ row }">
          <el-tag :type="row.read ? 'info' : 'warning'" size="small">
            {{ row.read ? '已读' : '未读' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="消息类型" width="130">
        <template #default="{ row }">
          <el-tag :type="formatNotificationType(row.type).tagType" size="small" effect="plain">
            {{ formatNotificationType(row.type).label }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="orderId" label="关联工单" width="110">
        <template #default="{ row }">
          {{ row.orderId ? `#${row.orderId}` : '--' }}
        </template>
      </el-table-column>
      <el-table-column label="消息内容" min-width="260">
        <template #default="{ row }">{{ formatNotificationContent(row.type, row.content) }}</template>
      </el-table-column>
      <el-table-column label="接收时间" width="180">
        <template #default="{ row }">{{ formatShanghaiTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="180" fixed="right">
        <template #default="{ row }">
          <el-button v-if="!row.read" type="primary" link @click="handleMarkRead(row)">标为已读</el-button>
          <el-button v-if="row.orderId" type="success" link @click="handleOpenOrder(row)">查看相关工单</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div class="pager">
      <el-pagination
        v-model:current-page="query.page"
        v-model:page-size="query.size"
        layout="total, prev, pager, next"
        :total="total"
        @current-change="fetchList"
      />
    </div>
  </el-card>
  <ReworkNotificationDialog
    v-if="history"
    :history="history"
    @close="clearNotificationOrder"
    @return-to-notifications="returnToNotifications"
  />
</template>

<style scoped>
.header-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.filter-bar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 16px;
}
.pager {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}
</style>
