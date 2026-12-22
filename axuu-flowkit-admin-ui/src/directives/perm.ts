import type {Directive} from 'vue'
import {useAuthStore} from '@/stores/auth'

/** v-perm="'bpm:model:deploy'" 或数组任一命中；无权直接摘除元素（后端 @PreAuthorize 才是硬闸门，这里只是体验层） */
const perm: Directive = {
    mounted(el, binding) {
        const auth = useAuthStore()
        const need: string[] = Array.isArray(binding.value) ? binding.value : [binding.value]
        if (auth.superAdmin) return
        if (!need.some(n => auth.perms.includes(n))) el.remove()
    }
}
export default perm