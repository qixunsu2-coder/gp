/**
 * 全局鉴权与路由工具
 *
 * 游客模式：App 启动后直接进入首页，不强制登录；只有用户触发「需要 Token 的操作」时，
 * 才调用 goLogin() 拦截跳转登录页，并在登录成功后精准回到触发点。
 */

const TOKEN_KEY = 'Admin-Token'
const REDIRECT_KEY = 'LOGIN_REDIRECT_ROUTE'

interface PageLike {
  route?: string
  options?: Record<string, string>
}

/** 读取 Token */
export function getToken(): string {
  return uni.getStorageSync(TOKEN_KEY) || ''
}

/** 保存 Token（登录成功时调用） */
export function setToken(token: string): void {
  uni.setStorageSync(TOKEN_KEY, token)
}

/** 清除 Token（退出登录 / Token 失效时调用） */
export function clearToken(): void {
  uni.removeStorageSync(TOKEN_KEY)
}

/** 是否已登录（游客模式下用于判断能否执行受保护操作） */
export function isLoggedIn(): boolean {
  return !!getToken()
}

/** 当前页面对象（页面栈栈顶） */
function currentPage(): PageLike | null {
  const pages = getCurrentPages() as unknown as PageLike[]
  return pages.length ? pages[pages.length - 1] : null
}

/** 当前页面完整路径（含 query），例如 /pages/english/reader/index?id=1 */
export function getCurrentRoute(): string {
  const page = currentPage()
  if (!page || !page.route) return ''
  const options = page.options || {}
  const query = Object.keys(options)
    .map((key) => `${key}=${encodeURIComponent(options[key])}`)
    .join('&')
  return query ? `/${page.route}?${query}` : `/${page.route}`
}

/** 记录触发登录拦截的页面，作为回跳兜底 */
function saveRedirect(route: string): void {
  if (route) uni.setStorageSync(REDIRECT_KEY, route)
}

/** 读取回跳地址 */
export function getRedirect(): string {
  return uni.getStorageSync(REDIRECT_KEY) || ''
}

/** 清除回跳记录 */
export function clearRedirect(): void {
  uni.removeStorageSync(REDIRECT_KEY)
}

/**
 * 拦截并跳转登录页
 * - 先记录当前路由（登录后若页面栈丢失可用它兜底回跳）
 * - 用 navigateTo 保留页面栈，登录成功后 navigateBack 即可回到原页面且保留状态
 */
export function goLogin(): void {
  const route = getCurrentRoute()

  // 已经在登录页就不重复跳转
  if (route.startsWith('/pages/login')) return

  saveRedirect(route)

  uni.navigateTo({
    url: '/pages/login',
    fail: () => {
      // 页面栈异常（如栈已满）时降级：重启到登录页
      uni.reLaunch({ url: '/pages/login' })
    }
  })
}

/**
 * 登录成功后的收尾：精准回到触发拦截的业务页面
 * 1. 登录页是 navigateTo 进来的 → navigateBack，原页面状态完整保留
 * 2. 登录页是启动页 / 被 reLaunch 进来 → 按路由记录 reLaunch 回去
 * 3. 兜底 → 回首页
 */
export function backAfterLogin(): void {
  const redirect = getRedirect()
  clearRedirect()

  if (getCurrentPages().length > 1) {
    uni.navigateBack({ delta: 1 })
    return
  }

  if (redirect && !redirect.startsWith('/pages/login')) {
    uni.reLaunch({ url: redirect })
    return
  }

  uni.reLaunch({ url: '/pages/index/index' })
}

/**
 * 受保护操作统一入口
 *
 * @example
 * onTapReview() {
 *   requireAuth(() => uni.navigateTo({ url: '/pages/review/index' }))
 * }
 */
export function requireAuth(action?: () => void): boolean {
  if (isLoggedIn()) {
    action && action()
    return true
  }
  goLogin()
  return false
}
