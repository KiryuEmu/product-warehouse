import { getData } from './http'
import type { OrgNode, PlatformInfo, UserSummary } from './types'

export const metaApi = {
  platforms: () => getData<PlatformInfo[]>('/platforms'),
  orgTree: () => getData<OrgNode[]>('/orgs/tree'),
  users: () => getData<UserSummary[]>('/users'),
}
