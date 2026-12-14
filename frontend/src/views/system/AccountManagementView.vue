<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { request } from '../../api/http'
import { listLocationOptions, type DictionaryItem } from '../../api/system'

interface Account {
  id: number
  username: string
  displayName: string
  status: string
  roles: string[]
  campusIds: number[]
}
const api = '/admin/users'
const users = ref<Account[]>([])
const campuses = ref<DictionaryItem[]>([])
const busy = ref(false)
const ready = ref(false)
const open = ref(false)
const editing = ref<Account>()
const form = reactive({ username: '', password: '', displayName: '', role: '', campusIds: [] as number[] })
async function load() {
  ready.value = false
  const roots: DictionaryItem[] = []
  for (let page = 1; ; page++) {
    const result = await listLocationOptions(page)
    roots.push(...result.records.filter(c => c.level === 1 && c.parentId == null))
    if (!result.records.length || page * 100 >= result.total) break
  }
  campuses.value = roots
  users.value = await request<Account[]>({ url: api, method: 'get' })
  ready.value = true
}
onMounted(load)
function edit(row?: Account) {
  editing.value = row
  Object.assign(form, { username: row?.username ?? '', displayName: row?.displayName ?? '', password: '',
    role: row?.roles.includes('LOGISTICS_ADMIN') ? 'LOGISTICS_ADMIN' : '', campusIds: [...(row?.campusIds ?? [])] })
  open.value = true
}
function names(ids: number[]) {
  return ids.map(id => campuses.value.find(c => c.id === id)?.name ?? String(id)).join('、') || '未授权'
}
async function save() {
  if (busy.value) return
  const row = editing.value
  const { role, password, campusIds } = form
  const username = form.username.trim(), displayName = form.displayName.trim()
  if (!row && (!username || !displayName || password.trim() === '' || password.length < 8 || new TextEncoder().encode(password).length > 72))
    return ElMessage.warning('请填写登录账号和姓名，密码至少 8 个字符且不超过 72 字节')
  if (!row && !role) return ElMessage.warning('请选择角色')
  if (role && !campusIds.length && !row?.roles.includes('LOGISTICS_ADMIN')) return ElMessage.warning('首次授予角色需要选择负责校区')
  busy.value = true
  try {
    if (row) {
      await request({ url: api + '/' + row.id + '/logistics', method: 'put',
        data: { logistics: !!role, campusIds: role ? campusIds : [] } })
    } else {
      await request({ url: api, method: 'post', data: { account: { username, displayName, password }, role, campusIds } })
    }
    open.value = false
    ElMessage.success('账号权限已保存')
    await load()
  } finally { busy.value = false }
}
async function disable(row: Account) {
  try { await ElMessageBox.confirm('停用后该账号所有角色将无法登录，确认停用 ' + row.username + '？', '停用账号') }
  catch { return }
  busy.value = true
  try {
    await request({ url: api + '/' + row.id + '/disable', method: 'put' })
    await load()
  } finally { busy.value = false }
}
</script>

<template>
  <el-card>
    <template #header>
      <el-button type="primary" :disabled="busy || !ready" @click="edit()">创建用户账号</el-button>
      <el-button :disabled="busy" @click="load">刷新</el-button>
    </template>
    <el-table :data="users" row-key="id">
      <el-table-column prop="username" label="登录账号" />
      <el-table-column prop="displayName" label="姓名" />
      <el-table-column label="角色"><template #default="{ row }">{{ row.roles.join('、') || '无角色' }}</template></el-table-column>
      <el-table-column label="有效校区"><template #default="{ row }">{{ row.roles.includes('SYS_ADMIN') ? '全部校区' : names(row.campusIds) }}</template></el-table-column>
      <el-table-column label="状态"><template #default="{ row }">{{ row.status === 'ENABLED' ? '启用' : '停用' }}</template></el-table-column>
      <el-table-column label="操作" width="190"><template #default="{ row }">
        <template v-if="row.status === 'ENABLED' && !row.roles.includes('SYS_ADMIN')">
          <el-button link type="primary" :disabled="busy || !ready" @click="edit(row)">角色与校区</el-button>
          <el-button v-if="row.roles.includes('LOGISTICS_ADMIN')" link type="danger" :disabled="busy" @click="disable(row)">停用账号</el-button>
        </template>
      </template></el-table-column>
    </el-table>
    <el-dialog v-model="open" :title="editing ? '角色与校区 · ' + editing.username : '创建用户账号'" width="min(500px, 94vw)" @closed="form.password = ''">
      <el-form label-position="top" :disabled="busy">
        <template v-if="!editing">
          <el-form-item label="登录账号" required><el-input v-model="form.username" maxlength="64" placeholder="请输入登录账号" /></el-form-item>
          <el-form-item label="姓名" required><el-input v-model="form.displayName" maxlength="100" /></el-form-item>
          <el-form-item label="初始密码" required><el-input v-model="form.password" type="password" autocomplete="new-password" show-password /></el-form-item>
        </template>
        <el-form-item label="后勤管理角色">
          <el-select v-model="form.role" :empty-values="[null, undefined]" placeholder="请选择角色">
            <el-option label="后勤管理员（LOGISTICS_ADMIN）" value="LOGISTICS_ADMIN" />
            <el-option v-if="editing" label="不授予或撤销后勤管理员，保留其他角色" value="" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="form.role" label="负责校区">
          <el-select v-model="form.campusIds" multiple placeholder="请选择负责校区">
            <el-option v-for="c in campuses" :key="c.id" :value="c.id" :label="c.name" />
          </el-select>
        </el-form-item>
        <el-alert v-if="editing && (!form.role || !form.campusIds.length)" type="warning" :closable="false"
          title="保存后将清除该账号的全部后勤校区授权。" />
      </el-form>
      <template #footer><el-button @click="open=false">取消</el-button><el-button type="primary" :loading="busy" @click="save">保存</el-button></template>
    </el-dialog>
  </el-card>
</template>
