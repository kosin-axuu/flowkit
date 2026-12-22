import {defineStore} from 'pinia'
import {login as loginApi, me as meApi, logoutApi} from '@/api/auth'
import {setupDynamicRoutes} from '@/router/dynamic'

export const useAuthStore = defineStore('auth', {
    state: () => ({
        token: (localStorage.getItem('ff-token') || '') as string,
        user: null as any,          // {id,username,nickname,deptId,...}
        perms: [] as string[],
        roles: [] as string[],
        menus: [] as any[],
        routesReady: false
    }),
    getters: {
        logged: s => !!s.token,
        superAdmin: s => s.roles.includes('super_admin') || s.perms.includes('*:*:*')
    },
    actions: {
        async doLogin(username: string, password: string) {
            const data = await loginApi(username, password)
            this.token = data.token
            localStorage.setItem('ff-token', data.token)
            await this.loadMe()
            return data
        },
        async loadMe() {
            const data = await meApi()
            const p = data.principal || {}
            this.user = {id: p.id, username: p.username, nickname: p.nickname, deptId: p.deptId}
            this.roles = p.roleCodes || []
            this.perms = p.perms || []
            this.menus = data.menus || []
            setupDynamicRoutes(this.menus)
            this.routesReady = true
        },
        hasPerm(perm: string) {
            if (!perm) return true
            return this.superAdmin || this.perms.includes(perm)
        },
        async doLogout() {
            try {
                await logoutApi()
            } catch { /* 无状态：尽力而为 */
            }
            this.clear()
        },
        clear() {
            this.token = ''
            this.user = null
            this.perms = []
            this.roles = []
            this.menus = []
            this.routesReady = false
            localStorage.removeItem('ff-token')
        }
    }
})