interface RoleSnapshot {
  roles: string[]
  campusIds: number[]
  hasProfile: boolean
}

export function roleSelection(row?: RoleSnapshot) {
  return { roles: [...(row?.roles ?? [])], campusIds: [...(row?.campusIds ?? [])] }
}

export function roleUpdate(row: RoleSnapshot, form: {
  roles: string[]
  campusIds: number[]
  capacity?: number
  baseLocationId?: number
}) {
  return {
    roles: form.roles,
    campusIds: form.roles.includes('LOGISTICS_ADMIN') ? form.campusIds : [],
    previousRoles: row.roles,
    previousCampusIds: row.campusIds,
    ...(form.roles.includes('WORKER') && !row.hasProfile
      ? { capacity: form.capacity, baseLocationId: form.baseLocationId ?? null } : {})
  }
}
