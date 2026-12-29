import { deleteData, getData, patchData, postData, putData } from './http'
import type { CreateUserPayload, UpdateUserPayload, UserStatus, UserSummary } from './types'

export const userApi = {
  /** 返回当前账号可管理的人员：管理员看全部，其他角色看本人及下辖汇报链 */
  list: () => getData<UserSummary[]>('/users'),
  /** 只能由上一级为下一级开户，目标角色由后端根据调用者角色推导 */
  create: (payload: CreateUserPayload) => postData<UserSummary>('/users', payload),
  updateStatus: (id: number, status: UserStatus) =>
    patchData<UserSummary>(`/users/${id}/status`, { status }),
  /** Single-machine only: change display name and optionally reset password. */
  update: (id: number, payload: UpdateUserPayload) => putData<UserSummary>(`/users/${id}`, payload),
  /** Single-machine only: delete a subordinate with no children or owned business data. */
  remove: (id: number) => deleteData<null>(`/users/${id}`),
}
