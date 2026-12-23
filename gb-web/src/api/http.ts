import axios from 'axios'
import { ElMessage } from 'element-plus'

export interface ApiResult<T = unknown> {
  code: number
  message: string
  data: T
  timestamp: number
}

const http = axios.create({
  baseURL: '/api/v1',
  timeout: 25000
})

http.interceptors.request.use((config) => {
  const token = localStorage.getItem('gb_token')
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  const activeTenantId = localStorage.getItem('gb_active_tenant_id')
  if (activeTenantId && activeTenantId !== 'ALL') {
    config.headers['X-Tenant-Id'] = activeTenantId
  }
  return config
})

http.interceptors.response.use(
  (response) => {
    const res = response.data as ApiResult
    if (res.code !== 0) {
      ElMessage.error(res.message || '请求处理失败')
      if (res.code === 401) {
        localStorage.removeItem('gb_token')
        localStorage.removeItem('gb_user')
        if (window.location.pathname !== '/login') {
          window.location.href = '/login'
        }
      }
      return Promise.reject(new Error(res.message || '请求失败'))
    }
    return res.data as never
  },
  (error) => {
    if (error.response?.status === 401) {
      localStorage.removeItem('gb_token')
      localStorage.removeItem('gb_user')
      localStorage.removeItem('gb_active_tenant_id')
      ElMessage.warning('登录状态已失效，请重新登录')
      if (window.location.pathname !== '/login') {
        window.location.href = '/login'
      }
    } else if (error.response?.status === 403) {
      ElMessage.error(error.response?.data?.message || '权限不足，禁止访问该资源')
    } else {
      ElMessage.error(error.response?.data?.message || error.message || '网络请求异常')
    }
    return Promise.reject(error)
  }
)

export default http
