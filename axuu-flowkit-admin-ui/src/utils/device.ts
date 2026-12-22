import {ref} from 'vue'

/** 移动断点（M20）：<=768px。模块级单例，全站共享一个 matchMedia。 */
const mql = window.matchMedia('(max-width: 768px)')
export const isMobile = ref(mql.matches)
const onChange = (e: MediaQueryListEvent) => {
    isMobile.value = e.matches
}
if (mql.addEventListener) mql.addEventListener('change', onChange)
else mql.addListener(onChange)