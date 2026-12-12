<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  getUnreadCount,
  listNotifications,
  markNotificationRead,
  type NotificationItem
} from '@/api/notification'
import {
  formatNotificationType,
  formatShanghaiTime,
  NOTIFICATION_TYPE_OPTIONS
} from '@/utils/m4Formatters'

const router = useRouter()
const loading = ref(false)
const unreadTotal = ref(0)
const total = ref(0)
const records = ref<NotificationItem[]>([])

const query = reactive({
  type: '',
  unreadOnly: false,
  page: 1,
  size: 20
})

async function fetchList() {
  loading.value = true
  try {
    const [pageRes, countRes] = await Promise.all([
      listNotifications({
        type: query.type || undefined,
        unreadOnly: query.unreadOnly || undefined,
        page: query.page,
        size: query.size
      }),
      getUnreadCount().catch(() => ({ unreadCount: 0 }))
    ])
    records.value = pageRes.records
    total.value = pageRes.total
    unreadTotal.value = countRes.unreadCount
  } finally {
    loading.value = false
  }
}

async function handleMarkRead(row: NotificationItem) {
  if (!row.read) {
    const updated = await markNotificationRead(row.id)
    row.read = updated.read
    row.readAt = updated.readAt
    if (unreadTotal.value > 0) unreadTotal.value -= 1
    ElMessage.success('已标记为已读')
  }
}

function handleOpenOrder(row: NotificationItem) {
  handleMarkRead(row)
  if (row.orderId) {
    router.push({ path: '/quality/workbench', query: { orderId: String(row.orderId) } })
  }
}

function resetSearch() {
  query.page = 1
  fetchList()
}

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
      <el-button type="primary" plain @click="fetchList">刷新</el-button>
    </div>

    <el-skeleton v-if="loading" :rows="4" animated />
    <el-empty v-else-if="records.length === 0" description="暂无消息记录" />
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
      <el-table-column prop="content" label="消息内容" min-width="260" />
      <el-table-column label="接收时间" width="180">
        <template #default="{ row }">{{ formatShanghaiTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="180" fixed="right">
        <template #default="{ row }">
          <el-button v-if="!row.read" type="primary" link @click="handleMarkRead(row)">标为已读</el-button>
          <el-button v-if="row.orderId" type="success" link @click="handleOpenOrder(row)">查看工单</el-button>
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
