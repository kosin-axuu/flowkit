import {createRouter, createWebHistory, type RouteRecordRaw} from 'vue-router'
import {useAuthStore} from '@/stores/auth'
import Login from '@/views/login/index.vue'
import Forbidden from '@/views/error/403.vue'
import Layout from '@/layout/index.vue'
import Dashboard from '@/views/dashboard/index.vue'

const statics: RouteRecordRaw[] = [
    {path: '/login', name: 'Login', component: Login, meta: {anonymous: true}},
    {path: '/403', name: 'Forbidden', component: Forbidden, meta: {anonymous: false}},
    {
        path: '/',
        component: Layout,
        redirect: '/dashboard',
        children: [
            {path: 'dashboard', name: 'Dashboard', component: Dashboard, meta: {title: '驾驶舱'}},
            {
                path: 'bpm/model/design/:id',
                name: 'ModelDesign',
                component: () => import('@/views/bpm/model/design.vue'),
                meta: {title: '流程设计'}
            }
        ]
    }
]

const router = createRouter({history: createWebHistory(), routes: statics})
;(window as any).__ffRouter = router

router.beforeEach(async (to) => {
    const auth = useAuthStore()
    if (to.meta.anonymous) return true
    if (!auth.token) return {path: '/login', query: {redirect: to.fullPath}}
    if (!auth.routesReady) {
        try {
            await auth.loadMe()
            return {...to, replace: true}
        } catch {
            auth.clear()
            return {path: '/login'}
        }
    }
    return true
})

export default router