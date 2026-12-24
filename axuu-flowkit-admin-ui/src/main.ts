import {createApp} from 'vue'
import ElementPlus, {ElTableColumn} from 'element-plus'
import 'element-plus/dist/index.css'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import * as ElIcons from '@element-plus/icons-vue'
import {createPinia} from 'pinia'
import App from './App.vue'
import router from './router'
import perm from './directives/perm'
import './styles/index.css'

// 全局关闭表格列手动拖拽改宽：防止带 border 的 el-table 被拖窄后失去弹性列自适应、右侧出现空白或表头错位
;(ElTableColumn as any).props.resizable.default = false

const app = createApp(App)
for (const [name, comp] of Object.entries(ElIcons)) app.component(name as string, comp as any)
app.use(createPinia())
app.use(router)
app.use(ElementPlus, {locale: zhCn})
app.directive('perm', perm)
app.mount('#app')
