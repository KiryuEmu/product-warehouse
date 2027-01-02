import { getData, postData, uploadData } from './http'
import type {
  AiGeneratePayload,
  AiGenerateResult,
  HotLinkProduct,
  HotPortal,
  HotSearchCollectRequest,
  HotSearchItem,
  HotSearchProviderStatus,
  HotSearchRequest,
  HotSearchResponse,
  MediaUploadResult,
  ShareImportResult,
} from './types'

export const mediaApi = {
  upload: (file: File) => {
    const formData = new FormData()
    formData.append('file', file)
    return uploadData<MediaUploadResult>('/media/upload', formData)
  },
  aiGenerate: (payload: AiGeneratePayload) =>
    postData<AiGenerateResult>('/media/ai/generate', payload),
  hotPortals: () => getData<HotPortal[]>('/hot-products/portals'),
  hotSearchProviders: () => getData<HotSearchProviderStatus[]>('/hot-products/search/providers'),
  resolveHotLink: (payload: { url: string }) =>
    postData<HotLinkProduct>('/hot-products/resolve-link', payload),
  searchHotProducts: (payload: HotSearchRequest) =>
    postData<HotSearchResponse>('/hot-products/search', payload, 45000),
  collectHotSearch: (payload: HotSearchCollectRequest) =>
    postData<HotSearchItem[]>('/hot-products/search/collect', payload, 300000),
  /** Independent WeChat share-text entry; never sends mini-program tokens upstream. */
  resolveShareImport: (payload: { text: string }) =>
    postData<ShareImportResult>('/share-import/resolve', payload, 50000),
  /**
   * Windows-desktop plugin: read the visible mini-program window and download a
   * fresh Goods snapshot. Media downloads run after the 20s window scan, so the
   * request budget must cover both phases rather than aborting a repeat capture.
   */
  captureKuaishouFromWechatWindow: () =>
    postData<ShareImportResult>('/share-import/window/kuaishou', {}, 300000),
}
