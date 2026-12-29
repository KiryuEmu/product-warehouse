import { postData } from './http'
import type {
  DistributionBatchResult,
  DistributionPayload,
  ShopDistributionBatchResult,
  ShopDistributionPayload,
} from './types'

export const distributionApi = {
  /** 把仓库中的商品下发给一名或多名下辖成员（批量、逐条返回成功与跳过原因） */
  create: (payload: DistributionPayload) =>
    postData<DistributionBatchResult>('/distributions', payload),
}

export const shopDistributionApi = {
  /** 把名下店铺下发给一名或多名下辖成员绑定使用（批量返回成功与跳过原因） */
  create: (payload: ShopDistributionPayload) =>
    postData<ShopDistributionBatchResult>('/shop-distributions', payload),
}
