export const roleNames: Record<string, string> = {
  REPORTER: '报修用户', WORKER: '维修人员', LOGISTICS_ADMIN: '后勤管理员', SYS_ADMIN: '系统管理员'
}

export const roleHints: Record<string, string> = {
  REPORTER: '提交报修时，请选择故障类别和具体地点。提交后可在「我的工单」查看进度。',
  WORKER: '可在「维修任务」查看分配给你的工单。技能或服务区域需要调整时，请联系系统管理员。',
  LOGISTICS_ADMIN: '可在「工单审核」和「调度中心」处理负责校区的工单。',
  SYS_ADMIN: '可在「系统管理」维护账号、校区、故障类别和维修人员档案。'
}
