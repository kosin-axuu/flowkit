import axios from 'axios'
import {ElMessage} from 'element-plus'
import router from '@/router'
import {useAuthStore} from '@/stores/auth'

// 契约实证（一期 e2e）：统一壳 {ok,data,error}；业务拒绝=HTTP400（GlobalExceptionHandler），
// 权限不足=HTTP403 body.error=权限不足，未登录=HTTP403（无 token 场景）
const http = axios.create({baseURL: '/api/admin', timeout: 15000})

http.interceptors.request.use(cfg => {
    const token = localStorage.getItem('ff-token')
    if (token) cfg.headers.Authorization = 'Bearer ' + token
    return cfg
})

http.interceptors.response.use(
    res => {
        if (res.config.responseType === 'blob') return res.data // M22 文件下载直通（不走 {ok,data} 解壳）
        const body = res.data
        if (body && body.ok === false) {
            ElMessage.error(body.error || '请求失败')
            return Promise.reject(body.error)
        }
        return body ? body.data : null
    },
    err => {
        const status = err.response?.status
        const bodyErr = err.response?.data?.error
        const auth = useAuthStore()
        if (status === 403) {
            // 带 token 的 403 = 权限不足（停留当前页提示）；无 token = 会话失效回登录
            if (auth.token) {
                ElMessage.error(bodyErr || '权限不足')
            } else {
                auth.clear()
                router.push('/login')
            }
        } else if (status === 401) {
            auth.clear()
            router.push('/login')
        } else {
            ElMessage.error(bodyErr || err.message || '网络异常')
        }
        return Promise.reject(err)
    }
)

export default http