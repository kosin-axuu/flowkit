import {defineStore} from 'pinia'
import {capabilities} from '@/api/capability'

/** 能力注册表缓存（M16）：登录后懒加载一次；拉取失败时消费方用内置兜底，不阻塞页面。 */
export const useCapStore = defineStore('cap', {
    state: () => ({
        groups: {} as Record<string, any[]>,
        loaded: false
    }),
    actions: {
        async load() {
            if (this.loaded) return
            try {
                this.groups = (await capabilities()) || {};
                this.loaded = true
            } catch { /* 兜底在各消费组件 */
            }
        },
        of(group: string): any[] {
            return this.groups[group] || []
        }
    }
})