<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  getUnreadCount,
  listNotifications,
  markAllNotificationsRead,
  markNotificationRead,
  markNotificationsBatchRead,
  type NotificationItem
} from '@/api/notification'
import { emitNotificationSync } from '@/utils/m4NotificationSync'
import { useAuthStore } from '@/stores/auth'
import { optionQueryValue, positiveQueryInteger } from '@/utils/m4Navigation'
import NotificationDetailDialog from './NotificationDetailDialog.vue'
import { useNotificationOrder } from './useNotificationOrder'
import {
  formatNotificationContent,
  formatNotificationType,
  formatShanghaiTime,
  NOTIFICATION_TYPE_OPTIONS
} from '@/utils/m4Formatters'

const SCROLL_STORAGE_PREFIX = 'dhu_fix:notifications:scroll:'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()
const {
  activeNotification,
  canAccessOrder,
  checkingAccess,
  historicalRelease,
  businessAction,
  openNotificationDetail,
  openRelatedOrder,
  navigateToRelatedOrder,
  navigateToBusinessAction,
  clearNotificationDetail,
  returnToNotifications
} = useNotificationOrder()

const loading = ref(false)
const batchReading = ref(false)
const readingAll = ref(false)
const loadError = ref<string | null>(null)
const unreadTotal = ref(0)
const total = ref(0)
const records = ref<NotificationItem[]>([])
const selectedRows = ref<NotificationItem[]>([])
const tableRef = ref<{ clearSelection?: () => void } | null>(null)
let loadSeq = 0
let scrollRestored = false

const query = reactive({
  type: optionQueryValue(route.query.type, NOTIFICATION_TYPE_OPTIONS),
  unreadOnly: route.query.unreadOnly === '1',
  page: positiveQueryInteger(route.query.page) ?? 1,
  size: 20
})

const selectedUnreadIds = computed(() =>
  selectedRows.value.filter((row) => !row.read).map((row) => row.id)
)

const isRowSelectable = (row: NotificationItem) => !row.read

function clearSelection() {
  selectedRows.value = []
  tableRef.value?.clearSelection?.()
}

function handleSelectionChange(rows: NotificationItem[]) {
  selectedRows.value = rows
}

function saveScrollPosition(returnTo: string) {
  if (typeof window === 'undefined' || typeof sessionStorage === 'undefined') return
  try {
    sessionStorage.setItem(`${SCROLL_STORAGE_PREFIX}${returnTo}`, String(window.scrollY))
  } catch {
    // 忽略浏览器存储配额或隐私模式异常
  }
}

function restoreScrollPositionOnce() {
  if (scrollRestored || typeof window === 'undefined' || typeof sessionStorage === 'undefined') return
  scrollRestored = true
  const key = `${SCROLL_STORAGE_PREFIX}${route.fullPath}`
  try {
    const saved = sessionStorage.getItem(key)
    if (saved !== null) {
      sessionStorage.removeItem(key)
      const y = Number(saved)
      if (Number.isFinite(y) && y >= 0) {
        window.scrollTo({ top: y, behavior: 'auto' })
      }
    }
  } catch {
    // 忽略浏览器存储异常
  }
}

async function fetchList() {
  const seq = ++loadSeq
  const session = auth.sessionVersion
  clearSelection()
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
      const maxPage = Math.max(1, Math.ceil(pageRes.total / query.size))
      query.page = Math.min(query.page - 1, maxPage)
      await fetchList()
      return
    }
    records.value = pageRes.records
    total.value = pageRes.total
    unreadTotal.value = countRes.unreadCount
    await nextTick()
    restoreScrollPositionOnce()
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

async function markRowReadIfUnread(row: NotificationItem) {
  if (row.read) return
  const session = auth.sessionVersion
  try {
    const updated = await markNotificationRead(row.id)
    if (session !== auth.sessionVersion) return
    row.read = updated.read
    row.readAt = updated.readAt
    if (unreadTotal.value > 0) unreadTotal.value -= 1
    selectedRows.value = selectedRows.value.filter((item) => item.id !== row.id)
    emitNotificationSync()
  } catch (error) {
    if (session === auth.sessionVersion) ElMessage.error('标记已读失败，请稍后重试')
    throw error
  }
}

async function handleBatchMarkRead() {
  const ids = selectedUnreadIds.value
  if (ids.length === 0 || batchReading.value || readingAll.value) return
  const session = auth.sessionVersion
  batchReading.value = true
  try {
    const result = await markNotificationsBatchRead(ids)
    if (session !== auth.sessionVersion) return
    unreadTotal.value = result.unreadCount
    emitNotificationSync()
    ElMessage.success(result.updatedCount > 0 ? `已将 ${result.updatedCount} 条消息标记为已读` : '所选消息均已为已读状态')
    await fetchList()
  } catch {
    // 错误提示由请求拦截器统一处理，保留当前选择以便重试
  } finally {
    batchReading.value = false
  }
}

async function handleMarkAllRead() {
  if (unreadTotal.value === 0 || readingAll.value || batchReading.value) return
  try {
    await ElMessageBox.confirm(
      `确认将当前账号下的全部 ${unreadTotal.value} 条未读消息（含其他分页）标为已读？`,
      '全部已读确认',
      { type: 'warning', confirmButtonText: '确认全部已读', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  const session = auth.sessionVersion
  readingAll.value = true
  try {
    const result = await markAllNotificationsRead()
    if (session !== auth.sessionVersion) return
    unreadTotal.value = result.unreadCount
    emitNotificationSync()
    ElMessage.success(result.updatedCount > 0 ? `已将全部 ${result.updatedCount} 条未读消息标记为已读` : '当前暂无未读消息')
    await fetchList()
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    readingAll.value = false
  }
}

function buildReturnTo(row: NotificationItem) {
  return router.resolve({
    name: 'notification-center',
    query: {
      type: query.type || undefined,
      unreadOnly: query.unreadOnly ? '1' : undefined,
      page: query.page,
      selectedId: row.id
    }
  }).fullPath
}

async function handleOpenDetail(row: NotificationItem) {
  await openNotificationDetail(row, buildReturnTo(row), () => markRowReadIfUnread(row))
}

async function handleViewOrder(row: NotificationItem) {
  await openRelatedOrder(row, buildReturnTo(row), () => markRowReadIfUnread(row), saveScrollPosition)
}

function handleRowClick(row: NotificationItem, column?: { type?: string; label?: string }) {
  if (column?.type === 'selection' || column?.label === '操作') return
  void handleOpenDetail(row)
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
  scrollRestored = false
  fetchList()
})

watch(() => auth.sessionVersion, () => {
  loadSeq++
  clearSelection()
  records.value = []
  unreadTotal.value = 0
  total.value = 0
  loading.value = false
  batchReading.value = false
  readingAll.value = false
  loadError.value = null
  if (auth.isAuthenticated) void fetchList()
})

onMounted(fetchList)
</script>

<template>
  <el-card shadow="never">
    <template #header>
      <div class="header-bar">
        <span>消息中心</span>
        <el-tag type="danger" effect="plain">未读 {{ unreadTotal }} 条</el-tag>
      </div>
    </template>

    <div class="toolbar">
      <div class="toolbar-filters" aria-label="消息筛选">
        <el-select v-model="query.type" placeholder="全部消息类型" clearable style="width: 180px" @change="resetSearch">
          <el-option
            v-for="opt in NOTIFICATION_TYPE_OPTIONS"
            :key="opt.value"
            :label="opt.label"
            :value="opt.value"
          />
        </el-select>
        <el-checkbox v-model="query.unreadOnly" @change="resetSearch">仅看未读</el-checkbox>
        <el-button plain :loading="loading" @click="fetchList">刷新</el-button>
      </div>
      <div class="toolbar-actions" aria-label="消息批量处理">
        <span class="selection-summary">已选 {{ selectedUnreadIds.length }} 条</span>
        <el-button
          type="primary"
          :loading="batchReading"
          :disabled="selectedUnreadIds.length === 0 || batchReading || readingAll || loading"
          @click="handleBatchMarkRead"
        >
          标为已读
        </el-button>
        <el-button
          type="warning"
          plain
          :loading="readingAll"
          :disabled="unreadTotal === 0 || readingAll || batchReading || loading"
          @click="handleMarkAllRead"
        >
          全部已读
        </el-button>
      </div>
    </div>

    <el-skeleton v-if="loading" :rows="4" animated />
    <el-alert v-else-if="loadError" type="error" show-icon :closable="false" :title="loadError">
      <template #default>
        <el-button type="primary" link @click="fetchList">重新加载</el-button>
      </template>
    </el-alert>
    <el-empty v-else-if="records.length === 0" :description="query.unreadOnly ? '当前筛选条件下没有未读消息' : '当前筛选条件下暂无消息记录'" />
    <el-table
      v-else
      ref="tableRef"
      :data="records"
      row-key="id"
      highlight-current-row
      :current-row-key="positiveQueryInteger(route.query.selectedId)"
      stripe
      class="notification-table"
      @selection-change="handleSelectionChange"
      @row-click="handleRowClick"
    >
      <el-table-column type="selection" width="55" :selectable="isRowSelectable" :reserve-selection="false" />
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
        <template #default="{ row }">{{ formatNotificationContent(row.type, row.content, row.eventKey) }}</template>
      </el-table-column>
      <el-table-column label="接收时间" width="225">
        <template #default="{ row }">{{ formatShanghaiTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="200" fixed="right">
        <template #default="{ row }">
          <el-button type="primary" link @click.stop="handleOpenDetail(row)">查看详情</el-button>
          <el-button
            v-if="row.orderId && row.orderAccessible !== false"
            type="success"
            link
            @click.stop="handleViewOrder(row)"
          >
            查看相关工单
          </el-button>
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
  <NotificationDetailDialog
    :notification="activeNotification"
    :can-access-order="canAccessOrder"
    :checking-access="checkingAccess"
    :historical-release="historicalRelease"
    :business-action="businessAction"
    @close="clearNotificationDetail"
    @view-order="() => navigateToRelatedOrder(saveScrollPosition)"
    @open-business-action="() => navigateToBusinessAction(saveScrollPosition)"
    @return-to-notifications="returnToNotifications"
  />
</template>

<style scoped>
.header-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.toolbar {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: center;
  gap: 12px 16px;
  margin-bottom: 16px;
  padding: 12px 14px;
  background: var(--el-fill-color-lighter);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: var(--el-border-radius-base);
}
.toolbar-filters,
.toolbar-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
}
.toolbar-actions .el-button {
  margin-left: 0;
}
.selection-summary {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
.notification-table :deep(.el-table__row) {
  cursor: pointer;
}
.pager {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}
</style>
