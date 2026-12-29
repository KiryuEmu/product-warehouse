import axios, { AxiosError } from 'axios'
import type { ApiResponse } from './types'
import { TOKEN_KEY, USER_KEY } from '@/utils/storage'

const http = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || '/api',
  timeout: 20000,
})

http.interceptors.request.use((config) => {
  const token = localStorage.getItem(TOKEN_KEY)
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  // Multipart requests must keep the browser-generated boundary. Let the
  // browser/Axios decide the Content-Type for the request body instead of
  // inheriting a global application/json default.
  if (config.data instanceof FormData) {
    if (typeof config.headers.delete === 'function') {
      config.headers.delete('Content-Type')
    } else {
      delete config.headers['Content-Type']
    }
  }
  return config
})

interface ErrorBody {
  code?: number
  message?: string
}

http.interceptors.response.use(
  (response) => response,
  (error: AxiosError<ErrorBody>) => {
    const status = error.response?.status
    const url = error.config?.url || ''
    const isLoginRequest = url.includes('/auth/login')

    if (status === 401 && !isLoginRequest) {
      localStorage.removeItem(TOKEN_KEY)
      localStorage.removeItem(USER_KEY)
      if (window.location.pathname !== '/login') {
        const redirect = encodeURIComponent(window.location.pathname + window.location.search)
        window.location.replace(`/login?redirect=${redirect}`)
      }
    }

    let message = error.response?.data?.message
    if (!message) {
      if (error.code === 'ECONNABORTED') {
        message = '请求超时，请稍后重试'
      } else if (status) {
        message = `请求失败（HTTP ${status}）`
      } else {
        message = '网络异常，请确认后端服务已启动'
      }
    }
    return Promise.reject(new Error(message))
  },
)

export async function getData<T>(
  url: string,
  params?: Record<string, unknown>,
  timeout?: number,
): Promise<T> {
  const response = await http.get<ApiResponse<T>>(url, { params, timeout })
  return response.data.data
}

export async function postData<T>(url: string, body?: unknown, timeout?: number): Promise<T> {
  const response = await http.post<ApiResponse<T>>(url, body, timeout === undefined ? undefined : { timeout })
  return response.data.data
}

export async function putData<T>(url: string, body?: unknown): Promise<T> {
  const response = await http.put<ApiResponse<T>>(url, body)
  return response.data.data
}

export async function patchData<T>(url: string, body?: unknown): Promise<T> {
  const response = await http.patch<ApiResponse<T>>(url, body)
  return response.data.data
}

export async function deleteData<T>(url: string): Promise<T> {
  const response = await http.delete<ApiResponse<T>>(url)
  return response.data.data
}

/** 上传多部分表单（图片 / 视频）；超时放宽到 5 分钟，适合局域网内大文件。 */
export async function uploadData<T>(url: string, formData: FormData): Promise<T> {
  const response = await http.post<ApiResponse<T>>(url, formData, {
    timeout: 300000,
    headers: { 'Content-Type': 'multipart/form-data' },
  })
  return response.data.data
}
