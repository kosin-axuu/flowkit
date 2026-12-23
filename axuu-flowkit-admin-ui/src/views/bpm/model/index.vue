<template>
  <div class="ff-head">
    <div><h2>流程模型</h2>
      <p class="desc">草稿 → 校验 → 部署 · 版本全生命周期，改流程不重启</p></div>
    <div class="spacer"></div>
  </div>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="q.keyword" placeholder="名称/标识" clearable style="width:180px" @keyup.enter="load(1)"/>
      <el-select v-model="q.engine" placeholder="引擎" clearable style="width:120px">
        <el-option label="Flowable" value="flowable"/>
        <el-option label="Camunda" value="camunda"/>
      </el-select>
      <el-select v-model="q.status" placeholder="状态" clearable style="width:120px">
        <el-option label="草稿" value="DRAFT"/>
        <el-option label="已部署" value="DEPLOYED"/>
        <el-option label="已下线" value="OFFLINE"/>
      </el-select>
      <el-button type="primary" @click="load(1)">查询</el-button>
      <div class="spacer"/>
      <el-button type="primary" v-perm="'bpm:model:create'" @click="openForm()">新建模型</el-button>
      <el-button v-perm="'bpm:model:create'" @click="openImport">导入 BPMN</el-button>
      <el-button :disabled="!sel.length" @click="exportZipSel">导出 ZIP（{{ sel.length }}）</el-button>
    </div>
    <el-table :data="rows" border v-loading="loading" @selection-change="sel = $event">
      <el-table-column type="selection" width="42"/>
      <el-table-column prop="name" label="名称" min-width="150"/>
      <el-table-column prop="key" label="流程标识" width="170" show-overflow-tooltip/>
      <el-table-column label="引擎" width="100">
        <template #default="{ row }">
          <el-tag size="small" :type="row.engine === 'camunda' ? 'warning' : 'primary'" effect="plain">{{
              row.engine
            }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="租户" width="105" show-overflow-tooltip>
        <template #default="{ row }">
          <el-tag v-if="row.tenantId" size="small" type="info">{{ row.tenantId }}</el-tag>
          <span v-else style="color:var(--color-ink-subtle)">公共</span>
        </template>
      </el-table-column>
      <el-table-column label="分类" width="130">
        <template #default="{ row }">{{ catName(row.categoryId) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag size="small" :type="st(row.status).t">{{ st(row.status).l }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="latestDefinitionId" label="最新定义" width="190" show-overflow-tooltip/>
      <el-table-column label="操作" width="340" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" v-perm="'bpm:model:update'"
                     @click="$router.push('/bpm/model/design/' + row.id)">设计
          </el-button>
          <el-button link type="warning" v-perm="'bpm:model:deploy'" @click="deploy(row)">部署</el-button>
          <el-button link type="info" v-perm="'bpm:model:update'" @click="validate(row)">校验</el-button>
          <el-button link type="primary" v-perm="'bpm:model:update'" @click="openForm(row)">修改</el-button>
          <el-button link type="info" v-perm="'bpm:model:export'" @click="exportOne(row)">导出</el-button>
          <el-button link type="danger" v-perm="'bpm:model:delete'" @click="del(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination background layout="total, prev, pager, next" :total="total" v-model:current-page="q.page"
                     v-model:page-size="q.size" @change="load()"/>
    </div>

    <el-dialog v-model="dlg" :title="form.id ? '模型信息' : '新建模型'" width="470px">
      <el-form :model="form" label-width="90px">
        <el-form-item label="名称" required>
          <el-input v-model="form.name"/>
        </el-form-item>
        <el-form-item label="流程标识" required>
          <el-input v-model="form.key" :disabled="!!form.id" placeholder="字母开头，如 leave-apply"/>
        </el-form-item>
        <el-form-item label="引擎" required>
          <el-radio-group v-model="form.engine" :disabled="!!form.id" @change="onFormEngineChange">
            <el-radio-button value="flowable">Flowable</el-radio-button>
            <el-radio-button value="camunda">Camunda</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="所属租户">
          <el-select v-model="form.tenantId" clearable filterable :disabled="!!form.id && form.status === 'DEPLOYED'"
                     placeholder="公共（无租户）" style="width:100%">
            <el-option v-for="t in formTenants" :key="t.code" :label="t.name + ' (' + t.code + ')'" :value="t.code"/>
          </el-select>
        </el-form-item>
        <el-form-item label="分类">
          <el-select v-model="form.categoryId" clearable style="width:100%">
            <el-option v-for="c in cats" :key="c.id" :label="c.name" :value="c.id"/>
          </el-select>
        </el-form-item>
        <el-form-item label="表单类型">
          <el-radio-group v-model="form.formType">
            <el-radio-button value="NORMAL">动态表单</el-radio-button>
            <el-radio-button value="CUSTOM">业务适配器</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="form.formType === 'CUSTOM'" label="适配器" required>
          <el-select v-model="form.formAdapterCode" filterable style="width:100%" placeholder="选择已启用适配器">
            <el-option v-for="a in adapters" :key="a.code" :label="a.name + '（' + a.code + '）'" :value="a.code"/>
          </el-select>
        </el-form-item>
        <el-form-item v-else label="绑定表单">
          <el-select v-model="form.formId" clearable filterable style="width:100%">
            <el-option v-for="f in forms" :key="f.id" :label="f.name" :value="f.id"/>
          </el-select>
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="form.remark" type="textarea" :rows="2"/>
        </el-form-item>
      </el-form>
      <template #footer>
        <template v-if="form.id">
          <el-button @click="dlg=false">取消</el-button>
          <el-button type="primary" @click="save">保存</el-button>
        </template>
        <template v-else>
          <el-button @click="dlg=false">取消</el-button>
          <el-button type="primary" @click="createAndDesign">创建并进入设计</el-button>
        </template>
      </template>
    </el-dialog>

    <el-dialog v-model="impDlg" title="导入 BPMN 流程文件" width="470px">
      <el-upload drag :auto-upload="false" :limit="1" accept=".bpmn,.xml,.bpmn20.xml" :on-change="onFile"
                 :show-file-list="true">
        <el-icon size="38" color="var(--color-ink-tertiary)">
          <Upload/>
        </el-icon>
        <div style="font-size:13px;color:var(--color-ink-subtle);margin-top:6px">拖拽或点击选择 .bpmn / .xml 文件（BPMN2.0
          XML）
        </div>
      </el-upload>
      <el-form label-width="90px" size="small" style="margin-top:12px">
        <el-form-item label="引擎">
          <el-select v-model="imp.engine" placeholder="自动识别（按命名空间）" clearable style="width:100%">
            <el-option label="Flowable" value="flowable"/>
            <el-option label="Camunda" value="camunda"/>
          </el-select>
        </el-form-item>
        <el-form-item label="标识覆写">
          <el-input v-model="imp.key" placeholder="留空取文件内 process id；冲突时指定新标识"/>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="impDlg = false">取消</el-button>
        <el-button type="primary" :loading="impBusy" :disabled="!impFile" @click="doImport">导入</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import {computed, onMounted, reactive, ref} from 'vue'
import {ElMessage, ElMessageBox} from 'element-plus'
import {useRoute, useRouter} from 'vue-router'
import * as bpm from '@/api/bpm'
import {saveBlob} from '@/utils/download'
import {Upload} from '@element-plus/icons-vue'

const router = useRouter()
const route = useRoute()
const q = reactive<any>({page: 1, size: 10, keyword: '', engine: '', status: ''})
const rows = ref<any[]>([]);
const total = ref(0);
const loading = ref(false)
const cats = ref<any[]>([])
const adapters = ref<any[]>([])
const forms = ref<any[]>([])
const tenants = ref<any[]>([])
const dlg = ref(false)
const sel = ref<any[]>([])
const impDlg = ref(false);
const impBusy = ref(false);
const impFile = ref<File | null>(null)
const imp = reactive<any>({engine: '', key: ''})

function openImport() {
  impFile.value = null;
  imp.engine = '';
  imp.key = '';
  impDlg.value = true
}

function onFile(f: any) {
  impFile.value = f.raw
}

async function doImport() {
  if (!impFile.value) return
  impBusy.value = true
  try {
    const m: any = await bpm.modelImport(impFile.value, imp.engine || undefined, imp.key || undefined)
    ElMessage.success('已导入为草稿模型：' + m.name + '（' + m.engine + '/' + m.key + '）')
    impDlg.value = false
    router.push('/bpm/model/design/' + m.id)
  } catch { /* 拦截器已提示 */
  } finally {
    impBusy.value = false
  }
}

async function exportOne(row: any) {
  const blob = await bpm.modelExport(row.id)
  saveBlob(blob, row.key + '.bpmn')
}

async function exportZipSel() {
  const blob = await bpm.modelExportZip(sel.value.map((x: any) => x.id))
  saveBlob(blob, 'flowkit-models.zip')
}

const form = reactive<any>({
  id: 0,
  status: '',
  name: '',
  key: '',
  engine: 'flowable',
  tenantId: '',
  categoryId: undefined,
  formType: 'NORMAL',
  formId: undefined,
  formAdapterCode: '',
  remark: ''
})
const formTenants = computed(() => tenants.value.filter((t: any) => t.status === 1 && (t.domain === 'shared' || t.domain === form.engine)))

function onFormEngineChange() {
  if (form.tenantId && !formTenants.value.some((t: any) => t.code === form.tenantId)) form.tenantId = ''
}

function st(s: string) {
  return ({
    DRAFT: {t: 'info', l: '草稿'},
    DEPLOYED: {t: 'success', l: '已部署'},
    OFFLINE: {t: 'warning', l: '已下线'}
  } as any)[s] || {t: 'info', l: s}
}

function catName(id: number) {
  return cats.value.find((c: any) => c.id === id)?.name || '-'
}

async function load(p?: number) {
  if (p) q.page = p
  loading.value = true
  try {
    const d = await bpm.modelPage({
      page: q.page,
      size: q.size,
      keyword: q.keyword || undefined,
      engine: q.engine || undefined,
      status: q.status || undefined
    })
    rows.value = d.records;
    total.value = d.total
  } finally {
    loading.value = false
  }
}

function openForm(row?: any) {
  Object.assign(form, row ? {
    id: row.id,
    status: row.status || '',
    name: row.name,
    key: row.key,
    engine: row.engine,
    tenantId: row.tenantId || '',
    categoryId: row.categoryId,
    remark: row.remark,
    formType: row.formType || 'NORMAL',
    formId: row.formId,
    formAdapterCode: row.formAdapterCode || ''
  } : {
    id: 0,
    status: '',
    name: '',
    key: '',
    engine: 'flowable',
    tenantId: '',
    categoryId: undefined,
    formType: 'NORMAL',
    formId: undefined,
    formAdapterCode: '',
    remark: ''
  })
  dlg.value = true
}

async function save() {
  if (form.formType === 'CUSTOM' && !form.formAdapterCode) {
    ElMessage.warning('CUSTOM 必须选择适配器');
    return
  }
  await bpm.modelUpdate(form.id, {
    name: form.name, tenantId: form.tenantId || '', categoryId: form.categoryId, remark: form.remark,
    formType: form.formType, formId: form.formType === 'CUSTOM' ? null : form.formId,
    formAdapterCode: form.formType === 'CUSTOM' ? form.formAdapterCode : ''
  })
  ElMessage.success('已保存');
  dlg.value = false;
  load()
}

async function createAndDesign() {
  if (!form.name || !form.key) {
    ElMessage.warning('名称与标识必填');
    return
  }
  if (form.formType === 'CUSTOM' && !form.formAdapterCode) {
    ElMessage.warning('CUSTOM 必须选择适配器');
    return
  }
  const m = await bpm.modelCreate({
    key: form.key,
    name: form.name,
    engine: form.engine,
    tenantId: form.tenantId || '',
    categoryId: form.categoryId,
    remark: form.remark,
    formType: form.formType,
    formId: form.formType === 'CUSTOM' ? null : form.formId,
    formAdapterCode: form.formType === 'CUSTOM' ? form.formAdapterCode : null
  })
  ElMessage.success('已建档')
  router.push('/bpm/model/design/' + m.id)
}

async function deploy(row: any) {
  await ElMessageBox.confirm('部署「' + row.name + '」？新版本将自动挂起旧版本（在途实例不受影响）', '部署发布', {type: 'warning'})
  const d = await bpm.modelDeploy(row.id)
  ElMessage.success('部署成功 v' + d.version + ' → ' + d.definitionId)
  load()
}

async function validate(row: any) {
  const r = await bpm.modelValidate(row.id)
  const es = r.errors || [];
  const ws = r.warnings || []
  if (!es.length && !ws.length) ElMessage.success('校验通过，0 错误 0 警告')
  else ElMessageBox.alert(
      [
        es.map((e: any) => '错误：' + (typeof e === 'string' ? e : ('行' + (e.line ?? '-') + ' ' + e.message))).join('<br>'),
        ws.map((w: any) => '警告：' + (typeof w === 'string' ? w : w.message)).join('<br>')
      ].filter(Boolean).join('<br>'),
      '校验结果', {dangerouslyUseHTMLString: true, confirmButtonText: '知道了'})
}

async function del(row: any) {
  await ElMessageBox.confirm('删除模型「' + row.name + '」？（已部署定义快照保留，ADR-0013）', '确认', {type: 'warning'})
  await bpm.modelDelete(row.id);
  ElMessage.success('已删除');
  load()
}

onMounted(async () => {
  if (typeof route.query.kw === 'string' && route.query.kw) q.keyword = route.query.kw
  cats.value = await bpm.categoryList({status: 1})
  try {
    adapters.value = await bpm.adapterEnabled()
  } catch {
    adapters.value = []
  }
  try {
    forms.value = await bpm.formAll()
  } catch {
    forms.value = []
  }
  try {
    const [{tenantList}, {useAuthStore}] = await Promise.all([import('@/api/system'), import('@/stores/auth')])
    if (useAuthStore().hasPerm('system:tenant:list')) tenants.value = await tenantList()
  } catch {
    tenants.value = []
  }
  load()
})
</script>