<template>
  <div class="ff-head">
    <div><h2>流程模板</h2>
      <p class="desc">数字化转型流程入口 · 绑定已部署定义与表单</p></div>
    <div class="spacer"></div>
  </div>
  <div>
    <div class="page-card" style="margin-bottom:14px" v-if="auth.hasPerm('bpm:template:create')">
      <div class="toolbar" style="margin:0">
        <el-input v-model="q.keyword" placeholder="模板名" clearable style="width:200px" @keyup.enter="search"/>
        <el-select v-model="q.categoryId" placeholder="分类" clearable style="width:150px">
          <el-option v-for="c in cats" :key="c.id" :label="c.name" :value="c.id"/>
        </el-select>
        <el-button type="primary" @click="search">查询</el-button>
        <div class="spacer"/>
        <el-button type="primary" v-perm="'bpm:template:create'" @click="openForm()">新增模板</el-button>
      </div>
    </div>
    <div v-loading="loading">
      <el-empty v-if="!rows.length" description="还没有模板：到「流程模型」部署定义后，来这里把定义封装成业务发起入口"/>
      <el-row :gutter="14">
        <el-col :span="6" v-for="t in rows" :key="t.id" style="margin-bottom:14px">
          <el-card shadow="hover" class="tcard">
            <div class="thead">
              <el-icon :size="26" color="var(--color-brand-teal)">
                <component :is="t.icon || 'Document'"/>
              </el-icon>
              <b style="margin-left:8px">{{ t.name }}</b>
              <el-tag v-if="!isOn(t.status)" size="small" type="info" style="margin-left:auto">停用</el-tag>
            </div>
            <p class="tdesc">{{ t.description || t.processName }}</p>
            <div class="tmeta">{{ t.engine }} · {{ t.flowKey }} · v{{ verOf(t) }}</div>
            <div class="tacts">
              <el-button type="primary" size="small" v-perm="'bpm:instance:start'" @click="openStart(t)">发起流程
              </el-button>
              <el-button size="small" v-if="auth.hasPerm('bpm:template:update')" @click="openForm(t)">编辑</el-button>
              <el-button size="small" type="danger" plain v-if="auth.hasPerm('bpm:template:delete')" @click="del(t)">
                删除
              </el-button>
            </div>
          </el-card>
        </el-col>
      </el-row>
      <div class="pager" style="margin-top:6px">
        <el-pagination background layout="total, prev, pager, next" :total="total" v-model:current-page="page"
                       @change="load"/>
      </div>
    </div>

    <el-dialog v-model="dlg" :title="form.id ? '编辑模板' : '新增模板'" width="500px">
      <el-form :model="form" label-width="90px">
        <el-form-item label="模板名" required>
          <el-input v-model="form.name"/>
        </el-form-item>
        <el-form-item label="图标">
          <el-select v-model="form.icon" filterable placeholder="搜索图标（支持中英文）" style="width:100%">
            <template #prefix>
              <el-icon v-if="form.icon">
                <component :is="form.icon"/>
              </el-icon>
            </template>
            <el-option v-for="i in iconPool" :key="i.name" :label="`${i.label} (${i.name})`" :value="i.name">
              <span style="display:inline-flex;align-items:center;gap:8px">
                <el-icon><component :is="i.name"/></el-icon>
                <span>{{ i.label }}</span>
                <span style="color:var(--color-muted-soft);font-size:12px">{{ i.name }}</span>
              </span>
            </el-option>
          </el-select>
        </el-form-item>
        <el-form-item label="分类">
          <el-select v-model="form.categoryId" clearable style="width:100%">
            <el-option v-for="c in cats" :key="c.id" :label="c.name" :value="c.id"/>
          </el-select>
        </el-form-item>
        <el-form-item label="绑定定义" required>
          <el-select v-model="form.definitionId" filterable style="width:100%" @change="onDef">
            <el-option v-for="d in defs" :key="d.definitionId"
                       :label="d.name + ' [' + d.engine + ' v' + d.version + ']'" :value="d.definitionId"/>
          </el-select>
        </el-form-item>
        <el-form-item label="发起表单">
          <el-select v-model="form.formId" clearable style="width:100%">
            <el-option v-for="f in forms" :key="f.id" :label="f.name" :value="f.id"/>
          </el-select>
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="form.description" type="textarea" :rows="2"/>
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="form.status">
            <el-radio :value="1">启用</el-radio>
            <el-radio :value="0">停用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dlg=false">取消</el-button>
        <el-button type="primary" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="sd" :title="'发起 · ' + (cur?.name || '')" width="660px">
      <FormRender v-if="formFields.length" :fields="formFields" :model="formValues"/>
      <el-form label-width="110px" size="default" style="margin-top:6px">
        <el-form-item label="业务单号">
          <el-input v-model="businessKey" placeholder="可空，businessKey 锚定"/>
        </el-form-item>
      </el-form>

      <div style="margin-top:10px;border-top:1px solid var(--el-border-color-lighter);padding-top:10px">
        <div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:8px">
          <span style="font-size:13px;font-weight:600">
            流程变量（variables）
            <el-text type="info" size="small" style="font-weight:400;margin-left:6px">
              已自动提取模型中的 ${变量}，可补充网关条件或表达式参数
            </el-text>
          </span>
          <el-button size="small" plain @click="addVarRow">+ 添加变量</el-button>
        </div>
        <div v-for="(v, idx) in extraVars" :key="idx"
             style="display:flex;gap:8px;align-items:center;margin-bottom:6px">
          <el-input v-model="v.key" placeholder="变量名（如 days、amount）" style="width:180px" size="small"/>
          <el-select v-model="v.type" style="width:95px" size="small">
            <el-option label="文本" value="string"/>
            <el-option label="数字" value="number"/>
            <el-option label="布尔" value="boolean"/>
          </el-select>
          <el-switch v-if="v.type === 'boolean'" v-model="v.boolVal" size="small"/>
          <el-input v-else v-model="v.value" :placeholder="v.type === 'number' ? '如 5000' : '变量值（留空则不传）'"
                    style="flex:1" size="small"/>
          <el-button link type="danger" size="small" @click="extraVars.splice(idx, 1)">删</el-button>
        </div>
        <el-text v-if="!extraVars.length" type="info" size="small">暂无额外变量，点击右上角「+ 添加变量」可自由传入键值对</el-text>
      </div>

      <el-collapse v-if="userNodes.length" style="margin-top:12px">
        <el-collapse-item title="按节点预指定处理人（nodeAssignees，选填）" name="na">
          <el-form label-width="140px" size="small">
            <el-form-item v-for="n in userNodes" :key="n.id" :label="n.name + ' (' + n.id + ')'">
              <el-input v-model="nodeAssigneeMap[n.id]"
                        placeholder="留空按流程图默认；支持账号、role:角色码、或逗号分隔多账号"/>
            </el-form-item>
          </el-form>
        </el-collapse-item>
      </el-collapse>

      <template #footer>
        <el-button @click="sd=false">取消</el-button>
        <el-button type="primary" :loading="starting" @click="doStart">确认发起</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import {isOn, S_ON} from '@/utils/dict'
import {onMounted, reactive, ref} from 'vue'
import {ElMessage, ElMessageBox} from 'element-plus'
import * as bpm from '@/api/bpm'
import {useAuthStore} from '@/stores/auth'
import FormRender from '@/components/form/FormRender.vue'

const auth = useAuthStore()
const q = reactive<any>({keyword: '', categoryId: undefined})
const rows = ref<any[]>([]);
const loading = ref(false)
const page = ref(1);
const size = 12;
const total = ref(0)
const cats = ref<any[]>([]);
const defs = ref<any[]>([]);
const forms = ref<any[]>([])
const dlg = ref(false)
const form = reactive<any>({
  id: 0,
  name: '',
  icon: 'Document',
  categoryId: undefined,
  definitionId: '',
  formId: undefined,
  description: '',
  status: S_ON
})
const sd = ref(false);
const cur = ref<any>(null);
const formFields = ref<any[]>([]);
const formValues = reactive<any>({})
const extraVars = ref<Array<{ key: string; type: 'string' | 'number' | 'boolean'; value: string; boolVal: boolean }>>([])
const userNodes = ref<Array<{ id: string; name: string }>>([])
const nodeAssigneeMap = reactive<Record<string, string>>({})
const businessKey = ref('');
const starting = ref(false)
const iconPool: Array<{ name: string; label: string }> = [
  // 审批 / 单据 / 档案
  {name: 'Document', label: '通用文档'},
  {name: 'DocumentChecked', label: '审批通过'},
  {name: 'DocumentAdd', label: '新建申请'},
  {name: 'DocumentCopy', label: '单据抄送'},
  {name: 'Files', label: '档案文件'},
  {name: 'Folder', label: '项目文件夹'},
  {name: 'FolderOpened', label: '归档目录'},
  {name: 'Notebook', label: '工作记录'},
  {name: 'Memo', label: '备忘录'},
  {name: 'Reading', label: '制度培训'},
  {name: 'Tickets', label: '工单票据'},
  {name: 'Ticket', label: '凭证单'},
  {name: 'Postcard', label: '证件卡片'},
  {name: 'Stamp', label: '用印盖章'},
  {name: 'Collection', label: '台账合集'},
  {name: 'Management', label: '综合管理'},
  {name: 'List', label: '清单明细'},
  {name: 'CircleCheck', label: '核验确认'},
  {name: 'Finished', label: '办结归档'},
  // 财务 / 采购 / 资产
  {name: 'Money', label: '费用报销'},
  {name: 'Wallet', label: '资金付款'},
  {name: 'CreditCard', label: '对公结算'},
  {name: 'Coin', label: '预算经费'},
  {name: 'Discount', label: '折扣调价'},
  {name: 'PriceTag', label: '报价定价'},
  {name: 'ShoppingCart', label: '物资采购'},
  {name: 'ShoppingBag', label: '办公申领'},
  {name: 'Goods', label: '商品货品'},
  {name: 'Box', label: '仓储入库'},
  {name: 'Sell', label: '销售合同'},
  // 行政 / 考勤 / 人事 / 差旅
  {name: 'Calendar', label: '请假考勤'},
  {name: 'Clock', label: '加班补卡'},
  {name: 'AlarmClock', label: '超时提醒'},
  {name: 'Timer', label: '限时办理'},
  {name: 'Suitcase', label: '出差申请'},
  {name: 'Briefcase', label: '公干外勤'},
  {name: 'OfficeBuilding', label: '公司办公'},
  {name: 'House', label: '场地宿舍'},
  {name: 'Shop', label: '门店网点'},
  {name: 'Van', label: '用车物流'},
  {name: 'Ship', label: '航运调拨'},
  {name: 'Bicycle', label: '短途出行'},
  {name: 'Location', label: '外勤定位'},
  {name: 'Coffee', label: '团建接待'},
  {name: 'User', label: '员工入转调离'},
  {name: 'UserFilled', label: '人员审批'},
  {name: 'Avatar', label: '负责人'},
  {name: 'Service', label: '客服支持'},
  // 项目 / 经营 / 报表 / 运营
  {name: 'Promotion', label: '项目立项'},
  {name: 'Flag', label: '里程碑'},
  {name: 'TrendCharts', label: '经营指标'},
  {name: 'DataAnalysis', label: '数据分析'},
  {name: 'PieChart', label: '占比统计'},
  {name: 'Histogram', label: '业绩考核'},
  {name: 'Odometer', label: '监控看板'},
  {name: 'Trophy', label: '评优奖励'},
  {name: 'Medal', label: '荣誉资质'},
  {name: 'Star', label: '重点关注'},
  // IT / 运维 / 安全 / 沟通
  {name: 'Key', label: '权限申请'},
  {name: 'Lock', label: '安全风控'},
  {name: 'Warning', label: '应急熔断'},
  {name: 'Setting', label: '配置变更'},
  {name: 'Tools', label: '运维工单'},
  {name: 'Cpu', label: '算力资源'},
  {name: 'Monitor', label: '设备领用'},
  {name: 'Connection', label: '系统接入'},
  {name: 'Link', label: '外部集成'},
  {name: 'Bell', label: '通知公告'},
  {name: 'Message', label: '邮件审批'},
  {name: 'ChatDotRound', label: '会签讨论'},
  {name: 'Printer', label: '打印用纸'}
]
const verMap = ref<Record<string, number>>({})

function verOf(t: any) {
  return verMap.value[t.definitionId] ?? ''
}

function search() {
  page.value = 1;
  load()
}

async function load() {
  loading.value = true
  try {
    const d = await bpm.templatePage({
      page: page.value,
      size,
      keyword: q.keyword || undefined,
      categoryId: q.categoryId || undefined
    })
    rows.value = d.records || [];
    total.value = d.total || 0
    d.records.forEach((t: any) => {
      const m = /:v?(\d+):/.exec(t.definitionId) || [];
      if (m.length) verMap.value[t.definitionId] = Number(m[1])
    })
    if (!rows.value.length && total.value > 0 && page.value > 1) {
      page.value = Math.ceil(total.value / size);
      await load()
    } // 末页删空自动回退
  } finally {
    loading.value = false
  }
}

async function loadRefs() {
  cats.value = await bpm.categoryList({status: 1})
  const dp = await bpm.definitionPage({page: 1, size: 200, suspended: 0})
  defs.value = dp.records
  forms.value = await bpm.formAll()
}

function openForm(t?: any) {
  if (t) Object.assign(form, {
    id: t.id,
    name: t.name,
    icon: t.icon,
    categoryId: t.categoryId,
    definitionId: t.definitionId,
    formId: t.formId,
    description: t.description,
    status: t.status
  })
  else Object.assign(form, {
    id: 0,
    name: '',
    icon: 'Document',
    categoryId: undefined,
    definitionId: '',
    formId: undefined,
    description: '',
    status: S_ON
  })
  dlg.value = true
}

async function onDef(defId: string) {
  const d = defs.value.find((x: any) => x.definitionId === defId)
  if (d && !form.formId && d.formId) {
    form.formId = d.formId;
    try {
      await loadFormFields(d.formId)
    } catch {
    }
  }
}

async function loadFormFields(formId: number) {
  const f = forms.value.find((x: any) => x.id === formId)
  try {
    formFields.value = JSON.parse(f?.fields || '[]')
  } catch {
    formFields.value = []
  }
}

async function save() {
  if (!form.name || !form.definitionId) {
    ElMessage.warning('名称与绑定定义必填');
    return
  }
  if (form.id) await bpm.templateUpdate(form.id, {...form}); else await bpm.templateCreate({...form})
  ElMessage.success('已保存');
  dlg.value = false;
  load()
}

async function del(t: any) {
  await ElMessageBox.confirm('删除模板「' + t.name + '」？不影响已部署定义', '确认', {type: 'warning'});
  await bpm.templateDelete(t.id);
  load()
}

const BUILTIN_VARS = new Set([
  'execution', 'task', 'nodeAssignees', 'loopCounter', 'nrOfInstances',
  'nrOfActiveInstances', 'nrOfCompletedInstances', 'true', 'false', 'null', 'empty', 'and', 'or', 'not'
])

function parseBpmnMeta(xml?: string) {
  const vars = new Set<string>()
  const nodes: Array<{ id: string; name: string }> = []
  if (!xml) return {vars: [] as string[], nodes}
  // 提取 ${...} 中的根变量名
  const exprRe = /\$\{([^}]+)\}/g
  let m: RegExpExecArray | null
  while ((m = exprRe.exec(xml)) !== null) {
    const body = m[1].replace(/'[^']*'|"[^"]*"/g, ' ')
    const idRe = /\b([a-zA-Z_][a-zA-Z0-9_]*)\b/g
    let im: RegExpExecArray | null
    while ((im = idRe.exec(body)) !== null) {
      const token = im[1]
      if (!BUILTIN_VARS.has(token) && !token.startsWith('_flowkit_')) vars.add(token)
    }
  }
  try {
    const doc = new DOMParser().parseFromString(xml, 'application/xml')
    const list = doc.getElementsByTagNameNS('*', 'userTask')
    for (let i = 0; i < list.length; i++) {
      const el = list[i]
      const id = el.getAttribute('id')
      if (id) nodes.push({id, name: el.getAttribute('name') || id})
    }
  } catch {
  }
  return {vars: Array.from(vars), nodes}
}

function addVarRow() {
  extraVars.value.push({key: '', type: 'string', value: '', boolVal: false})
}

async function openStart(t: any) {
  cur.value = t
  Object.keys(formValues).forEach(k => delete formValues[k])
  Object.keys(nodeAssigneeMap).forEach(k => delete nodeAssigneeMap[k])
  extraVars.value = []
  userNodes.value = []
  businessKey.value = ''
  const d = await bpm.definitionGet(t.definitionId)
  if (d?.formType === 'CUSTOM') {
    const sf = await bpm.customStartForm(t.definitionId)
    formFields.value = sf?.fields || []
    const defaults = sf?.defaults || {}
    formFields.value.forEach((f: any) => {
      formValues[f.field] = defaults[f.field] ?? (f.type === 'number' ? undefined : f.type === 'boolean' ? false : '')
    })
  } else {
    let formId = t.formId || d?.formId
    if (formId) await loadFormFields(formId); else formFields.value = []
    formFields.value.forEach((f: any) => {
      formValues[f.field] = f.type === 'number' ? undefined : f.type === 'boolean' ? false : ''
    })
  }
  const existingKeys = new Set(formFields.value.map((f: any) => f.field))
  const meta = parseBpmnMeta(d?.modelXml)
  extraVars.value = meta.vars
      .filter(k => !existingKeys.has(k))
      .map(k => ({key: k, type: 'string', value: '', boolVal: false}))
  userNodes.value = meta.nodes
  sd.value = true
}

async function doStart() {
  starting.value = true
  try {
    const mergedVars: Record<string, any> = {...formValues}
    for (const row of extraVars.value) {
      const k = (row.key || '').trim()
      if (!k) continue
      if (row.type === 'boolean') {
        mergedVars[k] = !!row.boolVal
      } else if (row.type === 'number') {
        if (row.value !== '' && row.value !== null && row.value !== undefined) {
          const num = Number(row.value)
          if (Number.isNaN(num)) {
            ElMessage.warning(`变量 ${k} 不是有效数字`)
            return
          }
          mergedVars[k] = num
        }
      } else if (row.value !== '' && row.value !== null && row.value !== undefined) {
        mergedVars[k] = row.value
      }
    }
    const na: Record<string, string> = {}
    for (const [k, v] of Object.entries(nodeAssigneeMap)) {
      if (v && v.trim()) na[k] = v.trim()
    }
    const r = await bpm.startInstance(
        cur.value.engine,
        cur.value.definitionId,
        mergedVars,
        businessKey.value || undefined,
        Object.keys(na).length ? na : undefined
    )
    ElMessage.success('发起成功：实例 ' + (r?.id || ''))
    sd.value = false
  } finally {
    starting.value = false
  }
}

onMounted(async () => {
  await loadRefs();
  load()
})
</script>

<style scoped>
.tcard :deep(.el-card__body) {
  padding: 14px;
}

.thead {
  display: flex;
  align-items: center;
}

.tdesc {
  color: var(--color-ink-subtle);
  font-size: 12px;
  margin: 8px 0 4px;
  min-height: 32px;
}

.tmeta {
  color: var(--color-ink-tertiary);
  font-size: 11px;
  margin-bottom: 10px;
}

.tacts {
  display: flex;
  gap: 6px;
}
</style>