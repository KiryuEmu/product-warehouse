import { deleteData, getData, postData, putData } from './http'
import type {
  PageResult,
  ProductDetail,
  ProductPayload,
  ProductQuery,
  ProductSummary,
  WechatSyncStatusResponse,
} from './types'

function cleanParams(query: ProductQuery): Record<string, unknown> {
  return {
    page: query.page,
    size: query.size,
    keyword: query.keyword || undefined,
    status: query.status || undefined,
  }
}

export const productApi = {
  list: (query: ProductQuery) =>
    getData<PageResult<ProductSummary>>('/products', cleanParams(query)),
  get: (id: number) => getData<ProductDetail>(`/products/${id}`),
  create: (payload: ProductPayload) => postData<ProductDetail>('/products', payload),
  copyLocal: (id: number) => postData<ProductDetail>(`/products/${id}/copy-local`),
  update: (id: number, payload: ProductPayload) => putData<ProductDetail>(`/products/${id}`, payload),
  remove: (id: number) => deleteData<null>(`/products/${id}`),
  getWechatSync: (id: number) => getData<WechatSyncStatusResponse>(`/products/${id}/wechat-sync`),
  retryWechatSync: (id: number) =>
    postData<WechatSyncStatusResponse>(`/products/${id}/wechat-sync/retry`, undefined, 30000),
}
