import http from './http'
import axios from 'axios'
import {ElMessage} from 'element-plus'
import {seal, invalidateKey} from '@/utils/rsa'

/** 登录口令密文直发（M11 RSA-OAEP/SHA-256）；服务端 plain 调试模式自动直通。
 *  独立于全局拦截器：登录失败的文案在响应体 400 里，公钥轮换场景需静默重试一次。 */
const errText = (e: any) => (e?.response?.data?.error) || (typeof e === 'string' ? e : e?.message) || '登录失败'
const post = (username: string, password: string) =>
    axios.post('/api/admin/auth/login', {username, password})
        .then(r => {
            const b: any = r.data;
            if (b?.ok === false) throw b.error;
            return b.data
        })

export async function login(username: string, password: string) {
    let sealed = password
    try {
        sealed = await seal(password)
    } catch (e: any) {
        ElMessage.error(errText(e));
        throw e
    }
    try {
        return await post(username, sealed)
    } catch (e: any) {
        const msg = errText(e)
        if (msg.includes('解密') || msg.includes('公钥') || msg.includes('轮换')) {
            invalidateKey()
            try {
                return await post(username, await seal(password))
            } catch (e2: any) {
                ElMessage.error(errText(e2));
                throw e2
            }
        }
        if (msg !== 'Network Error' && !msg.includes('network')) ElMessage.error(msg)
        throw e
    }
}

export function me() {
    return http.get('/auth/me') as Promise<any>
}

export function logoutApi() {
    return http.post('/auth/logout') as Promise<any>
}