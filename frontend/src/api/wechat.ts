import { getData, postData } from './http'
import type {
  WeChatCatalog,
  WeChatCategoryRule,
  WeChatShopOption,
} from './types'

/**
 * Live data from the selected merchant account. The catalog endpoint may make
 * several sequential upstream calls, so it gets a longer timeout than CRUD APIs.
 */
export const wechatApi = {
  shops: () => getData<WeChatShopOption[]>('/wechat/shops', undefined, 30000),
  catalog: (shopId: number) => getData<WeChatCatalog>(`/wechat/shops/${shopId}/catalog`, undefined, 90000),
  categoryRule: (shopId: number, categoryId: string, brandId?: string) =>
    postData<WeChatCategoryRule>(`/wechat/shops/${shopId}/category-rule`, {
      categoryId,
      brandId: brandId?.trim() || null,
    }),
}
