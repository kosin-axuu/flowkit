/** 口令传输加密（M11）：WebCrypto RSA-OAEP(SHA-256) + SPKI 公钥。
 *  服务端 enforced=false（plain 调试模式）时直通明文；服务器重启轮换公钥后调用方 invalidateKey() 重取。 */
import axios from 'axios'

let cached: { enforced: boolean; key: CryptoKey | null } | null = null

export function invalidateKey() {
    cached = null
}

async function loadMode() {
    const r = await axios.get('/api/admin/auth/public-key')
    const b: any = r.data
    if (!b?.ok) throw new Error(b?.error || '获取登录公钥失败')
    if (!b.data.enforced) {
        cached = {enforced: false, key: null};
        return cached
    }
    const der = Uint8Array.from(atob(b.data.key), c => c.charCodeAt(0))
    const key = await crypto.subtle.importKey('spki', der, {name: 'RSA-OAEP', hash: 'SHA-256'}, false, ['encrypt'])
    cached = {enforced: true, key}
    return cached
}

export async function seal(plain: string): Promise<string> {
    const m = cached || await loadMode()
    if (!m.enforced || !m.key) return plain
    const buf = await crypto.subtle.encrypt({name: 'RSA-OAEP'}, m.key, new TextEncoder().encode(plain))
    let s = ''
    new Uint8Array(buf).forEach(b => {
        s += String.fromCharCode(b)
    })
    return btoa(s)
}