import { describe, expect, it } from 'vitest'
import { createSSRApp, defineComponent, h } from 'vue'
import { renderToString } from '@vue/server-renderer'
import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import ElementPlus, { ID_INJECTION_KEY, ZINDEX_INJECTION_KEY, ElContainer, ElAside, ElMenu, ElHeader, ElMain } from 'element-plus'
import { useAuthStore } from '../../stores/auth'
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
    app.component('ElSubMenu', defineComponent({ setup: (_, { slots }) => () =>
      h('section', [h('button', slots.title?.()), slots.default?.()]) }))
    for (const [name, component] of Object.entries({ ElContainer, ElAside, ElMenu, ElHeader, ElMain })) app.component(name, component)
  } else app.use(ElementPlus)
  // Element菜单本身渲染li而非a；仅此用例以框架替身暴露真实模板传入的index。
  if (exposeMenuTargets) app.component('ElMenuItem', defineComponent({ props: { index: String }, setup: (props, { slots }) => () => h('a', { href: props.index }, slots.default?.()) }))
  app.provide(ID_INJECTION_KEY, { prefix: 100, current: 0 })
  app.provide(ZINDEX_INJECTION_KEY, { current: 0 })
  const auth = useAuthStore(pinia)
  auth.currentUser = { userId: 26, username: 'trusted', displayName: '真实显示名', roles }
  auth.accessToken = 'test-memory'
  await router.push(path); await router.isReady()
  return renderToString(app)
}
describe('M1页面真实组件结构', () => {
  it('公共顶栏只保留真实用户名菜单，没有基础服务顶栏入口', async () => { const html = await render(App); expect(html).not.toContain('基础服务首页'); expect(html).toContain('trusted'); expect(html).not.toContain('账号安全与退出') })
  it('统一外壳左栏基础服务与四个业务菜单同级，且仅一个入口', async () => { const html = await render(AppShell, ['WORKER', 'LOGISTICS_ADMIN', 'SYS_ADMIN'], true); for (const title of ['维修任务', '物料目录', '领用与库存', '入库与流水']) expect(html).toContain(title); expect(html.match(/>基础服务</g)?.length).toBe(1); expect(html).not.toContain('href="/m1"'); expect(html).toContain('href="/account/profile"'); expect(html).toContain('href="/account/security"') })
  it('M1内部菜单不再包含独立图片上传，品牌统一', async () => { const html = await render(M1Layout, ['SYS_ADMIN']); expect(html).not.toContain('图片上传'); expect(html).not.toContain('DHU Fix'); expect(html).not.toMatch(/el-aside|el-header|el-menu/); expect(html).toContain('返回业务工作台') })
  it('进入M1后可返回原业务区域', async () => expect(await render(M1Layout, ['REPORTER'], false, '/account/profile?returnTo=%2Finventory%2Fmaterials')).toContain('href="/inventory/materials"'))
  it('非法返回地址不能跳出站内', async () => expect(await render(M1Layout, ['REPORTER'], false, '/account/profile?returnTo=https%3A%2F%2Fevil.example')).toContain('href="/m2/orders"'))
  it('登录具有注册入口和内存会话提示', async () => { const html = await render(LoginView); expect(html).toContain('登录账号'); expect(html).toContain('placeholder="请输入登录账号"'); expect(html).toContain('href="/register"'); expect(html).toContain('刷新或关闭页面后需要重新登录') })
  it('注册表单包含真实DTO字段和确认密码，无角色选择器', async () => { const html = await render(RegisterView); for (const label of ['登录账号', 'placeholder="请输入登录账号"', '显示名称', '确认密码', 'REPORTER']) expect(html).toContain(label); expect(html).not.toContain('SYS_ADMIN') })
  it('个人信息从当前Store显示，不暴露Token', async () => { const html = await render(ProfileView, ['WORKER']); expect(html).toContain('真实显示名'); expect(html).toContain('WORKER'); expect(html).not.toContain('test-memory') })
  it('上传空态不包含可公开访问URL，并说明私有边界', async () => { const html = await render(FileUploadView); expect(html).toContain('尚未选择图片'); expect(html).toContain('未绑定'); expect(html).toContain('accept="image/jpeg,image/png"'); expect(html).not.toContain('accessUrl') })
  it('普通用户菜单不出现系统管理', async () => { const html = await render(AppShell, ['REPORTER'], true); expect(html).toContain('个人信息'); expect(html).not.toContain('字典与人员目录') })
  it('管理员菜单提供系统管理入口', async () => expect(await render(AppShell, ['SYS_ADMIN'], true)).toContain('字典与人员目录'))
  it('账号安全提供现有接口操作与个人信息入口', async () => { const html = await render(AccountSecurityView); expect(html).toContain('修改密码并重新登录'); expect(html).toContain('href="/account/profile"') })
})
