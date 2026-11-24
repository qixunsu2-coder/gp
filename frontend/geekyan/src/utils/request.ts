import { clearToken, goLogin, getToken } from './auth'

/** 生产环境改成完整域名，如 https://api.geekyan.com；开发环境留空走 vite 代理 */
const BASE_URL = ''

interface RequestOptions {
  url: string
  method?: 'GET' | 'POST' | 'PUT' | 'DELETE'
  data?: Record<string, any>
  header?: Record<string, string>
  /** 是否携带 Token，默认 true；登录类接口传 false */
  auth?: boolean
  /** 是否静默处理错误（不弹提示），默认 false */
  silent?: boolean
}

/**
 * 统一请求封装（适配 RuoYi 约定：HTTP 200 + body.code）
 * - 自动携带 Authorization: Bearer <token>
 * - 401（HTTP 或业务码）→ 清理 Token 并跳转登录页，实现「按需拦截」
 * - 业务失败统一 Toast
 */
export function request<T = any>(options: RequestOptions): Promise<T> {
  const { url, method = 'GET', data, header = {}, auth = true, silent = false } = options
  const token = getToken()

  return new Promise<T>((resolve, reject) => {
    uni.request({
      url: BASE_URL + url,
      method,
      data,
      header: {
        'Content-Type': 'application/json',
        ...(auth && token ? { Authorization: `Bearer ${token}` } : {}),
        ...header
      },
      success: (res: any) => {
        // 1. HTTP 层未授权
        if (res.statusCode === 401) {
          handleUnauthorized(silent)
          reject(new Error('登录状态已失效'))
          return
        }

        const body = res.data || {}

        // 2. RuoYi 业务层未登录
        if (body.code === 401) {
          handleUnauthorized(silent)
          reject(new Error(body.msg || '登录状态已失效'))
          return
        }

        // 3. 业务成功：约定 code === 200
        if (body.code === 200) {
          resolve((body.data !== undefined ? body.data : body) as T)
          return
        }

        const message = body.msg || '请求失败'
        if (!silent) uni.showToast({ title: message, icon: 'none' })
        reject(new Error(message))
      },
      fail: () => {
        if (!silent) uni.showToast({ title: '网络异常，请稍后重试', icon: 'none' })
        reject(new Error('网络异常'))
      }
    })
  })
}

/** Token 失效统一处理：清 Token + 提示 + 跳登录（登录成功后自动回跳） */
function handleUnauthorized(silent: boolean): void {
  clearToken()
  if (!silent) uni.showToast({ title: '请先登录', icon: 'none' })
  goLogin()
}
