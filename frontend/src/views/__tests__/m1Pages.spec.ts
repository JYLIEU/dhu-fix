import { roleSelection, roleUpdate } from '../system/accountRoles'
import securitySource from '../auth/AccountSecurityView.vue?raw'
import { describe, expect, it } from 'vitest'
import { createSSRApp, defineComponent, h } from 'vue'
import { renderToString } from '@vue/server-renderer'
import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import ElementPlus, { ID_INJECTION_KEY, ZINDEX_INJECTION_KEY, ElContainer, ElAside, ElMenu, ElMenuItemGroup, ElHeader, ElMain } from 'element-plus'
import { useAuthStore } from '../../stores/auth'
import AccountStatusAction from '../system/AccountStatusAction.vue'
import DirectoryManagementView from '../system/DirectoryManagementView.vue'
import LoginView from '../auth/LoginView.vue'
import RegisterView from '../auth/RegisterView.vue'
import ProfileView from '../auth/ProfileView.vue'
import FileUploadView from '../files/FileUploadView.vue'
import M1Layout from '../../layouts/M1Layout.vue'
import AccountSecurityView from '../auth/AccountSecurityView.vue'
import AppShell from '../../layouts/AppShell.vue'
import App from '../../App.vue'

// 使用现有Vue SSR依赖验证真实组件渲染；不将其当作浏览器交互测试。
async function render(component: object, roles = ['REPORTER'], exposeMenuTargets = false, path = '/account/profile') {
  const app = createSSRApp(component), pinia = createPinia()
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/:pathMatch(.*)*', component: { render: () => null }, meta: { title: '测试页面' } }] })
  app.use(pinia).use(router)
  if (exposeMenuTargets) {
    for (const [name, component] of Object.entries({ ElContainer, ElAside, ElMenu, ElMenuItemGroup, ElHeader, ElMain })) app.component(name, component)
  } else app.use(ElementPlus)
  // Element菜单本身渲染li而非a；仅此用例以框架替身暴露真实模板传入的index。
  if (exposeMenuTargets) app.component('ElMenuItem', defineComponent({ props: { index: String }, setup: (props, { slots }) => () => h('a', { href: props.index }, slots.default?.()) }))
  if (exposeMenuTargets) app.component('ElSubMenu', defineComponent({ props: { index: String }, setup: (_, { slots }) => () => h('div', { class: 'el-sub-menu' }, [slots.title?.(), slots.default?.()]) }))
  app.provide(ID_INJECTION_KEY, { prefix: 100, current: 0 })
  app.provide(ZINDEX_INJECTION_KEY, { current: 0 })
  const auth = useAuthStore(pinia)
  auth.currentUser = { userId: 26, username: 'trusted', displayName: '真实显示名', roles }
  auth.accessToken = 'test-memory'
  await router.push(path); await router.isReady()
  return renderToString(app)
}
describe('M1页面真实组件结构', () => {
  it.each(['REPORTER', 'WORKER', 'LOGISTICS_ADMIN', 'SYS_ADMIN'])('共享标题栏仅展示标题 %s', async role => {
    const html = await render(AppShell, [role])
    expect(html).toContain('测试页面')
    expect(html).not.toMatch(/真实显示名|trusted|退出登录|REPORTER|WORKER|LOGISTICS_ADMIN|SYS_ADMIN/)
  })
  it('公共顶栏只保留真实用户名菜单，没有基础服务顶栏入口', async () => { const html = await render(App); expect(html).not.toContain('基础服务首页'); expect(html).toContain('trusted'); expect(html).not.toContain('账号安全与退出') })
  it('左侧保留业务菜单，M1 仅提供两个直接入口', async () => {
    const html = await render(AppShell, ['WORKER', 'LOGISTICS_ADMIN', 'SYS_ADMIN'], true)
    for (const title of ['维修工作', '工单中心', '物料管理']) expect(html).toContain(title)
    expect(html).toContain('href="/account/profile"')
    expect(html).toContain('href="/admin/system/users"')
    expect(html).not.toMatch(/个人信息|账号安全|账号与角色|字典与人员目录|account\/security|system\/directory/)
  })
  it.each([
    ['/account/profile', '个人账户', '个人信息', '账号安全'],
    ['/account/security', '个人账户', '账号安全', '个人信息'],
    ['/admin/system/users', '系统管理', '账号与角色', '字典与人员目录'],
    ['/admin/system/directory', '系统管理', '字典与人员目录', '账号与角色']
  ])('直达 %s 左侧选中一级入口，右侧仅显示对应按钮', async (path, section, selected, other) => {
    const shell = await render(AppShell, ['SYS_ADMIN'], false, path)
    expect(shell.replace(/<!--.*?-->/g, "")).toMatch(new RegExp('<li[^>]*is-active[^>]*>\\s*' + section))
    expect(shell).not.toMatch(/个人信息|账号安全|账号与角色|字典与人员目录/)
    const html = await render(M1Layout, ['SYS_ADMIN'], false, path)
    expect(html).not.toMatch(/个人账户|系统管理/)
    expect(html).not.toMatch(section === '个人账户' ? /账号与角色|字典与人员目录/ : /个人信息|账号安全/)
    expect(html).toContain(other)
    expect(html.match(/aria-current="page"/g)).toHaveLength(1)
    expect(html.split('aria-current="page"')[1].split('</button>')[0]).toContain(selected)
    expect(html).not.toContain('返回业务工作台')
  })
  it('M1内部菜单不再包含独立图片上传，品牌统一', async () => { const html = await render(M1Layout, ['SYS_ADMIN']); expect(html).not.toContain('图片上传'); expect(html).not.toContain('DHU Fix'); expect(html).not.toMatch(/el-aside|el-header|el-menu/); expect(html).not.toContain('返回业务工作台') })
  it('携带业务来源也不显示回跳链接', async () => expect(await render(M1Layout, ['REPORTER'], false, '/account/profile?returnTo=%2Finventory%2Fmaterials')).not.toContain('href="/inventory/materials"'))
  it('非法返回地址不能跳出站内', async () => expect(await render(M1Layout, ['REPORTER'], false, '/account/profile?returnTo=https%3A%2F%2Fevil.example')).not.toContain('evil.example'))
  it('登录具有注册入口和内存会话提示', async () => { const html = await render(LoginView); expect(html).toContain('登录账号'); expect(html).toContain('placeholder="请输入登录账号"'); expect(html).toContain('href="/register"'); expect(html).toContain('刷新或关闭页面后需要重新登录') })
  it('注册表单包含真实DTO字段和确认密码，无角色选择器', async () => { const html = await render(RegisterView); for (const label of ['登录账号', 'placeholder="请输入登录账号"', '显示名称', '确认密码']) expect(html).toContain(label); expect(html).not.toMatch(/普通注册仅授予|REPORTER|SYS_ADMIN/) })
  it('个人信息从当前Store显示，不暴露Token', async () => { const html = await render(ProfileView, ['WORKER']); expect(html).toContain('真实显示名'); expect(html).toContain('维修人员'); expect(html).not.toContain('test-memory') })
  it('上传空态不包含可公开访问URL，并说明私有边界', async () => { const html = await render(FileUploadView); expect(html).toContain('尚未选择图片'); expect(html).toContain('未绑定'); expect(html).toContain('accept="image/jpeg,image/png"'); expect(html).not.toContain('accessUrl') })
  it.each(['REPORTER', 'WORKER'])('%s 只提供个人账户', async role => {
    const shell = await render(AppShell, [role])
    expect(shell).toContain('个人账户')
    expect(shell).not.toMatch(/系统管理|个人信息|账号安全|账号与角色|字典与人员目录|el-sub-menu/)
    const html = await render(M1Layout, [role])
    expect(html).toContain('个人信息')
    expect(html).toContain('账号安全')
    expect(html).not.toMatch(/个人账户|系统管理|账号与角色|字典与人员目录/)
  })
  it('后勤管理员可见服务时限管理与个人账户，账户页仅显示个人信息与账号安全', async () => {
    const shell = await render(AppShell, ['LOGISTICS_ADMIN'])
    expect(shell).toContain('个人账户')
    expect(shell).toContain('服务时限管理')
    expect(shell).not.toMatch(/系统管理|个人信息|账号安全|账号与角色|字典与人员目录|el-sub-menu/)
    const html = await render(M1Layout, ['LOGISTICS_ADMIN'])
    expect(html).toContain('个人信息')
    expect(html).toContain('账号安全')
    expect(html).not.toMatch(/个人账户|系统管理|账号与角色|字典与人员目录/)
  })
  it('管理员菜单提供系统管理入口', async () => expect(await render(AppShell, ['SYS_ADMIN'])).toContain('系统管理'))
  it.each(['REPORTER','WORKER','LOGISTICS_ADMIN','SYS_ADMIN'])('%s 账户页面无重复导航', async role => {
    const html = await render(AccountSecurityView, [role])
    expect(html).toContain('修改密码并重新登录')
    expect(html).toContain('security-actions')
    expect(html).toContain('退出登录')
    expect(html).not.toContain('查看个人信息')
    expect(await render(ProfileView, [role])).not.toContain('/account/security')
    expect(await render(ProfileView, [role])).not.toMatch(/>账号安全<\//)
    expect(html).toContain('修改密码后需重新登录；暂时离开可直接退出登录。')
    expect(html).not.toContain('真实显示名')
    expect(html).not.toContain('请先处理完所有未结束的报修')
    expect(html.match(/el-card__header/g)).toHaveLength(1)
  })
})

it.each(['REPORTER', 'WORKER', 'LOGISTICS_ADMIN', 'SYS_ADMIN', 'REPORTER,WORKER'])('自主注销仅向纯报修账号展示 %s', async roles => {
  const html = await render(AccountSecurityView, roles.split(','))
  expect(html.includes('注销账号')).toBe(roles === 'REPORTER')
  expect(html).not.toContain('Access Token失效')
})
it('目录卡片不重复页面标题', async () => {
  expect(await render(DirectoryManagementView, ['SYS_ADMIN'])).not.toContain('基础字典与维修人员目录')
})
it.each(['ENABLED', 'DISABLED', 'CANCELLED'])('状态操作 %s', async status => {
  for (const role of ['SYS_ADMIN', 'REPORTER', 'WORKER', 'LOGISTICS_ADMIN']) {
    const html = await render(defineComponent(() => () => h(AccountStatusAction, { status, roles: [role], busy: false })))
    expect(html.includes('停用账号')).toBe(role !== 'SYS_ADMIN' && status === 'ENABLED')
    expect(html.includes('启用账号')).toBe(role !== 'SYS_ADMIN' && status === 'DISABLED')
  }
})

it('账号安全操作间距统一为 10px', () => {
  expect(securitySource).toMatch(/\.security-actions\s*\{[^}]*flex-wrap: wrap;[^}]*gap: 10px;/)
})

it('角色弹窗复制全部选中项，切换维修身份保留原校区及保存前快照', () => {
  const row = { roles: ['REPORTER', 'LOGISTICS_ADMIN'], campusIds: [1, 8], hasProfile: false }
  const form = roleSelection(row)
  expect(form.roles).toEqual(row.roles)
  form.roles.push('WORKER')
  const change = roleUpdate(row, { ...form, capacity: 4 })
  expect(change.roles).toEqual(['REPORTER', 'LOGISTICS_ADMIN', 'WORKER'])
  expect(change.previousRoles).toEqual(['REPORTER', 'LOGISTICS_ADMIN'])
  expect(change.campusIds).toEqual([1, 8])
  expect(change.capacity).toBe(4)
  form.roles.splice(1, 1)
  const revoke = roleUpdate({ ...row, hasProfile: true }, form)
  expect(revoke.campusIds).toEqual([])
  expect(revoke.previousCampusIds).toEqual([1, 8])
  expect(revoke).not.toHaveProperty('capacity')
})

it.each([
  ['REPORTER', '报修用户'], ['WORKER', '维修人员'],
  ['LOGISTICS_ADMIN', '后勤管理员'], ['SYS_ADMIN', '系统管理员']
])('%s 个人信息保留账号与中文角色，不展示业务操作说明', async (role, label) => {
  const profile = await render(ProfileView, [role])
  for (const text of [label, '账号编号', '登录账号', '显示名称', '重新查询']) expect(profile).toContain(text)
  expect(profile).not.toMatch(/提交报修时|分配给你的工单|负责校区的工单|维护账号/)
  const tabs = await render(M1Layout, [role])
  expect(tabs).not.toContain('返回业务工作台')
  expect(tabs).toContain('账号安全')
})

it('注销仅在弹窗明确确认时提交，并保留当前密码校验', () => {
  expect(securitySource).toContain('title="确认注销账号"')
  expect(securitySource).toContain('请先处理完所有未结束的报修！注销后将无法登录，历史报修记录和评价仍会保留。')
  expect(securitySource).toContain('@click="closeCancellation">暂不注销')
  expect(securitySource).toContain('@click="confirmCancellation">确认注销')
  expect(securitySource).toContain('auth.cancelAccount(currentPassword.value)')
  expect(securitySource).not.toContain('danger-zone')
})
