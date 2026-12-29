import { deleteData, getData, postData, putData } from './http'
import type {
  PageResult,
  Shop,
  ShopPayload,
  ShopQuery,
  WeChatCredentialPayload,
  WeChatTokenCheckResponse,
} from './types'

function cleanParams(query: ShopQuery): Record<string, unknown> {
  return {
    page: query.page,
    size: query.size,
    keyword: query.keyword || undefined,
    platform: query.platform || undefined,
    status: query.status || undefined,
  }
}

export const shopApi = {
  list: (query: ShopQuery) => getData<PageResult<Shop>>('/shops', cleanParams(query)),
  get: (id: number) => getData<Shop>(`/shops/${id}`),
  create: (payload: ShopPayload) => postData<Shop>('/shops', payload),
  update: (id: number, payload: ShopPayload) => putData<Shop>(`/shops/${id}`, payload),
  remove: (id: number) => deleteData<null>(`/shops/${id}`),
  /** Server-side live probe against WeChat stable_token; never persists or returns secrets. */
  checkWeChatCredential: (payload: WeChatCredentialPayload) =>
    postData<WeChatTokenCheckResponse>('/shops/wechat-credential/check', payload),
}
