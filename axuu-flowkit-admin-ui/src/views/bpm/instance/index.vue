<template>
  <div class="ff-head">
    <div><h2>流程实例</h2>
      <p class="desc">全量实例运维（运行中 + 已完结）· 轨迹叠加 / 变量 / 迁移 / 钩子留痕</p></div>
    <div class="spacer"></div>
  </div>
  <div class="page-card">
    <div class="toolbar">
      <el-radio-group v-model="engine" @change="search">
        <el-radio-button value="camunda">Camunda</el-radio-button>
        <el-radio-button value="flowable">Flowable</el-radio-button>
      </el-radio-group>
      <el-radio-group v-model="status" @change="search">
        <el-radio-button value="all">全部</el-radio-button>
        <el-radio-button value="running">运行中</el-radio-button>
        <el-radio-button value="finished">已完结</el-radio-button>
      </el-radio-group>
      <el-input v-model="keyword" placeholder="按流程/实例ID/单号过滤" clearable style="width:240px"
                @keyup.enter="search" @clear="search"/>
      <div class="spacer"/>
      <el-button type="primary" plain @click="load">刷新</el-button>
    </div>
    <el-table :data="rows" border v-loading="loading">
      <el-table-column prop="name" label="流程" width="170" show-overflow-tooltip/>
      <el-table-column prop="processInstanceId" label="实例 ID" min-width="230" show-overflow-tooltip/>
      <el-table-column prop="startUser" label="发起人" width="110"/>
      <el-table-column prop="businessKey" label="业务单号" width="130" show-overflow-tooltip/>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag v-if="row.suspended" size="small" type="danger">挂起</el-tag>
          <el-tag v-else-if="row.running" size="small" type="warning">运行中</el-tag>
          <el-tag v-else-if="row.status === 'CANCELLED'" size="small" type="danger">已撤销</el-tag>
          <el-tag v-else size="small" type="success">已完结</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="startTime" label="开始时间" width="175">
        <template #default="{ row }">{{ fmtTime(row.startTime) }}</template>
      </el-table-column>
      <el-table-column prop="endTime" label="结束时间" width="175">
        <template #default="{ row }">{{ fmtTime(row.endTime) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="150" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="open(row)">详情/追踪</el-button>
          <el-button v-if="row.running" link type="warning" v-perm="'bpm:instance:migrate'" @click="openMig(row)">迁移</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-empty v-if="!rows.length && !loading" description="该引擎暂无匹配流程实例"/>
    <div class="pager" style="margin-top:10px">
      <el-pagination background layout="total, prev, pager, next" :total="total" v-model:current-page="page"
                     @change="load"/>
      <el-text v-if="truncated" type="warning" size="small">仅统计最近 {{ windowCap }} 条，请用过滤缩小范围</el-text>
    </div>

    <el-drawer v-model="dr" :title="'实例 · ' + (curPid || '')" :size="isMobile ? '100%' : '860px'" destroy-on-close>
      <el-tabs v-model="dtab">
        <el-tab-pane label="流转图" name="flow">
          <Viewer v-if="snapXml" :xml="snapXml" :activities="trace?.activities"/>
          <el-text v-else type="info">加载中…（无快照时说明该实例非 admin 部署）</el-text>
          <div v-if="trace" style="margin-top:8px">
            <el-tag size="small" :type="trace.running ? 'warning' : 'success'">{{
                trace.running ? '运行中' : '已办结'
              }}
            </el-tag>
            <el-tag size="small" effect="plain" style="margin-left:6px">{{ trace.processName }}</el-tag>
            <el-tag size="small" effect="plain" style="margin-left:6px">发起：{{ trace.startUser || '-' }}</el-tag>
          </div>
          <div v-if="trace" style="margin-top:10px">
            <el-button size="small" v-perm="'bpm:instance:print'" @click="printPreview">打印预览</el-button>
            <el-button size="small" v-perm="'bpm:instance:print'" @click="exportPdf">导出 PDF</el-button>
          </div>
        </el-tab-pane>
        <el-tab-pane label="在办任务" name="tasks">
          <el-table :data="activeTasks" border size="small">
            <el-table-column prop="name" label="任务名" min-width="150"/>
            <el-table-column prop="taskDefinitionKey" label="节点 ID" width="150" show-overflow-tooltip/>
            <el-table-column label="当前处理人" width="130">
              <template #default="{ row }">{{ row.assignee || '待认领' }}</template>
            </el-table-column>
            <el-table-column prop="createTime" label="到达时间" width="175">
              <template #default="{ row }">{{ fmtTime(row.createTime) }}</template>
            </el-table-column>
            <el-table-column label="操作" width="120" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" size="small" v-perm="'bpm:task:handle'" @click="openReassign(row)">
                  改派/转办
                </el-button>
              </template>
            </el-table-column>
          </el-table>
          <el-empty v-if="!activeTasks.length" :image-size="50" description="当前无在办人工任务"/>
        </el-tab-pane>
        <el-tab-pane label="变量" name="vars">
          <el-table :data="varRows" border size="small">
            <el-table-column prop="name" label="名称" width="220"/>
            <el-table-column prop="type" label="类型" width="120"/>
            <el-table-column prop="value" label="值" show-overflow-tooltip/>
            <el-table-column label="操作" width="150">
              <template #default="{ row }">
                <el-button link type="primary" size="small" v-perm="'bpm:instance:variable'" @click="editVar(row)">改
                </el-button>
                <el-button link type="danger" size="small" v-perm="'bpm:instance:variable'" @click="delVar(row)">删
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
        <el-tab-pane label="意见轨迹" name="comments">
          <el-timeline>
            <el-timeline-item v-for="(a, i) in trace?.activities || []" :key="'a' + i" :timestamp="fmtTime(a.startTime)"
                              placement="top">
              <b>{{ a.activityName || a.activityId }}</b>
              <el-tag size="small" effect="plain" style="margin-left:6px">{{ a.activityType }}</el-tag>
              <div style="color:var(--color-ink-subtle);font-size:12px">办理人 {{ a.assignee || '-' }} ｜
                {{ a.endTime ? '已办结（' + dur(a) + '）' : '在办' }}
              </div>
            </el-timeline-item>
            <el-timeline-item v-for="(cm, i) in trace?.comments || []" :key="'c' + i" :timestamp="cm.time"
                              placement="top" type="warning">
              <el-tag size="small" type="warning">{{ cm.type }}</el-tag>
              {{ cm.user }}：{{ cm.message }}
            </el-timeline-item>
          </el-timeline>
        </el-tab-pane>
        <el-tab-pane label="钩子留痕" name="hooks">
          <el-table :data="hooks" border size="small">
            <el-table-column prop="hookType" label="类型" width="110"/>
            <el-table-column prop="activityId" label="节点" width="140"/>
            <el-table-column prop="result" label="结果" show-overflow-tooltip/>
            <el-table-column prop="createdAt" label="时间" width="175">
              <template #default="{ row }">{{ fmtTime(row.createdAt) }}</template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-drawer>

    <el-dialog v-model="reassignDlg" :title="'改派/转办 · ' + (reassignTask?.name || '')" width="400px">
      <el-select v-model="reassignTo" filterable allow-create default-first-option :loading="engUserLoading"
                 placeholder="选择或输入目标引擎处理人账号" style="width:100%">
        <el-option v-for="u in engUsers" :key="u.username" :label="userLabel(u)" :value="u.username"/>
      </el-select>
      <template #footer>
        <el-button @click="reassignDlg = false">取消</el-button>
        <el-button type="primary" :loading="reassignBusy" @click="doReassign">确认改派</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="md" title="实例迁移向导" width="720px">
      <el-form inline size="small">
        <el-form-item label="目标定义版本">
          <el-select v-model="migTarget" filterable style="width:340px">
            <el-option v-for="d in migCandidates" :key="d.definitionId"
                       :label="d.name + ' [' + d.engine + ' v' + d.version + ']'" :value="d.definitionId"/>
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="previewMig">预览差异</el-button>
        </el-form-item>
      </el-form>
      <template v-if="mp">
        <el-alert :type="mp.unmappedCurrentActivities.length ? 'error' : 'success'" :closable="false"
                  style="margin-bottom:10px"
                  :title="'模式：' + mp.mode + '；未映射在办节点：' + (mp.unmappedCurrentActivities.join(', ') || '无')"/>
        <el-table :data="mp.mappings" border size="small" max-height="300">
          <el-table-column prop="from" label="源节点" width="220"/>
          <el-table-column label="目标节点（改选即覆盖自动映射）">
            <template #default="{ row }">
              <el-select v-model="row.to" size="small" clearable placeholder="未映射">
                <el-option v-for="t in targetNodes" :key="t" :label="t" :value="t"/>
              </el-select>
            </template>
          </el-table-column>
          <el-table-column label="在办" width="80">
            <template #default="{ row }">
              <el-tag v-if="row.current" size="small" type="warning">在办</el-tag>
            </template>
          </el-table-column>
        </el-table>
      </template>
      <template #footer>
        <el-button @click="md=false">取消</el-button>
        <el-button type="primary" :disabled="!mp" :loading="migBusy" @click="runMig">执行迁移</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import {computed, onMounted, ref} from 'vue'
import {isMobile} from '@/utils/device'
import {useRoute} from 'vue-router'
import {ElMessage, ElMessageBox} from 'element-plus'
import * as bpm from '@/api/bpm'
import * as sys from '@/api/system'
import Viewer from '@/components/bpmn/viewer.vue'
import {saveBlob} from '@/utils/download'
import {fmtTime} from '@/utils/time'

const route = useRoute()
const engine = ref((route.query.engine as string) || 'camunda')
const status = ref('all')
const keyword = ref('')
const page = ref(1);
const size = 10;
const total = ref(0);
const truncated = ref(false);
const windowCap = ref(500)
const rows = ref<any[]>([]);
const loading = ref(false)
const dr = ref(false);
const dtab = ref('flow');
const curPid = ref('')
const trace = ref<any>(null);
const snapXml = ref('');
const varRows = ref<any[]>([]);
const hooks = ref<any[]>([])
const activeTasks = ref<any[]>([])
const reassignDlg = ref(false);
const reassignTask = ref<any>(null);
const reassignTo = ref('');
const reassignBusy = ref(false)
const engUsers = ref<any[]>([]);
const engUserLoading = ref(false)

function userLabel(u: any) {
  const base = u.nickname ? `${u.nickname}（${u.username}）` : u.username
  return u.deptCode ? `${base} · ${u.deptCode}` : base
}

async function openReassign(t: any) {
  reassignTask.value = t;
  reassignTo.value = t.assignee || '';
  reassignDlg.value = true
  engUsers.value = [];
  engUserLoading.value = true
  try {
    const list = await sys.directoryUsers('', 200)
    engUsers.value = Array.isArray(list) ? list : []
  } catch {
    engUsers.value = []
  } finally {
    engUserLoading.value = false
  }
}

async function doReassign() {
  if (!reassignTo.value) {
    ElMessage.warning('请选择或输入处理人账号');
    return
  }
  reassignBusy.value = true
  try {
    await bpm.taskTransfer(engine.value, reassignTask.value.taskId, reassignTo.value)
    ElMessage.success('已改派给 ' + reassignTo.value)
    reassignDlg.value = false
    await open({processInstanceId: curPid.value})
  } finally {
    reassignBusy.value = false
  }
}

const md = ref(false);
const migTarget = ref('');
const mp = ref<any>(null);
const migBusy = ref(false)
const migCandidates = ref<any[]>([]);
const curRow = ref<any>(null)
const targetNodes = computed(() => (mp.value?.mappings || []).map((m: any) => m.to).filter(Boolean).concat(mp.value?.targetActivityIds || []))

function dur(a: any) {
  const ms = a.durationInMillis || 0;
  return ms > 3600000 ? Math.round(ms / 3600000) + 'h' : ms > 60000 ? Math.round(ms / 60000) + 'm' : Math.round(ms / 1000) + 's'
}

function search() {
  page.value = 1;
  load()
}

async function load() {
  loading.value = true
  try {
    const p = await bpm.runningList(engine.value, {page: page.value, size, keyword: keyword.value || undefined, status: status.value}) || {}
    rows.value = p.records || [];
    total.value = p.total || 0;
    truncated.value = !!p.truncated;
    windowCap.value = p.window || 500
  } finally {
    loading.value = false
  }
}

async function printPreview() {
  const b = await bpm.instancePrintHtml(engine.value, curPid.value)
  const u = URL.createObjectURL(b)
  window.open(u, '_blank')
  setTimeout(() => URL.revokeObjectURL(u), 60000)
}

async function exportPdf() {
  const b = await bpm.instancePrintPdf(engine.value, curPid.value)
  saveBlob(b, '审批单-' + curPid.value.slice(0, 8) + '.pdf')
}

async function open(row: any) {
  curPid.value = row.processInstanceId;
  dr.value = true;
  dtab.value = 'flow'
  trace.value = null;
  snapXml.value = '';
  varRows.value = [];
  hooks.value = [];
  activeTasks.value = []
  try {
    const ts = await bpm.instanceActiveTasks(engine.value, row.processInstanceId)
    activeTasks.value = Array.isArray(ts) ? ts : []
  } catch {
  }
  trace.value = await bpm.instanceTrace(engine.value, row.processInstanceId)
  if (trace.value?.definitionId) {
    const def = await bpm.definitionGet(trace.value.definitionId)
    snapXml.value = def?.modelXml || ''
  }
  try {
    const v = await bpm.instanceVars(engine.value, row.processInstanceId)
    const list = Array.isArray(v) ? v : (v?.data || [])
    varRows.value = list.map((x: any) => ({
      name: x.name,
      type: x.type,
      value: typeof x.value === 'object' ? JSON.stringify(x.value) : String(x.value)
    }))
  } catch {
  }
  try {
    hooks.value = await bpm.hookLogs({engine: engine.value, processInstanceId: row.processInstanceId, limit: 50})
  } catch {
  }
}

async function editVar(row: any) {
  const {value} = await ElMessageBox.prompt('新值', '改变量 ' + row.name, {inputValue: row.value})
  await bpm.instancePutVars(engine.value, curPid.value, {[row.name]: value})
  ElMessage.success('已更新');
  open({processInstanceId: curPid.value})
}

async function delVar(row: any) {
  await ElMessageBox.confirm('删除变量 ' + row.name + '？', '确认', {type: 'warning'})
  await bpm.instanceDelVar(engine.value, curPid.value, row.name)
  ElMessage.success('已删除');
  open({processInstanceId: curPid.value})
}

async function openMig(row: any) {
  curRow.value = row;
  md.value = true;
  mp.value = null;
  migTarget.value = ''
  const p = await bpm.definitionPage({page: 1, size: 100, engine: engine.value, keyword: ''})
  migCandidates.value = (p.records || []).filter((d: any) => d.definitionId !== row.definitionId)
}

async function previewMig() {
  if (!migTarget.value) {
    ElMessage.warning('先选目标版本');
    return
  }
  try {
    mp.value = await bpm.migrationPreview(engine.value, curRow.value.processInstanceId, migTarget.value)
  } catch {
  }
}

async function runMig() {
  if (!mp.value) return
  const mapped = mp.value.mappings.filter((m: any) => m.to && (m.to !== m.from || mp.value.mode === 'engine-generated'))
      .map((m: any) => ({from: m.from, to: m.to}))
  const missing = mp.value.unmappedCurrentActivities.filter((c: string) => !mapped.some((m: any) => m.from === c))
  if (missing.length) {
    ElMessage.error('仍有在办节点未映射：' + missing.join(', '));
    return
  }
  migBusy.value = true
  try {
    await bpm.migrationRun(engine.value, curRow.value.processInstanceId, migTarget.value, mapped)
    ElMessage.success('迁移完成，实例已挂新版本')
    md.value = false;
    load()
    if (dr.value) open({processInstanceId: curRow.value.processInstanceId})
  } finally {
    migBusy.value = false
  }
}

onMounted(async () => {
  const qpid = route.query.pid as string
  if (qpid) keyword.value = qpid // pid 深链：后端 keyword 过滤命中后自动开抽屉
  await load()
  if (qpid) {
    let hit = rows.value.find((r: any) => r.processInstanceId === qpid)
    if (!hit && !route.query.engine) {
      engine.value = engine.value === 'flowable' ? 'camunda' : 'flowable'
      await load()
      hit = rows.value.find((r: any) => r.processInstanceId === qpid)
    }
    if (hit) await open(hit)
  }
})
</script>