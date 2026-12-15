import { describe, expect, it } from 'vitest'
import { useSlaEventFilters } from '../analytics/useSlaEventFilters'

describe('SLA event campus scope', () => {
  it('preserves a deep-link campus for retry and ordinary search until the user explicitly clears it', () => {
    const filters = useSlaEventFilters({ orderId: 51, campusId: 2, keyword: 'WX' }, 3)
    filters.markUnavailableCampus(2)
    filters.filters.campusId = undefined

    expect(filters.query).toMatchObject({ orderId: 51, campusId: 2, keyword: 'WX', page: 3 })
    expect(filters.sourceCampusUnavailable.value).toBe(true)

    filters.filters.keyword = '照明'
    filters.applyFilters()
    expect(filters.query).toMatchObject({ orderId: 51, campusId: 2, keyword: '照明', page: 1 })

    filters.clearCampusScope()
    expect(filters.query).toMatchObject({ orderId: 51, campusId: undefined, keyword: '照明', page: 1 })
    expect(filters.sourceCampusUnavailable.value).toBe(false)
  })

  it('replaces the unavailable source when the user selects an authorized campus', () => {
    const filters = useSlaEventFilters({ campusId: 2, keyword: '' }, 1)
    filters.markUnavailableCampus(2)
    filters.filters.campusId = 1
    filters.applyFilters()
    expect(filters.query.campusId).toBe(1)
    expect(filters.sourceCampusUnavailable.value).toBe(false)

    filters.filters.campusId = undefined
    filters.applyFilters()
    expect(filters.query.campusId).toBeUndefined()
  })
})
