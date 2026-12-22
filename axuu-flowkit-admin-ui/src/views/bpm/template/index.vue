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
          <el-select v-model="form.icon" filterable style="width:100%">
            <el-option v-for="i in iconPool" :key="i" :label="i" :value="i">
              <el-icon style="vertical-align:middle">
                <component :is="i"/>
              </el-icon>
              {{ i }}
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

    <el-dialog v-model="sd" :title="'发起 · ' + (cur?.name || '')" width="560px">
      <el-alert v-if="!formFields.length" type="info" :closable="false"
                title="该模板未绑定表单，将以空变量发起（发起人自动归因已在后端注入）"/>
      <FormRender v-else :fields="formFields" :model="formValues"/>
      <el-form label-width="110px" size="default" style="margin-top:6px">
        <el-form-item label="业务单号">
          <el-input v-model="businessKey" placeholder="可空，businessKey 锚定"/>
        </el-form-item>
      </el-form>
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
const businessKey = ref('');
const starting = ref(false)
const iconPool = ['Document', 'Suitcase', 'Box', 'Files', 'Promotion', 'Money', 'Tickets', 'Flag', 'Coffee', 'Bicycle']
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

async function openStart(t: any) {
  cur.value = t
  Object.keys(formValues).forEach(k => delete formValues[k])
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
  sd.value = true
}

async function doStart() {
  starting.value = true
  try {
    const r = await bpm.startInstance(cur.value.engine, cur.value.definitionId, {...formValues}, businessKey.value || undefined)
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