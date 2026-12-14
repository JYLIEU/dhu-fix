import { createMemoryHistory, createRouter } from 'vue-router'
import { describe, expect, it } from 'vitest'
import type { NotificationItem } from '@/api/notification'
import { businessReturnPath, notificationOrderLocation, positiveQueryInteger } from '../m4Navigation'

const component = { render: () => null }
const router = createRouter({
  history: createMemoryHistory(),
  routes: [
    { path: '/notifications', name: 'notification-center', component },
    { path: '/admin/sla-events', name: 'sla-events', component, meta: { roles: ['SYS_ADMIN', 'LOGISTICS_ADMIN'] } },
    { path: '/admin/performance', name: 'performance-dashboard', component, meta: { roles: ['SYS_ADMIN'] } }
  ]
})

describe('M4 业务关联导航', () => {
  it('保留可访问来源筛选并拒绝外部地址、不支持的来源及角色无权访问的路由', () => {
    const sources = ['notification-center', 'sla-events']
    expect(businessReturnPath(router, '/notifications?type=URGE&page=2', ['REPORTER'], sources))
      .toBe('/notifications?type=URGE&page=2')
    expect(businessReturnPath(router, '/admin/sla-events?campusId=7', ['LOGISTICS_ADMIN'], sources))
      .toBe('/admin/sla-events?campusId=7')
    expect(businessReturnPath(router, '/admin/sla-events', ['REPORTER'], sources)).toBeUndefined()
    expect(businessReturnPath(router, '/admin/performance', ['SYS_ADMIN'], sources)).toBeUndefined()
    expect(businessReturnPath(router, '//external.example/notifications', ['SYS_ADMIN'], sources)).toBeUndefined()
  })

  it('消息只在事件键明确指向同一张工单时传入维修轮次', () => {
    const base: NotificationItem = {
      id: 10, receiverId: 2, orderId: 15, eventKey: 'sla:reassigned:15:3:7:ACCEPT_TIMEOUT',
      type: 'SLA_ALERT', content: '', read: true, readAt: null, createdAt: ''
    }
    expect(notificationOrderLocation(base, '/notifications?unreadOnly=1')).toEqual({
      name: 'quality-workbench',
      query: { orderId: 15, repairRound: 3, returnTo: '/notifications?unreadOnly=1' }
    })
    expect(notificationOrderLocation({ ...base, orderId: 13 }, '/notifications').query?.repairRound).toBeUndefined()
    expect(notificationOrderLocation({ ...base, orderId: null }, '/notifications')).toEqual({ name: 'notification-center' })
    expect(positiveQueryInteger(['15'])).toBeUndefined()
    expect(positiveQueryInteger('9007199254740992')).toBeUndefined()
  })

  it('返修通知携带验收轮次，来源保持消息筛选', () => {
    const item: NotificationItem = {
      id: 21, receiverId: 5, orderId: 31, eventKey: 'order:31:v5:REQUEST_REWORK',
      type: 'ORDER_PROGRESS', content: '工单 #31 第 1 轮验收未通过，原因：第 9 轮为备注内容',
      read: false, readAt: null, createdAt: ''
    }
    expect(notificationOrderLocation(item, '/notifications?type=ORDER_PROGRESS&page=1').query).toEqual({
      orderId: 31, repairRound: 1, returnTo: '/notifications?type=ORDER_PROGRESS&page=1'
    })
    expect(notificationOrderLocation({ ...item, content: '工单 #30 第 1 轮验收未通过' }, '/notifications').query?.repairRound)
      .toBeUndefined()
  })
})
