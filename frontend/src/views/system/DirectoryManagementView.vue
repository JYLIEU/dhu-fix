<script setup lang="ts">
import { computed, h, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'
import { createDictionary, renameDictionary, listDictionary, listWorkers, setDictionaryStatus, updateWorker, listWorkerBaseLocations, changeWorkerBaseLocation, listWorkerSkills, addWorkerSkill, changeWorkerSkill, deleteWorkerSkill, listActiveSkillCategories, listWorkerAreas, previewWorkerArea, addWorkerArea, deleteWorkerArea, searchWorkerAccounts, createWorkerAccount, createWorkerProfile } from '../../api/system'
import type { DictionaryItem, DictionaryStatus, DictionaryType, WorkerDirectoryItem, WorkerBaseLocation, WorkerSkillItem, WorkerAreaItem, WorkerAccount } from '../../api/system'
import { useAuthStore } from '../../stores/auth'
import { useLocationParents } from '../../composables/useLocationParents'
import { loadLocationContext, locationSummary } from '../../utils/locationPresentation'

const auth = useAuthStore()
const canManage = computed(() => auth.currentUser?.roles.includes('SYS_ADMIN') ?? false)
const createWorkerAccountDialog = ref(false)
const workerAccountFormRef = ref<FormInstance>()
const workerAccountForm = reactive({ username: '', displayName: '', password: '', confirmPassword: '' })
const workerAccountRules: FormRules = {
  username: [{
    validator: (_rule, value, callback) => {
      const username = String(value ?? '').trim()
      callback(!username ? new Error('请输入登录账号')
          : username.length > 64 ? new Error('登录账号不能超过64个字符') : undefined)
    },
    trigger: 'blur'
  }],
  displayName: [{
    validator: (_rule, value, callback) => {
      const displayName = String(value ?? '').trim()
      callback(!displayName ? new Error('请输入显示名称')
          : displayName.length > 100 ? new Error('显示名称不能超过100个字符') : undefined)
    },
    trigger: 'blur'
  }],
  password: [{
    validator: (_rule, value, callback) => {
      const password = String(value ?? '')
      if (!password.trim()) return callback(new Error('请输入初始密码'))
      if (password.length < 8) return callback(new Error('密码至少需要8个字符'))
      if (new TextEncoder().encode(password).length > 72) {
        return callback(new Error('密码过长，请缩短至 72 字节以内，中文通常占 3 字节'))
      }
      callback()
    },
    trigger: 'blur'
  }],
  confirmPassword: [{
    validator: (_rule, value, callback) => {
      const confirmation = String(value ?? '')
      callback(!confirmation ? new Error('请再次输入密码')
          : confirmation !== workerAccountForm.password ? new Error('两次输入的密码不一致') : undefined)
    },
    trigger: 'blur'
  }]
}
const createWorkerDialog = ref(false)
const createUserId = ref<number | null>(null)
const createCapacity = ref<number | null>(null)
const createBaseId = ref<number | null>(null)
const accountOptions = ref<WorkerAccount[]>([])
const accountSearch = ref('')
const accountPage = ref(0)
const accountTotal = ref(0)
const accountLoading = ref(false)
let accountVersion = 0
async function findAccounts(keyword = '', append = false) {
  if (append && accountLoading.value) return
  const version = ++accountVersion
  const nextPage = append ? accountPage.value + 1 : 1
  accountSearch.value = keyword
  accountLoading.value = true
  if (!append) { accountOptions.value = []; accountPage.value = 0; accountTotal.value = 0 }
  try {
    const result = await searchWorkerAccounts({ page: nextPage, size: 100, keyword: keyword || undefined })
    if (version === accountVersion) { accountOptions.value = append ? [...accountOptions.value, ...result.records] : result.records; accountPage.value = nextPage; accountTotal.value = result.total }
  } catch { /* 公共HTTP提示，保留账号和容量输入。 */ }
  finally { if (version === accountVersion) accountLoading.value = false }
}
function openWorkerAccountCreation() {
  if (!canManage.value || saving.value) return
  Object.assign(workerAccountForm, { username: '', displayName: '', password: '', confirmPassword: '' })
  createWorkerAccountDialog.value = true
  workerAccountFormRef.value?.clearValidate()
}
function resetWorkerAccountForm() {
  Object.assign(workerAccountForm, { username: '', displayName: '', password: '', confirmPassword: '' })
  workerAccountFormRef.value?.clearValidate()
}
async function saveWorkerAccountCreation() {
  if (!canManage.value || saving.value) return
  const formRef = workerAccountFormRef.value
  if (!formRef) return

  // 在异步表单校验前锁定提交，避免快速双击造成重复账号请求。
  saving.value = true
  try {
    const valid = await formRef.validate().catch(() => false)
    if (!valid) return

    const username = workerAccountForm.username.trim()
    const displayName = workerAccountForm.displayName.trim()
    const password = workerAccountForm.password
    const userId = await createWorkerAccount({ username, password, displayName })
    createWorkerAccountDialog.value = false
    ElMessage.success(`维修人员账号已创建（账号编号：${userId}），请继续创建维修人员档案。`)
  } catch {
    // 创建失败时保留输入；用户名冲突等错误由公共HTTP层提示。
  } finally {
    saving.value = false
  }
}

function openWorkerCreation() {
  if (!canManage.value || saving.value) return
  createUserId.value = null; createCapacity.value = null; createBaseId.value = null
  createWorkerDialog.value = true
  void findAccounts(); void loadBaseLocations()
}
async function saveWorkerCreation() {
  if (!canManage.value || saving.value) return
  const userId = createUserId.value, capacity = createCapacity.value
  if (userId === null || !Number.isSafeInteger(userId) || userId <= 0 || capacity === null || !Number.isInteger(capacity) || capacity < 0 || capacity > 2147483647) {
    ElMessage.error('请选择未建档的维修人员账号，接单容量请填写 0 或正整数'); return
  }
  saving.value = true
  try {
    await createWorkerProfile({ userId, capacity, baseLocationId: createBaseId.value ?? null })
    createWorkerDialog.value = false; ElMessage.success('维修人员档案已创建，请设置技能和服务区域后再开启在岗')
    await load(true)
  } catch { /* 包含重复档案409，由公共HTTP明确提示；保留所有输入。 */ }
  finally { saving.value = false }
}
const areaWorker = ref<WorkerDirectoryItem | null>(null)
const areas = ref<WorkerAreaItem[]>([])
const areaLocationId = ref<number | null>(null)
const areasLoading = ref(false)
const areasLoaded = ref(false)
const areaOptions = ref<DictionaryItem[]>([])
const areaOptionsLoading = ref(false)
const areaOptionPage = ref(0)
const areaOptionTotal = ref(0)
const areaSearch = ref('')
let areaQueryVersion = 0
let areaOptionVersion = 0
function areaLevelName(level: number | null) { return level === 1 ? '校区' : level === 2 ? '楼栋' : level === 3 ? '报修地点' : '层级有误' }
async function reloadAreas(workerId: number): Promise<boolean> {
  const version = ++areaQueryVersion
  areasLoading.value = true
  try {
    const result = await listWorkerAreas(workerId)
    if (version !== areaQueryVersion || areaWorker.value?.workerId !== workerId) return false
    areas.value = result
    areasLoaded.value = true
    return true
  } catch { return false }
  finally { if (version === areaQueryVersion) areasLoading.value = false }
}
async function searchAreaLocations(keyword = '', append = false) {
  if (append && areaOptionsLoading.value) return
  const version = ++areaOptionVersion
  const nextPage = append ? areaOptionPage.value + 1 : 1
  areaSearch.value = keyword
  areaOptionsLoading.value = true
  if (!append) { areaOptions.value = []; areaOptionPage.value = 0; areaOptionTotal.value = 0 }
  try {
    const result = await listDictionary('locations', { page: nextPage, size: 100, status: 'ENABLED', keyword: keyword || undefined })
    if (version === areaOptionVersion) {
      areaOptions.value = append ? [...areaOptions.value, ...result.records] : result.records
      areaOptionPage.value = nextPage
      areaOptionTotal.value = result.total
    }
  } catch { /* 公共HTTP提示，不清除用户选择。 */ }
  finally { if (version === areaOptionVersion) areaOptionsLoading.value = false }
}
function openAreas(worker: WorkerDirectoryItem) {
  if (!canManage.value || saving.value) return
  areaWorker.value = worker
  areas.value = []
  areasLoaded.value = false
  areaLocationId.value = null
  void reloadAreas(worker.workerId)
  void searchAreaLocations()
}
async function saveArea() {
  if (!canManage.value || !areaWorker.value || saving.value || !areasLoaded.value) return
  const locationId = areaLocationId.value
  if (locationId === null || !Number.isSafeInteger(locationId) || locationId <= 0) { ElMessage.error('请选择有效服务位置'); return }
  const workerId = areaWorker.value.workerId
  saving.value = true
  try {
    const plan = await previewWorkerArea(workerId, locationId)
    if (plan.covered.length) {
      const action = plan.registered ? '已登记的' : '准备添加的'
      await ElMessageBox.confirm(h('div', [
        h('p', `${action}“${plan.name}”已包含以下地点，无需单独登记：`),
        h('ul', { style: { maxHeight: '32vh', overflow: 'auto', overflowWrap: 'anywhere' } },
          plan.covered.map(item => h('li', `${item.name}（${areaLevelName(item.level)}，编号 ${item.locationId}）`))),
        h('p', `确认后将保留“${plan.name}”，并移除以上重复登记。其他服务区域不变，是否继续？`)
      ]), '确认调整服务范围', { confirmButtonText: '确认调整', cancelButtonText: '取消', type: 'warning' })
    }
    if (areaWorker.value?.workerId !== workerId || areaLocationId.value !== locationId) return
    await addWorkerArea(workerId, locationId, plan.covered.map(item => item.locationId))
    ElMessage.success(plan.covered.length ? '服务范围已调整，重复登记已移除' : '服务区域已添加')
    areasLoaded.value = false
    if (await reloadAreas(workerId)) areaLocationId.value = null
  } catch { /* 写入失败保留选择；公共HTTP负责提示。 */ }
  finally { saving.value = false }
}
async function removeArea(area: WorkerAreaItem) {
  if (!canManage.value || !areaWorker.value || saving.value || !areasLoaded.value) return
  const workerId = areaWorker.value.workerId
  saving.value = true
  try {
    await deleteWorkerArea(workerId, area.locationId)
    ElMessage.success('服务区域已删除')
    areasLoaded.value = false
    await reloadAreas(workerId)
  } catch { /* 删除失败保留列表和输入。 */ }
  finally { saving.value = false }
}
const skillWorker = ref<WorkerDirectoryItem | null>(null)
const skills = ref<WorkerSkillItem[]>([])
const skillsLoading = ref(false)
const skillCategoryId = ref<number | null>(null)
const skillProficiency = ref<number | null>(0)
const skillEditCategory = ref<number | null>(null)
const skillCategories = ref<DictionaryItem[]>([])
const skillCategoryPage = ref(0)
const skillCategoryTotal = ref(0)
const skillCategoriesLoading = ref(false)
const skillsLoaded = ref(false)
let skillQueryVersion = 0
async function reloadSkills(workerId: number): Promise<boolean> {
  const version = ++skillQueryVersion
  skillsLoading.value = true
  try {
    const result = await listWorkerSkills(workerId)
    if (version !== skillQueryVersion || skillWorker.value?.workerId !== workerId) return false
    skills.value = result
    skillsLoaded.value = true
    return true
  } catch { return false }
  finally { if (version === skillQueryVersion) skillsLoading.value = false }
}
async function loadSkillCategories(append = false) {
  if (skillCategoriesLoading.value) return
  skillCategoriesLoading.value = true
  const next = append ? skillCategoryPage.value + 1 : 1
  try {
    const result = await listActiveSkillCategories(next)
    skillCategories.value = append ? [...skillCategories.value, ...result.records] : result.records
    skillCategoryPage.value = next
    skillCategoryTotal.value = result.total
  } catch { /* 公共HTTP提示；保留表单输入。 */ }
  finally { skillCategoriesLoading.value = false }
}
function openSkills(worker: WorkerDirectoryItem) {
  if (!canManage.value || saving.value) return
  skillWorker.value = worker
  skills.value = []
  skillsLoaded.value = false
  skillEditCategory.value = null
  skillCategoryId.value = null
  skillProficiency.value = 0
  void reloadSkills(worker.workerId)
  void loadSkillCategories()
}
function editSkill(skill: WorkerSkillItem) {
  skillEditCategory.value = skill.categoryId
  skillCategoryId.value = skill.categoryId
  skillProficiency.value = skill.proficiency
}
async function saveSkill() {
  if (!canManage.value || !skillWorker.value || saving.value || !skillsLoaded.value) return
  const categoryId = skillCategoryId.value
  const proficiency = skillProficiency.value
  if (!Number.isSafeInteger(categoryId) || categoryId === null || categoryId <= 0 || proficiency === null || !Number.isInteger(proficiency) || proficiency < 0 || proficiency > 100) {
    ElMessage.error('请选择有效类别，熟练度须为0到100的整数')
    return
  }
  const workerId = skillWorker.value.workerId
  saving.value = true
  try {
    if (skillEditCategory.value === null) await addWorkerSkill(workerId, categoryId, proficiency)
    else await changeWorkerSkill(workerId, skillEditCategory.value, proficiency)
    ElMessage.success('技能已保存')
    // 写入成功但重新查询失败时保留输入并阻止再次提交，避免重复添加。
    skillsLoaded.value = false
    if (await reloadSkills(workerId)) { skillEditCategory.value = null; skillCategoryId.value = null; skillProficiency.value = 0 }
  } catch { /* 写入失败保留输入；错误由公共HTTP提示。 */ }
  finally { saving.value = false }
}
async function removeSkill(skill: WorkerSkillItem) {
  if (!canManage.value || !skillWorker.value || saving.value || !skillsLoaded.value) return
  const workerId = skillWorker.value.workerId
  saving.value = true
  try {
    await deleteWorkerSkill(workerId, skill.categoryId)
    ElMessage.success('技能已删除')
    skillsLoaded.value = false
    if (await reloadSkills(workerId)) {
      if (skillEditCategory.value === skill.categoryId) { skillEditCategory.value = null; skillCategoryId.value = null; skillProficiency.value = 0 }
    }
  } catch { /* 删除失败保留列表和输入。 */ }
  finally { saving.value = false }
}
const baseEditing = ref<WorkerDirectoryItem | null>(null)
const baseLocationId = ref<number | null>(null)
const baseLocations = ref<WorkerBaseLocation[]>([])
const baseLoading = ref(false)
const basePage = ref(0)
const baseTotal = ref(0)
const baseKeyword = ref('')
let baseQueryVersion = 0

async function loadBaseLocations(keyword = '', append = false) {
  if (append && baseLoading.value) return
  const version = ++baseQueryVersion
  const nextPage = append ? basePage.value + 1 : 1
  baseKeyword.value = keyword
  baseLoading.value = true
  if (!append) { baseLocations.value = []; basePage.value = 0; baseTotal.value = 0 }
  try {
    const result = await listWorkerBaseLocations({ page: nextPage, size: 100, keyword: keyword || undefined })
    if (version === baseQueryVersion) {
      baseLocations.value = append ? [...baseLocations.value, ...result.records] : result.records
      basePage.value = nextPage
      baseTotal.value = result.total
    }
  } catch { /* 公共HTTP提示；不覆盖基准位置输入。 */ }
  finally { if (version === baseQueryVersion) baseLoading.value = false }
}
function editBaseLocation(worker: WorkerDirectoryItem) {
  if (!canManage.value || saving.value) return
  baseEditing.value = worker
  baseLocationId.value = worker.baseLocationId
  void loadBaseLocations()
}
async function saveBaseLocation() {
  if (!canManage.value || !baseEditing.value || saving.value) return
  const value = baseLocationId.value ?? null
  if (value !== null && (!Number.isSafeInteger(value) || value <= 0)) {
    ElMessage.error('请选择有效楼栋或清空基准位置')
    return
  }
  saving.value = true
  try {
    await changeWorkerBaseLocation(baseEditing.value.workerId, value)
    baseEditing.value = null
    ElMessage.success('基准位置已更新')
    await load()
  } catch { /* 保存失败保留选择，由后端复验最新位置状态。 */ }
  finally { saving.value = false }
}

const kind = ref<DictionaryType | 'workers'>('locations')
const keyword = ref('')
const status = ref<DictionaryStatus | ''>('')
const page = ref(1)
const total = ref(0)
const loading = ref(false)
const saving = ref(false)
const items = ref<DictionaryItem[]>([])
const locationContext = ref(new Map<number, DictionaryItem>())
const locationContextFailed = ref(false)
const workers = ref<WorkerDirectoryItem[]>([])
const editing = ref<WorkerDirectoryItem | null>(null)
const form = reactive({ onDuty: false, capacity: 0 })
const dictionaryDialog = ref(false)
const dictionaryId = ref<number | null>(null)
const dictionaryType = ref<DictionaryType>('locations')
const dictionaryFormRef = ref<FormInstance>()
const dictionaryForm = reactive({ name: '', level: 1, campusId: undefined as number | undefined, buildingId: undefined as number | undefined })
const locationParents = reactive(useLocationParents(dictionaryForm))
const dictionaryRules: FormRules = {
  name: [{ validator: (_rule, value, callback) => {
      const length = Array.from(String(value ?? '').trim()).length
      callback(length < 1 || length > 64 ? new Error('名称去除首尾空格后须为1至64个字符') : undefined)
    }, trigger: 'blur' }],
  campusId: [{ validator: (_rule, _value, callback) => {
      callback(dictionaryType.value === 'locations' && dictionaryId.value === null && dictionaryForm.level > 1 && !locationParents.validCampus
          ? new Error('请选择所属校区') : undefined)
    }, trigger: 'change' }],
  buildingId: [{ validator: (_rule, _value, callback) => {
      callback(dictionaryType.value === 'locations' && dictionaryId.value === null && dictionaryForm.level === 3 && !locationParents.validBuilding
          ? new Error('请选择所属校区下的楼栋') : undefined)
    }, trigger: 'change' }]
}
let queryVersion = 0

function openDictionary(item?: DictionaryItem, level = 1) {
  if (kind.value === 'workers') return
  dictionaryType.value = kind.value
  dictionaryId.value = item?.id ?? null
  dictionaryForm.name = item?.name ?? ''
  dictionaryForm.level = item?.level ?? level
  locationParents.reset()
  if (!item && dictionaryType.value === 'locations' && level > 1) void locationParents.loadCampuses()
  dictionaryFormRef.value?.clearValidate()
  dictionaryDialog.value = true
}
async function saveDictionary() {
  if (saving.value || !await dictionaryFormRef.value?.validate().catch(() => false)) return
  if (saving.value) return
  saving.value = true
  try {
    const name = dictionaryForm.name.trim()
    if (dictionaryId.value === null) {
      await createDictionary(dictionaryType.value, {
        name,
        ...(dictionaryType.value === 'locations' ? {
          level: dictionaryForm.level,
          ...(dictionaryForm.level > 1 ? { parentId: locationParents.parentId } : {})
        } : {})
      })
    } else await renameDictionary(dictionaryType.value, dictionaryId.value, name)
    dictionaryDialog.value = false
    ElMessage.success('名称已保存')
    await load()
  } catch { /* 公共HTTP层提示；失败保留表单，重名由后端统一判定。 */ }
  finally { saving.value = false }
}

async function load(reset = false) {
  if (reset) page.value = 1
  const version = ++queryVersion
  loading.value = true
  loadFailed.value = false
  const params = { page: page.value, size: 20, keyword: keyword.value || undefined, status: status.value || undefined }
  try {
    if (kind.value === 'workers') {
      const result = await listWorkers(params)
      if (version === queryVersion) { workers.value = result.records; total.value = result.total }
    } else {
      const result = await listDictionary(kind.value, params)
      if (version === queryVersion) {
        items.value = result.records; total.value = result.total
        locationContext.value = new Map(result.records.map(row => [row.id, row])); locationContextFailed.value = false
        if (kind.value === 'locations') {
          try { const context = await loadLocationContext(result.records); if (version === queryVersion) locationContext.value = context }
          catch { if (version === queryVersion) locationContextFailed.value = true }
        }
      }
    }
  } catch {
    if (version === queryVersion) { items.value = []; workers.value = []; total.value = 0; loadFailed.value = true }
  } finally { if (version === queryVersion) loading.value = false }
}
async function toggle(item: DictionaryItem) {
  if (kind.value === 'workers' || saving.value) return
  saving.value = true
  try {
    await setDictionaryStatus(kind.value, item.id, item.status === 'ENABLED' ? 'DISABLED' : 'ENABLED')
    ElMessage.success(item.status === 'ENABLED' ? '已停用，历史记录仍保留' : '已启用')
    await load()
  } catch { /* 公共 HTTP 层统一提示。 */ }
  finally { saving.value = false }
}
function edit(worker: WorkerDirectoryItem) {
  editing.value = worker
  form.onDuty = worker.onDuty
  form.capacity = worker.capacity
}
async function save() {
  if (!editing.value || saving.value) return
  saving.value = true
  try {
    await updateWorker(editing.value.workerId, form.onDuty, form.capacity)
    editing.value = null
    ElMessage.success('维修人员设置已更新')
    await load()
  } catch { /* 冲突时保留输入，由服务端判断最新负载。 */ }
  finally { saving.value = false }
}
const loadFailed = ref(false)
onMounted(() => load())
</script>

<template>
  <main class="directory-page">
    <el-card shadow="never">
      <el-alert v-if="loadFailed" title="目录加载失败，请点击查询重试。" type="error" :closable="false" class="load-error" />
      <el-tabs v-model="kind" @tab-change="load(true)">
        <el-tab-pane label="位置字典" name="locations" /><el-tab-pane label="故障类别" name="fault-types" /><el-tab-pane label="维修人员目录" name="workers" />
      </el-tabs>
    <p class="page-helper-text" v-if="kind === 'locations'">按校区、楼栋、报修地点依次添加。停用后，该位置及下属地点不能用于新报修或新增服务区域，历史记录仍保留。</p>
    <p class="page-helper-text" v-else-if="kind === 'fault-types'">名称不能与已有类别重名，包括停用项。停用后不能用于新报修或维护技能，历史报修和技能记录仍保留。</p>
    <p class="page-helper-text" v-else>已有维修人员账号可直接建档。接单前请确认账号已启用、人员在岗，并已设置技能和服务区域；接单量不能超过容量。</p>
      <el-alert v-if="kind === 'locations' && locationContextFailed" title="部分上级名称未能读取，请重新查询；原记录未修改。" type="warning" :closable="false" class="load-error" />
      <el-form inline @submit.prevent="load(true)">
        <el-form-item label="名称或登录账号"><el-input v-model="keyword" clearable /></el-form-item>
        <el-form-item label="状态">
          <el-select v-model="status" class="directory-select" clearable @change="load(true)">
            <el-option label="启用" value="ENABLED" /><el-option label="停用" value="DISABLED" />
          </el-select>
        </el-form-item>
        <el-button native-type="submit" type="primary" :loading="loading">查询</el-button>
        <template v-if="kind === 'locations'"><el-button type="primary" plain :disabled="saving" @click="openDictionary(undefined, 1)">创建校区</el-button><el-button type="primary" plain :disabled="saving" @click="openDictionary(undefined, 2)">创建楼栋</el-button><el-button type="primary" plain :disabled="saving" @click="openDictionary(undefined, 3)">创建报修地点</el-button></template>
        <el-button type="primary" plain v-if="kind === 'fault-types'" :disabled="saving" @click="openDictionary()">创建故障类别</el-button>
        <el-button type="primary" plain v-if="kind === 'workers' && canManage" :disabled="saving" @click="openWorkerAccountCreation">创建维修人员账号</el-button>
        <el-button type="primary" plain v-if="kind === 'workers' && canManage" :disabled="saving" @click="openWorkerCreation">创建维修人员档案</el-button>
      </el-form>
      <el-table v-if="kind !== 'workers'" v-loading="loading" :data="items" row-key="id">
        <template #empty><el-empty :description="loadFailed ? '加载失败，请重试' : '未找到记录，请调整查询条件或新增'" :image-size="64" /></template>
        <el-table-column prop="id" :label="kind === 'locations' ? '位置编号' : '故障类别编号'" min-width="110" />
        <el-table-column prop="name" label="名称" min-width="140" />
        <el-table-column v-if="kind === 'locations'" label="所属校区" min-width="130"><template #default="{ row }">{{ locationContextFailed && row.level !== 1 ? '未能读取' : locationSummary(row, locationContext).campus }}</template></el-table-column>
        <el-table-column v-if="kind === 'locations'" label="所属楼栋" min-width="130"><template #default="{ row }">{{ locationContextFailed && row.level === 3 ? '未能读取' : locationSummary(row, locationContext).building }}</template></el-table-column>
        <el-table-column v-if="kind === 'locations'" label="类型" min-width="160"><template #default="{ row }">{{ locationSummary(row, locationContext).kind }}<el-tag v-if="!locationContextFailed && locationSummary(row, locationContext).problem" type="warning" size="small">{{ locationSummary(row, locationContext).problem }}</el-tag></template></el-table-column>
        <el-table-column label="状态"><template #default="{ row }">{{ row.status === 'ENABLED' ? '启用' : '停用' }}</template></el-table-column>
        <el-table-column label="操作" width="200"><template #default="{ row }"><el-button type="primary" plain :disabled="saving || loading" @click="openDictionary(row)">改名</el-button><el-button type="primary" plain :disabled="saving || loading" @click="toggle(row)">{{ row.status === 'ENABLED' ? '停用' : '启用' }}</el-button></template></el-table-column>
      </el-table>
      <el-table v-else v-loading="loading" :data="workers" row-key="workerId">
        <template #empty><el-empty :description="loadFailed ? '加载失败，请重试' : '未找到档案，请调整查询条件或为已有账号建档'" :image-size="64" /></template>
        <el-table-column prop="workerId" label="档案编号" min-width="90" /><el-table-column prop="userId" label="账号编号" min-width="90" />
        <el-table-column prop="username" label="登录账号" min-width="140" /><el-table-column prop="displayName" label="姓名" min-width="120" />
        <el-table-column prop="baseLocationName" label="基准楼栋" min-width="120" />
        <el-table-column label="账号状态" min-width="90"><template #default="{ row }">{{ row.status === 'ENABLED' ? '启用' : '停用' }}</template></el-table-column>
        <el-table-column label="维修角色" min-width="90"><template #default="{ row }">{{ row.workerRole ? '有' : '无' }}</template></el-table-column>
        <el-table-column label="在岗" min-width="70"><template #default="{ row }">{{ row.onDuty ? '是' : '否' }}</template></el-table-column>
        <el-table-column prop="activeCount" label="已占用容量" min-width="90" /><el-table-column prop="capacity" label="容量" min-width="80" />
        <el-table-column label="操作" width="400"><template #default="{ row }"><el-button type="primary" plain :disabled="loading || saving" @click="edit(row)">维护</el-button><el-button type="primary" plain v-if="canManage" :disabled="loading || saving" @click="editBaseLocation(row)">基准位置</el-button><el-button type="primary" plain v-if="canManage" :disabled="loading || saving" @click="openSkills(row)">技能</el-button><el-button type="primary" plain v-if="canManage" :disabled="loading || saving" @click="openAreas(row)">服务区域</el-button></template></el-table-column>
      </el-table>
      <el-pagination v-model:current-page="page" :page-size="20" :total="total" layout="total, prev, pager, next" @current-change="load()" />
    </el-card>
    <el-dialog v-model="dictionaryDialog" :title="dictionaryId === null ? '创建字典项' : '字典项改名'" width="460px" :close-on-click-modal="!saving" :close-on-press-escape="!saving" :show-close="!saving">
      <el-form ref="dictionaryFormRef" :model="dictionaryForm" :rules="dictionaryRules" label-width="100px" @submit.prevent="saveDictionary">
        <template v-if="dictionaryType === 'locations' && dictionaryId === null">
          <el-form-item label="创建类型"><el-tag>{{ dictionaryForm.level === 1 ? '校区' : dictionaryForm.level === 2 ? '楼栋' : '具体报修地点' }}</el-tag></el-form-item>
          <el-form-item v-if="dictionaryForm.level > 1" label="所属校区" prop="campusId">
            <el-select v-model="dictionaryForm.campusId" filterable clearable :loading="locationParents.campusesLoading" :disabled="saving || locationParents.campusesLoading" placeholder="选择校区" @change="locationParents.changeCampus()">
              <el-option v-for="campus in locationParents.campuses" :key="campus.id" :value="campus.id" :label="campus.name" />
              <template #footer><el-button type="primary" plain v-if="locationParents.campusMore || locationParents.campusFailed" :loading="locationParents.campusesLoading" @click="locationParents.loadCampuses(locationParents.campusMore)">{{ locationParents.campusFailed ? '重试加载校区' : '加载更多校区' }}</el-button></template>
            </el-select>
          </el-form-item>
          <el-form-item v-if="dictionaryForm.level === 3" label="所属楼栋" prop="buildingId">
            <el-select v-model="dictionaryForm.buildingId" filterable clearable :loading="locationParents.buildingsLoading" :disabled="saving || !locationParents.validCampus || locationParents.buildingsLoading" placeholder="先选择校区，再选择楼栋">
              <el-option v-for="building in locationParents.buildings" :key="building.id" :value="building.id" :label="building.name" />
              <template #footer><el-button type="primary" plain v-if="locationParents.buildingMore || locationParents.buildingFailed" :loading="locationParents.buildingsLoading" @click="locationParents.loadBuildings(locationParents.buildingMore)">{{ locationParents.buildingFailed ? '重试加载楼栋' : '加载更多楼栋' }}</el-button></template>
            </el-select>
          </el-form-item>
          <el-alert v-if="locationParents.campusFailed || locationParents.buildingFailed" title="位置选项读取失败，请在选择框中重试。" type="error" :closable="false" />
        </template>
        <el-form-item :label="dictionaryType !== 'locations' || dictionaryId !== null ? '名称' : dictionaryForm.level === 1 ? '校区名称' : dictionaryForm.level === 2 ? '楼栋名称' : '地点名称'" prop="name"><el-input v-model="dictionaryForm.name" :disabled="saving" /></el-form-item>
        <p class="page-helper-text" v-if="dictionaryId !== null">只修改名称，原有归属、启停状态和历史记录都会保留。</p>
      </el-form>
      <template #footer><el-button type="primary" plain :disabled="saving" @click="dictionaryDialog = false">取消</el-button><el-button type="primary" :loading="saving" @click="saveDictionary">保存</el-button></template>
    </el-dialog>
    <el-dialog :model-value="!!editing" title="人员在岗与容量" width="420px" :close-on-click-modal="!saving" :show-close="!saving" @close="editing = null">
      <el-form label-width="90px">
        <el-form-item label="在岗"><el-switch v-model="form.onDuty" :disabled="saving" /></el-form-item>
        <el-form-item label="容量"><el-input-number v-model="form.capacity" :min="editing?.activeCount ?? 0" :precision="0" :disabled="saving" /></el-form-item>
        <p class="page-helper-text">开启在岗后可参与接单。容量是同时处理的工单上限，不能低于当前已接单数量（{{ editing?.activeCount }} 单）。</p>
      </el-form>
      <template #footer><el-button type="primary" plain :disabled="saving" @click="editing = null">取消</el-button><el-button type="primary" :loading="saving" @click="save">保存</el-button></template>
    </el-dialog>
    <el-dialog :model-value="!!baseEditing" title="维修人员基准位置" width="520px" :close-on-click-modal="!saving" :close-on-press-escape="!saving" :show-close="!saving" @close="baseEditing = null">
      <p>当前基准楼栋：{{ baseEditing?.baseLocationName ?? '未设置' }}<span v-if="baseEditing?.baseLocationId">（编号 {{ baseEditing.baseLocationId }}）</span></p>
      <el-form label-width="90px" @submit.prevent="saveBaseLocation">
        <el-form-item label="基准楼栋">
          <el-select v-model="baseLocationId" clearable filterable remote :remote-method="loadBaseLocations" :loading="baseLoading" :disabled="saving" placeholder="搜索有效楼栋或校区，可清空" style="width: 100%" @clear="baseLocationId = null">
            <el-option v-for="item in baseLocations" :key="item.id" :value="item.id" :label="`${item.campusName} / ${item.name}（${item.id}）`" />
            <template #footer><el-button type="primary" plain v-if="baseLocations.length < baseTotal" :loading="baseLoading" :disabled="saving" @click="loadBaseLocations(baseKeyword, true)">加载更多楼栋</el-button></template>
          </el-select>
        </el-form-item>
        <p class="page-helper-text">常驻楼栋和所属校区都需启用，清空后保存可取消设置。接单范围请在「服务区域」中设置。</p>
      </el-form>
      <template #footer><el-button type="primary" plain :disabled="saving" @click="baseEditing = null">取消</el-button><el-button type="primary" :loading="saving" @click="saveBaseLocation">保存</el-button></template>
    </el-dialog>
    <el-dialog :model-value="!!skillWorker" title="维修人员技能维护" width="680px" :close-on-click-modal="!saving" :close-on-press-escape="!saving" :show-close="!saving" @close="skillWorker = null">
      <p>{{ skillWorker?.displayName }}（档案编号 {{ skillWorker?.workerId }}）</p>
      <el-button type="primary" plain :disabled="saving || skillsLoading" @click="skillWorker && reloadSkills(skillWorker.workerId)">重新查询技能</el-button>
      <el-table v-loading="skillsLoading" :data="skills" row-key="categoryId">
        <template #empty><el-empty description="暂无技能记录" :image-size="64" /></template>
        <el-table-column label="技能类别"><template #default="{ row }">{{ row.categoryName ?? `未知类别（${row.categoryId}）` }}{{ row.categoryStatus === 'ENABLED' ? '' : '（已停用或缺失）' }}</template></el-table-column>
        <el-table-column prop="proficiency" label="熟练度" />
        <el-table-column label="操作" width="170"><template #default="{ row }"><el-button type="primary" plain :disabled="saving || !skillsLoaded || row.categoryStatus !== 'ENABLED'" @click="editSkill(row)">修改</el-button><el-popconfirm title="确定删除这项技能？" @confirm="removeSkill(row)"><template #reference><el-button type="danger" :disabled="saving || !skillsLoaded || row.categoryStatus !== 'ENABLED'">删除</el-button></template></el-popconfirm></template></el-table-column>
      </el-table>
      <el-form label-width="100px" @submit.prevent="saveSkill">
        <h3>{{ skillEditCategory === null ? '添加技能' : '修改熟练度' }}</h3>
        <el-form-item label="技能类别">
          <el-select v-model="skillCategoryId" filterable clearable :disabled="saving || skillEditCategory !== null" :loading="skillCategoriesLoading" placeholder="选择启用类别" style="width:100%">
            <el-option v-for="item in skillCategories" :key="item.id" :label="item.name" :value="item.id" />
            <template #footer><el-button type="primary" plain v-if="skillCategories.length < skillCategoryTotal" :loading="skillCategoriesLoading" @click="loadSkillCategories(true)">加载更多类别</el-button></template>
          </el-select>
        </el-form-item>
        <el-form-item label="熟练度"><el-input-number v-model="skillProficiency" :min="0" :max="100" :precision="0" :disabled="saving" /></el-form-item>
        <el-button type="primary" plain v-if="skillEditCategory !== null" :disabled="saving" @click="skillEditCategory = null; skillCategoryId = null; skillProficiency = 0">取消修改</el-button>
        <el-button type="primary" :loading="saving" :disabled="!skillsLoaded || skillsLoading" @click="saveSkill">保存技能</el-button>
      </el-form>
      <p class="page-helper-text">按故障类别登记技能，熟练度为 0～100 分，0 分也算已登记。类别停用后只能查看，不能增删或修改相关技能。</p>
    </el-dialog>
    <el-dialog :model-value="!!areaWorker" title="维修人员服务区域" width="720px" :close-on-click-modal="!saving" :close-on-press-escape="!saving" :show-close="!saving" @close="areaWorker = null">
      <p>{{ areaWorker?.displayName }}（档案编号 {{ areaWorker?.workerId }}）</p>
      <el-button type="primary" plain :disabled="saving || areasLoading" @click="areaWorker && reloadAreas(areaWorker.workerId)">重新查询区域</el-button>
      <el-table v-loading="areasLoading" :data="areas" row-key="locationId">
        <template #empty><el-empty description="暂无服务区域" :image-size="64" /></template>
        <el-table-column prop="locationId" label="位置编号" />
        <el-table-column label="区域"><template #default="{ row }">{{ row.name ?? '位置缺失' }}</template></el-table-column>
        <el-table-column label="层级"><template #default="{ row }">{{ areaLevelName(row.level) }}</template></el-table-column>
        <el-table-column label="有效性"><template #default="{ row }">{{ row.valid ? '有效' : '请检查位置及上级是否完整、启用' }}</template></el-table-column>
        <el-table-column label="操作"><template #default="{ row }"><el-popconfirm title="确定删除此服务区域？" @confirm="removeArea(row)"><template #reference><el-button type="danger" :disabled="saving || !areasLoaded || !row.valid">删除</el-button></template></el-popconfirm></template></el-table-column>
      </el-table>
      <el-form label-width="90px" @submit.prevent="saveArea">
        <el-form-item label="服务位置">
          <el-select v-model="areaLocationId" filterable remote clearable :remote-method="searchAreaLocations" :loading="areaOptionsLoading" :disabled="saving" style="width:100%" placeholder="输入校区、楼栋或报修地点名称">
            <el-option v-for="item in areaOptions" :key="item.id" :value="item.id" :label="`${areaLevelName(item.level)} / ${item.name}（编号 ${item.id}，上级编号 ${item.parentId ?? '无'}）`" />
            <template #footer><el-button type="primary" plain v-if="areaOptions.length < areaOptionTotal" :loading="areaOptionsLoading" @click="searchAreaLocations(areaSearch, true)">加载更多位置</el-button></template>
          </el-select>
        </el-form-item>
        <el-button type="primary" :loading="saving" :disabled="!areasLoaded || areasLoading" @click="saveArea">添加区域</el-button>
      </el-form>
      <p class="page-helper-text">校区包含下属楼栋和报修地点，楼栋包含楼内报修地点，具体地点只包含该处。已覆盖的地点无需重复添加。整理旧记录时，重新选择上级区域，点击「添加区域」并确认清单。</p>
      <p class="page-helper-text">位置或上级已停用、缺失或层级有误时，只能查看，不能新增或删除。请先检查位置字典。</p>
    </el-dialog>
    <el-dialog v-model="createWorkerAccountDialog" title="创建维修人员账号" width="520px" :close-on-click-modal="!saving" :close-on-press-escape="!saving" :show-close="!saving" @closed="resetWorkerAccountForm">
      <el-alert
          title="新账号可以登录，但还不能接单。创建后请继续为该账号建立维修人员档案。"
          type="info"
          :closable="false"
          class="load-error"
      />
      <el-form
          ref="workerAccountFormRef"
          :model="workerAccountForm"
          :rules="workerAccountRules"
          label-width="100px"
          @submit.prevent="saveWorkerAccountCreation"
      >
        <el-form-item label="登录账号" prop="username">
          <el-input v-model="workerAccountForm.username" maxlength="64" show-word-limit :disabled="saving" autocomplete="off" placeholder="请输入登录账号" />
        </el-form-item>
        <el-form-item label="显示名称" prop="displayName">
          <el-input v-model="workerAccountForm.displayName" maxlength="100" show-word-limit :disabled="saving" placeholder="请输入维修人员姓名" />
        </el-form-item>
        <el-form-item label="初始密码" prop="password">
          <el-input v-model="workerAccountForm.password" type="password" show-password maxlength="72" :disabled="saving" autocomplete="new-password" placeholder="至少8个字符，最多 72 字节" />
        </el-form-item>
        <el-form-item label="确认密码" prop="confirmPassword">
          <el-input v-model="workerAccountForm.confirmPassword" type="password" show-password maxlength="72" :disabled="saving" autocomplete="new-password" placeholder="请再次输入初始密码" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button type="primary" plain :disabled="saving" @click="createWorkerAccountDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveWorkerAccountCreation">创建账号</el-button>
      </template>
    </el-dialog>
    <el-dialog v-model="createWorkerDialog" title="创建维修人员档案" width="560px" :close-on-click-modal="!saving" :close-on-press-escape="!saving" :show-close="!saving">
      <el-form label-width="100px" @submit.prevent="saveWorkerCreation">
        <el-form-item label="已有账号" required>
          <el-select v-model="createUserId" remote filterable clearable :remote-method="findAccounts" :loading="accountLoading" :disabled="saving" placeholder="搜索已启用、未建档的维修人员账号" style="width:100%">
            <el-option v-for="item in accountOptions" :key="item.userId" :value="item.userId" :label="`${item.username} / ${item.displayName}（${item.userId}）`" />
            <template #footer><el-button type="primary" plain v-if="accountOptions.length < accountTotal" :loading="accountLoading" @click="findAccounts(accountSearch, true)">加载更多账号</el-button></template>
          </el-select>
        </el-form-item>
        <el-form-item label="容量" required><el-input-number v-model="createCapacity" :min="0" :max="2147483647" :precision="0" :disabled="saving" placeholder="必须显式填写" /></el-form-item>
        <el-form-item label="基准楼栋"><el-select v-model="createBaseId" remote filterable clearable :remote-method="loadBaseLocations" :loading="baseLoading" :disabled="saving" placeholder="可为空" style="width:100%"><el-option v-for="item in baseLocations" :key="item.id" :value="item.id" :label="`${item.campusName} / ${item.name}（${item.id}）`" /><template #footer><el-button type="primary" plain v-if="baseLocations.length < baseTotal" :loading="baseLoading" @click="loadBaseLocations(baseKeyword, true)">加载更多楼栋</el-button></template></el-select></el-form-item>
      </el-form>
      <p class="page-helper-text">新档案默认不在岗。请先登记技能和服务区域，再开启在岗。</p>
      <template #footer><el-button type="primary" plain :disabled="saving" @click="createWorkerDialog = false">取消</el-button><el-button type="primary" :loading="saving" @click="saveWorkerCreation">确认创建</el-button></template>
    </el-dialog>
  </main>
</template>

<style scoped>
.directory-page { min-width: 0; }
.load-error { margin-bottom: 16px; }
.directory-select { width: 160px; }
.el-pagination { margin-top: 16px; justify-content: flex-end; }
.directory-page :deep(.el-form--inline) { display: flex; flex-wrap: wrap; gap: 12px; align-items: baseline; }
.directory-page :deep(.el-form--inline .el-form-item) { margin: 0 0 16px; }
.directory-page :deep(.el-table__cell) { overflow-wrap: anywhere; }
.directory-page :deep(.el-table) { width: 100%; }
.directory-page :deep(.el-dialog) { max-width: calc(100vw - 32px); }
</style>
