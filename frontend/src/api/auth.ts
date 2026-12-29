import { getData, postData } from './http'
import type { CurrentUser, LoginPayload, LoginResult } from './types'

export const authApi = {
  login: (payload: LoginPayload) => postData<LoginResult>('/auth/login', payload),
  me: () => getData<CurrentUser>('/auth/me'),
}
