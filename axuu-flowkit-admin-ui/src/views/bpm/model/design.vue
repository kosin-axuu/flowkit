<template>
  <div class="design-root" v-loading="boot">
    <div class="head">
      <el-button text @click="$router.back()">← 返回</el-button>
      <b>{{ model.name }}</b>
      <el-tag size="small" :type="model.engine === 'camunda' ? 'warning' : 'primary'" effect="plain">{{
          model.engine
        }}
      </el-tag>
      <el-tag size="small" effect="plain">key: {{ model.key }}</el-tag>
      <div class="spacer"/>
      <el-button v-if="sel?.isUserTask" type="warning" plain @click="urge">加超时催办</el-button>
      <el-button v-perm="'bpm:model:update'" :loading="busy" @click="doValidate">校验</el-button>
      <el-button v-perm="'bpm:model:deploy'" type="warning" plain :loading="busy" @click="doDeploy">部署发布</el-button>
      <el-button v-perm="'bpm:model:update'" type="primary" :loading="busy" @click="save">保存</el-button>
    </div>
    <div class="body">
      <div class="canvas-col">
        <Designer v-if="!boot" ref="dRef" :xml="model.bpmnXml || ''" :engine="model.engine" @selection="sel = $event"/>
      </div>
      <div class="props">
        <h4>属性面板</h4>
        <template v-if="sel">
          <el-descriptions :column="1" size="small" border style="margin-bottom:12px">
            <el-descriptions-item label="元素">{{ sel.type }}</el-descriptions-item>
            <el-descriptions-item label="编号">{{ sel.id }}</el-descriptions-item>
          </el-descriptions>
          <el-form label-position="top" size="small">
            <el-form-item label="名称">
              <el-input v-model="props.name" @change="apply"/>
            </el-form-item>
            <template v-if="sel.isUserTask">
              <el-form-item label="办理人策略（StrategyTranslator 对齐）">
                <el-select v-model="props.strategy" style="width:100%" @change="apply">
                  <el-option label="— 原生属性（不翻译）—" value=""/>
                  <el-option v-for="a in assignOpts" :key="a.code" :label="a.label" :value="a.code"/>
                </el-select>
              </el-form-item>
              <el-form-item v-if="props.strategy === 'ROLE'" label="引擎角色编码">
                <el-select v-model="props.param" style="width:100%" filterable allow-create default-first-option
                           placeholder="选择或输入目标引擎角色编码" @change="apply">
                  <el-option v-for="r in roleOpts" :key="r.code" :label="r.name + '（' + r.code + '）'" :value="r.code"/>
                </el-select>
              </el-form-item>
              <el-form-item v-else-if="props.strategy === 'USER'" label="引擎账号（逗号分隔）">
                <el-input v-model="props.param" placeholder="如 zhangsan,lisi" @change="apply"/>
              </el-form-item>
              <el-form-item v-else-if="props.strategy === 'DEPT'" label="引擎部门编码">
                <el-select v-model="props.param" style="width:100%" filterable allow-create default-first-option
                           placeholder="选择或输入目标引擎部门编码" @change="apply">
                  <el-option v-for="d in deptOpts" :key="d.code" :label="d.name + '（' + d.code + '）'" :value="d.code"/>
                </el-select>
              </el-form-item>
              <el-form-item v-else-if="props.strategy === 'FORM_USER'" label="表单字段名（流程变量，存被选人账号）">
                <el-input v-model="props.param" placeholder="如 approver" @change="apply"/>
              </el-form-item>
              <el-form-item v-else-if="props.strategy" label="参数（运行时策略留空）">
                <el-input v-model="props.param" disabled/>
              </el-form-item>
              <el-divider style="margin:10px 0"/>
              <el-form-item label="抄送策略（办结时抄送 M13）">
                <el-select v-model="props.ccStrategy" style="width:100%" clearable placeholder="— 不抄送 —"
                           @change="apply">
                  <el-option v-for="a in ccOpts" :key="a.code" :label="a.label" :value="a.code"/>
                </el-select>
              </el-form-item>
              <el-form-item v-if="props.ccStrategy === 'ROLE'" label="引擎角色编码">
                <el-select v-model="props.ccParam" style="width:100%" filterable allow-create default-first-option
                           placeholder="选择或输入目标引擎角色编码" @change="apply">
                  <el-option v-for="r in roleOpts" :key="r.code" :label="r.name + '（' + r.code + '）'" :value="r.code"/>
                </el-select>
              </el-form-item>
              <el-form-item v-else-if="props.ccStrategy === 'DEPT'" label="引擎部门编码">
                <el-select v-model="props.ccParam" style="width:100%" filterable allow-create default-first-option
                           placeholder="选择或输入目标引擎部门编码" @change="apply">
                  <el-option v-for="d in deptOpts" :key="d.code" :label="d.name + '（' + d.code + '）'" :value="d.code"/>
                </el-select>
              </el-form-item>
              <el-form-item v-else-if="props.ccStrategy === 'USER'" label="账号（逗号分隔）">
                <el-input v-model="props.ccParam" placeholder="如 zhang,li" @change="apply"/>
              </el-form-item>
              <el-button v-if="model.formId" size="small" type="primary" plain style="width:100%;margin-top:4px"
                         @click="openFp">字段权限矩阵（M14）
              </el-button>
              <div v-else class="hint" style="margin-top:4px">模型未绑定表单，绑定后可配置字段权限</div>
            </template>
            <el-form-item v-if="sel.isServiceTask && sel.delegate" label="Delegate">
              <el-text type="warning">{{ sel.delegate }}</el-text>
            </el-form-item>
          </el-form>
        </template>
        <el-empty v-else :image-size="60" description="点击画布元素编辑属性"/>
        <el-divider/>
        <p class="hint">策略=ROLE/DEPT/USER 部署期自动展开；START_USER_DEPT_LEADER 监听器即时派单；FORM_USER
          在发起事务提交后由调度器读表单变量指派（bpm_deferred_assign）。跨引擎属性会被后端拦截。</p>
        <el-dialog v-model="fpDlg" :title="'字段权限 · ' + (fpAct || '')" width="560px">
          <p class="hint" style="margin:0 0 10px">可写=随表单提交；只读=展示不可改；必填=可写且缺失被服务端拒绝；隐藏=办理人不可见且提交被服务端丢弃（防绕过在
            admin 裁剪）。</p>
          <el-table :data="fpRows" size="small" border>
            <el-table-column prop="label" label="字段" min-width="150"/>
            <el-table-column prop="field" label="变量名" width="130"/>
            <el-table-column label="权限" width="150">
              <template #default="{ row }">
                <el-select v-model="row.level" style="width:120px">
                  <el-option v-for="l in fpLevels" :key="l.code" :label="l.label" :value="l.code"/>
                </el-select>
              </template>
            </el-table-column>
          </el-table>
          <template #footer>
            <el-button @click="fpDlg = false">取消</el-button>
            <el-button type="primary" :loading="fpBusy" @click="saveFp">保存权限</el-button>
          </template>
        </el-dialog>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import {computed, onMounted, reactive, ref, watch} from 'vue'
import {useRoute} from 'vue-router'
import {ElMessage, ElMessageBox} from 'element-plus'
import Designer from '@/components/bpmn/designer.vue'
import * as bpm from '@/api/bpm'
import * as sys from '@/api/system'
import {useCapStore} from '@/stores/capability'

const route = useRoute()
const id = Number(route.params.id)
const dRef = ref<any>()
const boot = ref(true)
const busy = ref(false)
const model = ref<any>({})
const sel = ref<any>(null)
const props = reactive({name: '', strategy: '', param: '', ccStrategy: '', ccParam: ''})
const fpDlg = ref(false);
const fpAct = ref('');
const fpRows = ref<any[]>([]);
const fpBusy = ref(false)
const fpAll = ref<Record<string, Record<string, string>>>({})
const roleOpts = ref<any[]>([]);
const deptOpts = ref<any[]>([])
const cap = useCapStore()
const assignOpts = computed(() => cap.of('assign').length ? cap.of('assign') : [
  {code: 'ROLE', label: '角色（部署期展开为候选组）'}, {code: 'DEPT', label: '部门（dept 候选组）'},
  {code: 'USER', label: '指定账号'}, {code: 'START_USER_DEPT_LEADER', label: '发起人部门负责人（运行时派单）'},
  {code: 'FORM_USER', label: '表单字段指定人（提交后派单）'}])
const ccOpts = computed(() => cap.of('cc').length ? cap.of('cc') : [
  {code: 'ROLE', label: '角色（该角色成员）'}, {code: 'DEPT', label: '部门（该部门人员）'}, {
    code: 'USER',
    label: '指定账号'
  }])
const fpLevels = computed(() => cap.of('fieldperm').length ? cap.of('fieldperm') : [
  {code: 'EDIT', label: '可写'}, {code: 'READ', label: '只读'}, {code: 'REQUIRED', label: '必填'}, {
    code: 'HIDDEN',
    label: '隐藏'
  }])

async function loadRefs() {
  try {
    const rs = await sys.roleAll()
    roleOpts.value = (Array.isArray(rs) ? rs : [])
        .map((r: any) => ({code: r.code, name: r.name || r.code}))
  } catch {
    roleOpts.value = []
  }
  try {
    const ds = await sys.deptTree()
    const flat: any[] = []
    const walk = (nodes: any[]) => {
      for (const n of nodes || []) {
        if (n.code) flat.push({code: n.code, name: n.name || n.code})
        if (Array.isArray(n.children)) walk(n.children)
      }
    }
    walk(Array.isArray(ds) ? ds : [])
    deptOpts.value = flat
  } catch {
    deptOpts.value = []
  }
}

async function open() {
  model.value = await bpm.modelGet(id)
  loadRefs()
  cap.load()
  boot.value = false
}

async function openFp() {
  if (!sel.value?.isUserTask) return
  fpAct.value = sel.value.id
  try {
    fpAll.value = model.value.fieldPerms ? JSON.parse(model.value.fieldPerms) : {}
  } catch {
    fpAll.value = {}
  }
  const fs = await bpm.formAll()
  const f = fs.find((x: any) => x.id === model.value.formId)
  let fields: any[] = []
  try {
    fields = JSON.parse(f?.fields || '[]')
  } catch {
    fields = []
  }
  const map = fpAll.value[fpAct.value] || {}
  fpRows.value = fields.map((fd: any) => ({
    field: fd.field,
    label: fd.label || fd.title || fd.field,
    level: map[fd.field] || 'EDIT'
  }))
  if (!fields.length) ElMessage.warning('绑定的表单还没有字段')
  fpDlg.value = true
}

async function saveFp() {
  fpBusy.value = true
  try {
    const map: Record<string, string> = {}
    fpRows.value.forEach(r => {
      if (r.level !== 'EDIT') map[r.field] = r.level
    })
    fpAll.value[fpAct.value] = map
    await bpm.modelSavePerms(id, fpAll.value)
    model.value.fieldPerms = JSON.stringify(fpAll.value)
    ElMessage.success('字段权限已保存（重新部署后对在途实例版本生效）')
    fpDlg.value = false
  } finally {
    fpBusy.value = false
  }
}

onMounted(open)

function syncForm() {
  if (!sel.value) return
  props.name = sel.value.name
  props.strategy = sel.value.strategy || ''
  props.param = sel.value.param || ''
  props.ccStrategy = sel.value.ccStrategy || ''
  props.ccParam = sel.value.ccParam || ''
}

watch(sel, syncForm)

async function apply() {
  if (!sel.value) return
  const patch: any = {name: props.name}
  if (sel.value.isUserTask) {
    patch.candidateStrategy = props.strategy
    patch.candidateParam = props.strategy ? props.param : ''
    patch.ccStrategy = props.ccStrategy
    patch.ccParam = props.ccStrategy ? props.ccParam : ''
  }
  await dRef.value.applyProps(sel.value.id, patch)
  ElMessage.success('属性已写入画布（记得保存）')
}

async function urge() {
  const {value} = await ElMessageBox.prompt('催办周期（ISO8601 重复：R2/PT15S 表示 15 秒一次共两次；生产建议 R3/PT1H）', '为节点 ' + sel.value.id + ' 加超时催办', {inputValue: 'R3/PT1H'})
  await dRef.value.addUrge(sel.value.id, value)
}

async function save() {
  busy.value = true
  try {
    const xml = await dRef.value.getXml()
    await bpm.modelSaveXml(id, xml)
    ElMessage.success('已保存')
  } finally {
    busy.value = false
  }
}

async function doValidate() {
  await save().catch(() => {
  })
  busy.value = true
  try {
    const r = await bpm.modelValidate(id)
    const es = r.errors || [];
    const ws = r.warnings || []
    if (!es.length && !ws.length) ElMessage.success('校验通过')
    else {
      const errHtml = es.map((e: any) => '错误：' + (typeof e === 'string' ? e : ('行' + (e.line ?? '-') + ' ' + e.message))).join('<br>')
      const warnHtml = ws.map((w: any) => '警告：' + (typeof w === 'string' ? w : w.message)).join('<br>')
      ElMessageBox.alert([errHtml, warnHtml].filter(Boolean).join('<br>'), '校验结果', {dangerouslyUseHTMLString: true})
    }
  } finally {
    busy.value = false
  }
}

async function doDeploy() {
  await save().catch(() => {
  })
  busy.value = true
  try {
    const d = await bpm.modelDeploy(id)
    const rep = (d.candidateReport || []).map((r: any) => r.activityId + ' → ' + r.action + (r.detail ? '（' + r.detail + '）' : '')).join('<br>')
    ElMessageBox.alert('部署成功：定义 ' + d.definitionId + '（v' + d.version + '）<br><br>策略翻译报告：<br>' + (rep || '（无人工节点）'), '发布完成', {dangerouslyUseHTMLString: true})
  } catch (e: any) { /* 拦截器已提示 */
  } finally {
    busy.value = false
  }
}
</script>

<style scoped>
.design-root {
  display: flex;
  flex-direction: column;
  height: calc(100vh - 90px);
  background: var(--color-surface-1);
  border: 1px solid var(--color-hairline);
  border-radius: var(--radius-lg);
  overflow: hidden;
}

.head {
  display: flex;
  gap: 10px;
  align-items: center;
  padding: 8px 14px;
  background: var(--color-surface-1);
  border-bottom: 1px solid var(--color-hairline);
}

.head b {
  color: var(--color-ink);
  font-weight: 600;
  font-size: 14px;
}

.head .spacer {
  flex: 1;
}

.body {
  flex: 1;
  display: flex;
  min-height: 0;
}

.canvas-col {
  flex: 1;
  min-width: 0;
}

.props {
  width: 300px;
  background: var(--color-surface-1);
  border-left: 1px solid var(--color-hairline);
  padding: 14px;
  overflow: auto;
}

.props h4 {
  margin: 0 0 12px;
  font-size: 13px;
  font-weight: 600;
  color: var(--color-ink);
}

.hint {
  color: var(--color-ink-subtle);
  font-size: 12px;
  line-height: 1.6;
}
</style>
