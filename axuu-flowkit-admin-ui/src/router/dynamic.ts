import type {Router, RouteRecordRaw} from 'vue-router'
// 懒加载：避免 router→layout→stores→dynamic 的模块环（Vite 下 ESM 循环引用有初始化顺序风险）
const Layout = () => import('@/layout/index.vue')
const Placeholder = () => import('@/views/placeholder/index.vue')

// 视图映射：sys_menu.component（如 system/user/index）→ src/views 下同名 .vue；
// 未落地的页面（M8/M9）自动落"建设中"占位，菜单可见、不白屏。
const modules = import.meta.glob('/src/views/**/index.vue')

function resolveComponent(component: string) {
    const key = '/src/views/' + component + '.vue'
    return (modules[key] as any) || undefined
}

/** 收集 C 型菜单生成 layout 子路由（仅前两层：目录 D → 菜单 C；更深层按 path 拼接） */
function buildChildren(menus: any[], parentPath = ''): RouteRecordRaw[] {
    const out: RouteRecordRaw[] = []
    for (const m of menus) {
        if (m.type === 'F') continue
        const full = joinPath(parentPath, m.path || '')
        if (m.type === 'C') {
            out.push({
                path: full,
                name: 'M' + m.id,
                component: resolveComponent(m.component || '') || Placeholder,
                meta: {title: m.name, icon: m.icon, menuId: m.id, fallback: !resolveComponent(m.component || '')}
            })
        } else if (m.children && m.children.length) {
            out.push(...buildChildren(m.children, full))
        }
    }
    return out
}

function joinPath(a: string, b: string) {
    if (!b) return a
    if (b.startsWith('/')) return b
    return (a.endsWith('/') ? a.slice(0, -1) : a) + '/' + b
}

let installed = false

export function setupDynamicRoutes(menus: any[]) {
    if (installed) return
    const router = (window as any).__ffRouter as Router
    if (!router) return
    const children = buildChildren(menus)
    router.addRoute({
        path: '/app',
        component: Layout,
        children: [{path: '', redirect: children[0]?.path || '/dashboard'}, ...children]
    })
    router.addRoute({path: '/:pathMatch(.*)*', name: 'NotFound', redirect: '/403'})
    installed = true
}

export function resetDynamicRoutes() {
    installed = false
}