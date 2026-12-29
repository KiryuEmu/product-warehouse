import { getData } from './http'
import type { DashboardOverview } from './types'

export const dashboardApi = {
  overview: () => getData<DashboardOverview>('/dashboard/overview'),
}
