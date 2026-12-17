<script setup lang="ts">
import { roleNames } from '../../utils/m1Roles'
import { roleSelection, roleUpdate } from './accountRoles'
import AccountStatusAction from './AccountStatusAction.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { request } from '../../api/http'
import { listWorkerBaseLocations, type WorkerBaseLocation, listLocationOptions, type DictionaryItem } from '../../api/system'

interface Account {
  id: number
  username: string
  displayName: string
  status: string
  hasProfile: boolean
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
const buildings = ref<WorkerBaseLocation[]>([])
async function selectRole(role: string) {
  if (role !== 'WORKER' || buildings.value.length) return
  const options: WorkerBaseLocation[] = []
  for (let page = 1; ; page++) {
    const result = await listWorkerBaseLocations({ page, size: 100 })
    options.push(...result.records)
    if (!result.records.length || page * 100 >= result.total) break
  }
  buildings.value = options
}
const form = reactive({
  roles: [] as string[], confirm: '', capacity: undefined as number | undefined, baseLocationId: undefined as number | undefined,
  username: '', password: '', displayName: '', role: '', campusIds: [] as number[] })
const logistics = computed(() => editing.value ? form.roles.includes('LOGISTICS_ADMIN') : form.role === 'LOGISTICS_ADMIN')
const needsProfile = computed(() => editing.value
  ? form.roles.includes('WORKER') && !editing.value.hasProfile
  : form.role === 'WORKER')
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
  Object.assign(form, { confirm: '', capacity: undefined, baseLocationId: undefined, username: row?.username ?? '', displayName: row?.displayName ?? '', password: '',
    role: '', ...roleSelection(row) })
  if (needsProfile.value) void selectRole('WORKER')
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
  if (!row && password !== form.confirm) return ElMessage.warning('两次密码不一致')
  if (needsProfile.value && !Number.isInteger(form.capacity)) return ElMessage.warning('请填写维修人员容量')
  if (logistics.value && !campusIds.length) return ElMessage.warning('请选择负责校区')
  busy.value = true
  try {
    if (row) {
      await request({ url: api + '/' + row.id + '/roles', method: 'put',
        data: roleUpdate(row, form) })
    } else {
      await request({ url: api, method: 'post', data: { account: { username, displayName, password }, role,
        campusIds: role === 'LOGISTICS_ADMIN' ? campusIds : [],
        ...(role === 'WORKER' ? { capacity: form.capacity, baseLocationId: form.baseLocationId ?? null } : {})
      } })
    }
    open.value = false
    ElMessage.success('账号信息已保存')
    await load()
  } finally { busy.value = false }
}
async function changeStatus(row: Account) {
  if (busy.value) return
  const enable = row.status === 'DISABLED'
  const action = enable ? '启用' : '停用'
  try { await ElMessageBox.confirm((enable ? '启用后可用原账号登录，确认启用？' : '停用后该账号会退出登录，所有身份暂时无法使用。') + ' 账号：' + row.username, action + '账号', { confirmButtonText: action, cancelButtonText: '取消' }) }
  catch { return }
  busy.value = true
  try {
    await request({ url: api + '/' + row.id + (enable ? '/enable' : '/disable'), method: 'put' })
    ElMessage.success(enable ? '账号已启用，可以重新登录' : '账号已停用，暂时无法登录')
    await load()
  } finally { busy.value = false }
}
</script>

<template>
  <el-card>
    <template #header>
      <el-button type="primary" :disabled="busy || !ready" @click="edit()">创建用户账号</el-button>
      <el-button type="primary" plain :disabled="busy" @click="load">刷新</el-button>
    </template>
    <p class="page-helper-text">停用后无法登录，重新启用可恢复登录。已注销账号不能恢复。系统管理员账号不能在这里停用或更改角色。</p>
    <el-table :data="users" row-key="id">
      <el-table-column prop="username" label="登录账号" />
      <el-table-column prop="displayName" label="姓名" />
      <el-table-column label="角色"><template #default="{ row }">{{ row.roles.map((role: string) => roleNames[role] ?? role).join('、') || '无角色' }}</template></el-table-column>
      <el-table-column label="有效校区"><template #default="{ row }">{{ row.roles.includes('SYS_ADMIN') ? '全部校区' : names(row.campusIds) }}</template></el-table-column>
      <el-table-column label="状态"><template #default="{ row }">{{ row.status === 'ENABLED' ? '正常' : row.status === 'DISABLED' ? '已停用' : row.status === 'CANCELLED' ? '已注销' : row.status }}</template></el-table-column>
      <el-table-column label="操作" width="240"><template #default="{ row }">
        <template v-if="row.status === 'ENABLED' && !row.roles.includes('SYS_ADMIN')">
          <el-button plain type="primary" :disabled="busy || !ready" @click="edit(row)">角色与校区</el-button>
        </template>
        <AccountStatusAction :status="row.status" :roles="row.roles" :busy="busy" @change="changeStatus(row)" />
      </template></el-table-column>
    </el-table>
    <el-dialog v-model="open" :title="editing ? '角色与校区 · ' + editing.username : '创建用户账号'" width="min(500px, 94vw)" @closed="form.password = form.confirm = ''">
      <el-form label-position="top" :disabled="busy">
        <p class="page-helper-text">报修用户提交报修，维修人员接单，后勤管理员负责校区内的审核和调度。{{ editing ? "可多选，取消勾选即撤销对应权限。变更后需重新登录。" : "创建时先选一种身份，之后可通过「角色与校区」添加其他身份。" }}</p>
        <template v-if="!editing">
          <el-form-item label="登录账号" required><el-input v-model="form.username" maxlength="64" placeholder="请输入登录账号" /></el-form-item>
          <el-form-item label="显示名称" required><el-input v-model="form.displayName" maxlength="100" /></el-form-item>
          <el-form-item label="初始密码" required><el-input v-model="form.password" type="password" autocomplete="new-password" show-password /></el-form-item>
          <el-form-item label="确认密码" required><el-input v-model="form.confirm" type="password" autocomplete="new-password" show-password /></el-form-item>
        </template>
        <template v-else>
          <el-form-item label="账号">{{ editing.displayName }}（{{ editing.username }}）</el-form-item>
          <el-form-item label="业务角色">
            <el-checkbox-group v-model="form.roles" @change="needsProfile && selectRole('WORKER')">
              <el-checkbox value="REPORTER">报修用户</el-checkbox>
              <el-checkbox value="WORKER">维修人员</el-checkbox>
              <el-checkbox value="LOGISTICS_ADMIN">后勤管理员</el-checkbox>
            </el-checkbox-group>
          </el-form-item>
        </template>
        <el-form-item v-if="!editing" label="账号身份" required>
          <el-select v-model="form.role" :empty-values="[null, undefined]" placeholder="请选择角色" @change="selectRole">
            <el-option v-if="!editing" label="维修人员" value="WORKER" />
            <el-option v-if="!editing" label="报修用户" value="REPORTER" />
            <el-option label="后勤管理员" value="LOGISTICS_ADMIN" />
          </el-select>
        </el-form-item>
        <p class="page-helper-text" v-if="editing?.roles.includes('WORKER') && !form.roles.includes('WORKER')">请先完成维修任务再撤销身份。撤销后保留档案并设为不在岗。</p>
        <p class="page-helper-text" v-else-if="editing?.hasProfile && form.roles.includes('WORKER')">将沿用已有维修档案。请在人员目录检查在岗状态、技能和服务区域。</p>
        <template v-if="needsProfile">
          <el-form-item label="接单容量" required>
            <el-input-number v-model="form.capacity" :min="0" :max="2147483647" :precision="0" />
          </el-form-item>
          <el-form-item label="基准楼栋">
            <el-select v-model="form.baseLocationId" clearable filterable placeholder="可选">
              <el-option v-for="b in buildings" :key="b.id" :value="b.id" :label="b.campusName + ' / ' + b.name" />
            </el-select>
          </el-form-item>
          <el-alert title="新档案默认不在岗，请前往字典与人员目录维护技能、熟练度和服务区域。" :closable="false" />
        </template>
        <el-form-item v-if="logistics" label="负责校区" required>
          <el-select v-model="form.campusIds" multiple placeholder="至少选择一个已启用的校区，可多选">
            <el-option v-for="c in campuses" :key="c.id" :value="c.id" :label="c.name" />
          </el-select>
        </el-form-item>
        <el-alert v-if="editing?.roles.includes('LOGISTICS_ADMIN') && !logistics" type="warning" :closable="false"
          title="保存后将清除该账号的全部后勤校区授权。" />
      </el-form>
      <template #footer><el-button type="primary" plain @click="open=false">取消</el-button><el-button type="primary" :loading="busy" @click="save">保存</el-button></template>
    </el-dialog>
  </el-card>
</template>
