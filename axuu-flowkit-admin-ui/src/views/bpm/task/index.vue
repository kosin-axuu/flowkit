<template>
  <div class="ff-head">
    <div><h2>我的任务</h2>
      <p class="desc">办理 / 认领 / 转办 / 委派 / 加减签 / 催办</p></div>
    <div class="spacer"></div>
  </div>
  <div class="page-card">
    <el-tabs v-model="tab">
      <el-tab-pane label="我的待办" name="todo">
        <el-table v-if="!isMobile" :data="todos" border v-loading="loading">
          <el-table-column prop="engine" label="引擎" width="100">
            <template #default="{ row }">
              <el-tag size="small" effect="plain" :type="row.engine==='camunda'?'warning':'primary'">{{
                  row.engine
                }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="processName" label="流程名称" min-width="150" show-overflow-tooltip>
            <template #default="{ row }">{{ row.processName || '-' }}</template>
          </el-table-column>
          <el-table-column prop="name" label="节点名称" width="150"/>
          <el-table-column label="处理人" min-width="150">
            <template #default="{ row }">
              <template v-if="(row.handlers && row.handlers.length) || row.assignee">
                <div style="display:flex;flex-wrap:wrap;gap:4px;align-items:center">
                  <el-tag v-for="h in (row.handlers && row.handlers.length ? row.handlers : [row.assignee]).slice(0, 3)"
                          :key="h" size="small" effect="plain"
                          :type="String(h).startsWith('组:') ? 'info' : ''">{{ h }}
                  </el-tag>
                  <el-tooltip v-if="row.handlers && row.handlers.length > 3" :content="row.handlers.join('、')" placement="top">
                    <el-tag size="small" type="info">+{{ row.handlers.length - 3 }}</el-tag>
                  </el-tooltip>
                </div>
              </template>
              <span v-else>-</span>
            </template>
          </el-table-column>
          <el-table-column prop="processInstanceId" label="实例" width="210" show-overflow-tooltip/>
          <el-table-column label="发起人" width="110">
            <template #default="{ row }">{{ starterMap[row.processInstanceId] || '-' }}</template>
          </el-table-column>
          <el-table-column prop="createTime" label="到达时间" width="175">
            <template #default="{ row }">{{ fmtTime(row.createTime) }}</template>
          </el-table-column>
          <el-table-column label="状态" width="110">
            <template #default="{ row }">
              <el-tag v-if="row.assignee === auth.user?.username" size="small">已认领</el-tag>
              <el-tag v-else size="small" type="info">可认领</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" min-width="210">
            <template #default="{ row }">
              <el-button link type="primary" @click="openHandle(row)">办理</el-button>
              <el-button v-if="!row.assignee" link type="success" v-perm="'bpm:task:handle'" @click="doClaim(row)">
                认领
              </el-button>
              <el-button v-else-if="row.assignee === auth.user?.username" link v-perm="'bpm:task:handle'"
                         @click="unclaim(row)">取消认领
              </el-button>
            </template>
          </el-table-column>
        </el-table>

        <!-- M20 移动端卡片列表 -->
        <div v-else class="m-list" v-loading="loading">
          <div class="m-card" v-for="row in todos" :key="row.taskId">
            <div class="mc-head"><b>{{ row.name }}</b><span><el-tag size="small" effect="plain"
                                                                    :type="row.engine==='camunda'?'warning':'primary'">{{
                row.engine
              }}</el-tag>
              <el-tag size="small" :type="row.assignee === auth.user?.username ? '' : 'info'"
                      style="margin-left:6px">{{ row.assignee === auth.user?.username ? '已认领' : '可认领' }}</el-tag></span>
            </div>
            <div class="mc-sub">{{ row.processName || '-' }} · {{ starterMap[row.processInstanceId] || '-' }} · {{ fmtTime(row.createTime) }}</div>
            <div class="mc-acts">
              <el-button size="small" type="primary" @click="openHandle(row)">办理</el-button>
              <el-button v-if="!row.assignee" size="small" type="success" v-perm="'bpm:task:handle'"
                         @click="doClaim(row)">认领
              </el-button>
              <el-button v-else-if="row.assignee === auth.user?.username" size="small" v-perm="'bpm:task:handle'"
                         @click="unclaim(row)">取消认领
              </el-button>
            </div>
          </div>
          <el-empty v-if="!todos.length && !loading" :image-size="50" description="暂无待办"/>
        </div>
        <div class="pager" style="margin-top:10px">
          <el-pagination background layout="total, prev, pager, next" :total="tdTotal" v-model:current-page="tdPage"
                         @change="loadTodos"/>
          <el-text v-if="tdTrunc" type="warning" size="small">仅统计最近 {{ tdWindow }} 条，请处理或过滤缩小范围
          </el-text>
        </div>
      </el-tab-pane>

      <el-tab-pane label="已办" name="done">
        <el-table v-if="!isMobile" :data="dones" border v-loading="loading">
          <el-table-column prop="engine" label="引擎" width="100"/>
          <el-table-column prop="processName" label="流程名称" min-width="150" show-overflow-tooltip>
            <template #default="{ row }">{{ row.processName || '-' }}</template>
          </el-table-column>
          <el-table-column prop="name" label="节点名称" width="160"/>
          <el-table-column prop="taskDefinitionKey" label="节点" width="120"/>
          <el-table-column prop="endTime" label="办结时间" width="175">
            <template #default="{ row }">{{ fmtTime(row.endTime) }}</template>
          </el-table-column>
          <el-table-column label="" min-width="120">
            <template #default="{ row }">
              <el-button link type="primary" @click="$router.push({path: '/ops/instance', query: {engine: row.engine, pid: row.processInstanceId}})">
                看实例
              </el-button>
            </template>
          </el-table-column>
        </el-table>

        <div v-else class="m-list" v-loading="loading">
          <div class="m-card" v-for="row in dones" :key="row.taskId">
            <div class="mc-head"><b>{{ row.name }}</b>
              <el-tag size="small" effect="plain">{{ row.engine }}</el-tag>
            </div>
            <div class="mc-sub">{{ row.processName || '-' }} · {{ row.taskDefinitionKey }} · {{ fmtTime(row.endTime) }}</div>
            <div class="mc-acts">
              <el-button size="small" text type="primary"
                         @click="$router.push({path: '/ops/instance', query: {engine: row.engine, pid: row.processInstanceId}})">看实例
              </el-button>
            </div>
          </div>
          <el-empty v-if="!dones.length && !loading" :image-size="50" description="暂无已办"/>
        </div>
        <div class="pager" style="margin-top:10px">
          <el-pagination background layout="total, prev, pager, next" :total="dnTotal" v-model:current-page="dnPage"
                         @change="loadDones"/>
          <el-text v-if="dnTrunc" type="warning" size="small">仅统计最近 {{ dnWindow }} 条，请过滤缩小范围</el-text>
        </div>
      </el-tab-pane>

      <el-tab-pane label="我发起的" name="started">
        <el-table v-if="!isMobile" :data="started" border v-loading="loading">
          <el-table-column prop="processName" label="流程" width="160"/>
          <el-table-column prop="flowKey" label="标识" width="150" show-overflow-tooltip/>
          <el-table-column prop="engine" label="引擎" width="100"/>
          <el-table-column prop="processInstanceId" label="实例" min-width="200" show-overflow-tooltip/>
          <el-table-column prop="createdAt" label="发起时间" width="175">
            <template #default="{ row }">{{ fmtTime(row.createdAt) }}</template>
          </el-table-column>
          <el-table-column label="状态" width="100">
            <template #default="{ row }">
              <el-tag v-if="row.status === 'RUNNING'" size="small" type="warning">运行中</el-tag>
              <el-tag v-else-if="row.status === 'CANCELLED'" size="small" type="danger">已撤销</el-tag>
              <el-tag v-else-if="row.status === 'COMPLETED'" size="small" type="success">已完结</el-tag>
              <el-tag v-else size="small" type="info">-</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="220">
            <template #default="{ row }">
              <el-button link type="primary" @click="$router.push({path: '/ops/instance', query: {engine: row.engine, pid: row.processInstanceId}})">追踪
              </el-button>
              <el-button v-if="row.status === 'RUNNING'" link type="warning" v-perm="'bpm:task:withdraw'" @click="withdraw(row)">撤回</el-button>
              <el-button v-if="row.status === 'RUNNING'" link type="danger" v-perm="'bpm:instance:cancel'" @click="cancel(row)">撤销</el-button>
            </template>
          </el-table-column>
        </el-table>
        <div v-else class="m-list" v-loading="loading">
          <div class="m-card" v-for="row in started" :key="row.processInstanceId">
            <div class="mc-head"><b>{{ row.processName || row.flowKey }}</b>
              <span>
                <el-tag size="small" effect="plain">{{ row.engine }}</el-tag>
                <el-tag v-if="row.status === 'RUNNING'" size="small" type="warning" style="margin-left:6px">运行中</el-tag>
                <el-tag v-else-if="row.status === 'CANCELLED'" size="small" type="danger" style="margin-left:6px">已撤销</el-tag>
                <el-tag v-else-if="row.status === 'COMPLETED'" size="small" type="success" style="margin-left:6px">已完结</el-tag>
              </span>
            </div>
            <div class="mc-sub">{{ fmtTime(row.createdAt) }}</div>
            <div class="mc-acts">
              <el-button size="small" text type="primary"
                         @click="$router.push({path: '/ops/instance', query: {engine: row.engine, pid: row.processInstanceId}})">追踪
              </el-button>
              <el-button v-if="row.status === 'RUNNING'" size="small" text type="warning" v-perm="'bpm:task:withdraw'" @click="withdraw(row)">撤回
              </el-button>
              <el-button v-if="row.status === 'RUNNING'" size="small" text type="danger" v-perm="'bpm:instance:cancel'" @click="cancel(row)">撤销
              </el-button>
            </div>
          </div>
          <el-empty v-if="!started.length && !loading" :image-size="50" description="暂无发起记录"/>
        </div>
        <div class="pager" style="margin-top:10px">
          <el-pagination background layout="total, prev, pager, next" :total="stTotal" v-model:current-page="stPage"
                         @change="loadStarted"/>
        </div>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="hd" :title="'办理 · ' + (cur?.name || '')" width="600px" :fullscreen="isMobile"
               :close-on-click-modal="false">
      <FormRender v-if="fields.length" :fields="fields" :model="values" :perms="perms"/>
      <el-form label-width="115px" size="default">
        <el-form-item label="意见">
          <el-input v-model="message" type="textarea" :rows="2" placeholder="审批意见（办结/退回会落进轨迹）"/>
        </el-form-item>
        <el-form-item label="下节点处理人">
          <el-select v-model="nextAssignees" multiple filterable allow-create default-first-option clearable
                     :loading="userLoading" placeholder="可选：留空按流程图默认；单选直派，多选候选（查目标引擎人员）"
                     style="width:100%">
            <el-option v-for="u in userOpts" :key="u.username" :label="userLabel(u)" :value="u.username"/>
          </el-select>
        </el-form-item>
      </el-form>
      <el-divider content-position="left">加签协作</el-divider>
      <div style="display:flex;gap:8px;flex-wrap:wrap;align-items:center">
        <el-select v-model="signUsers" multiple filterable allow-create default-first-option :loading="userLoading"
                   placeholder="加签人（查目标引擎人员）" size="small" style="width:240px">
          <el-option v-for="u in userOpts" :key="u.username" :label="userLabel(u)" :value="u.username"/>
        </el-select>
        <el-button size="small" v-perm="'bpm:task:sign'" @click="sign('before')">前加签</el-button>
        <el-button size="small" v-perm="'bpm:task:sign'" @click="sign('after')">后加签</el-button>
        <el-button size="small" plain @click="loadSigns">子任务({{ signs.length }})</el-button>
      </div>
      <el-table v-if="signs.length" :data="signs" size="small" border style="margin-top:8px">
        <el-table-column prop="assignee" label="加签人" width="110"/>
        <el-table-column prop="type" label="型" width="80"/>
        <el-table-column prop="status" label="状态" width="90"/>
        <el-table-column label="操作" width="90">
          <template #default="{ row }">
            <el-button v-if="row.status==='PENDING'" link type="danger" size="small" @click="removeSign(row)">减签
            </el-button>
          </template>
        </el-table-column>
      </el-table>
      <template #footer>
        <div style="display:flex;gap:8px;flex-wrap:wrap;justify-content:flex-end">
          <el-button v-perm="'bpm:task:handle'" @click="doUrge">催办</el-button>
          <el-button v-perm="'bpm:task:handle'" @click="assignDlg = true">转办/委派</el-button>
          <el-button v-perm="'bpm:task:return'" @click="openReturn">退回</el-button>
          <el-button @click="hd = false">关闭</el-button>
          <el-button type="success" v-perm="'bpm:task:handle'" @click="complete(true)">同意办结</el-button>
          <el-button type="danger" v-perm="'bpm:task:handle'" @click="complete(false)">驳回</el-button>
        </div>
      </template>
    </el-dialog>

    <el-dialog v-model="assignDlg" title="转办 / 委派" width="380px">
      <el-select v-model="assignTo" filterable allow-create default-first-option :loading="userLoading"
                 placeholder="选择或输入目标引擎账号" style="width:100%">
        <el-option v-for="u in userOpts" :key="u.username" :label="userLabel(u)" :value="u.username"/>
      </el-select>
      <template #footer>
        <el-button @click="assignDlg=false">取消</el-button>
        <el-button type="warning" @click="doAssign('delegate')">委派（办完归还我）</el-button>
        <el-button type="primary" @click="doAssign('transfer')">转办（不归我）</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="retDlg" title="退回目标节点" width="400px">
      <el-select v-model="retKey" placeholder="选择目标节点（后端 BFS 正向可达校验）" style="width:100%">
        <el-option v-for="n in userNodes" :key="n.id" :label="n.name + '（' + n.id + '）'" :value="n.id"/>
      </el-select>
      <template #footer>
        <el-button @click="retDlg=false">取消</el-button>
        <el-button type="danger" @click="doReturn">确认退回</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import {onMounted, reactive, ref} from 'vue'
import {useRoute} from 'vue-router'
import {ElMessage, ElMessageBox} from 'element-plus'
import * as bpm from '@/api/bpm'
import * as sys from '@/api/system'
import {useAuthStore} from '@/stores/auth'
import FormRender from '@/components/form/FormRender.vue'
import {isMobile} from '@/utils/device'
import {fmtTime} from '@/utils/time'

const auth = useAuthStore()
const route = useRoute()
const tab = ref((route.query.tab as string) || 'todo')
const todos = ref<any[]>([]);
const dones = ref<any[]>([]);
const started = ref<any[]>([])
const tdPage = ref(1);
const tdTotal = ref(0);
const tdTrunc = ref(false);
const tdWindow = ref(500)
const dnPage = ref(1);
const dnTotal = ref(0);
const dnTrunc = ref(false);
const dnWindow = ref(500)
const stPage = ref(1);
const stTotal = ref(0)
const loading = ref(false)
const userOpts = ref<any[]>([]);
const userLoading = ref(false)
const starterMap = ref<Record<string, string>>({})
const hd = ref(false);
const cur = ref<any>(null)
const fields = ref<any[]>([]);
const values = reactive<any>({});
const perms = ref<Record<string, string>>({})
const message = ref('');
const nextAssignees = ref<string[]>([])
const signUsers = ref<string[]>([]);
const signs = ref<any[]>([])
const assignDlg = ref(false);
const assignTo = ref('')
const retDlg = ref(false);
const retKey = ref('');
const userNodes = ref<any[]>([])

function msg(s: string) {
  ElMessage.success(s)
}

function userLabel(u: any) {
  const base = u.nickname ? `${u.nickname}（${u.username}）` : u.username
  return u.deptCode ? `${base} · ${u.deptCode}` : base
}

async function loadEngineUsers(_engine: string) {
  userOpts.value = []
  userLoading.value = true
  try {
    const list = await sys.directoryUsers('', 200)
    userOpts.value = Array.isArray(list) ? list : []
  } catch {
    userOpts.value = []
  } finally {
    userLoading.value = false
  }
}

async function loadTodos() {
  loading.value = true
  try {
    const p = await bpm.todoList({page: tdPage.value, size: 10}) || {}
    todos.value = p.records || [];
    tdTotal.value = p.total || 0;
    tdTrunc.value = !!p.truncated;
    tdWindow.value = p.window || 500
  } finally {
    loading.value = false
  }
}

async function loadDones() {
  const p = await bpm.doneList({page: dnPage.value, size: 10}) || {}
  dones.value = p.records || [];
  dnTotal.value = p.total || 0;
  dnTrunc.value = !!p.truncated;
  dnWindow.value = p.window || 500
}

async function loadAll() {
  await loadTodos()
  await loadDones()
  await loadStarted()
  bpm.myStarted({page: 1, size: 100}).then(p => {
    (p.records || []).forEach((r: any) => starterMap.value[r.processInstanceId] = r.startUser)
  })
}

async function loadStarted() {
  const p = await bpm.myStarted({page: stPage.value, size: 10});
  started.value = p.records;
  stTotal.value = p.total
}

async function openHandle(row: any) {
  cur.value = row;
  message.value = '';
  nextAssignees.value = [];
  assignTo.value = '';
  signs.value = [];
  Object.keys(values).forEach(k => delete values[k])
  hd.value = true
  loadEngineUsers(row.engine)
  try {
    const detail = await bpm.taskDetail(row.engine, row.taskId)
    const def = await bpm.definitionGet(row.processDefinitionId)
    try {
      perms.value = def?.fieldPerms ? (JSON.parse(def.fieldPerms)[row.taskDefinitionKey] || {}) : {}
    } catch {
      perms.value = {}
    }
    if (detail?.formType === 'CUSTOM' && Array.isArray(detail.formFields)) {
      fields.value = detail.formFields
      const fv = detail.formValues || {}
      fields.value.forEach((fd: any) => {
        values[fd.field] = fv[fd.field] ?? (fd.type === 'number' ? undefined : fd.type === 'boolean' ? false : '')
      })
      if (detail.formReadonly) {
        const rp: Record<string, string> = {}
        fields.value.forEach((fd: any) => {
          rp[fd.field] = 'READ'
        })
        perms.value = {...perms.value, ...rp}
      }
    } else if (def?.formId) {
      const fs = await bpm.formAll()
      const f = fs.find((x: any) => x.id === def.formId)
      try {
        fields.value = JSON.parse(f?.fields || '[]')
      } catch {
        fields.value = []
      }
      fields.value.forEach((fd: any) => {
        values[fd.field] = fd.type === 'number' ? undefined : fd.type === 'boolean' ? false : ''
      })
      if (row.processInstanceId) {
        const v = await bpm.instanceVars(row.engine, row.processInstanceId)
        const list = Array.isArray(v) ? v : (v?.data || [])
        list.forEach((x: any) => {
          if (values[x.name] !== undefined) values[x.name] = x.value
        })
      }
    } else fields.value = []
    try {
      const nodes = await bpm.taskReturnableNodes(row.engine, row.taskId)
      userNodes.value = Array.isArray(nodes) ? nodes.map((n: any) => ({id: n.key, name: n.name})) : []
    } catch {
      userNodes.value = parseUserTasks(def?.modelXml || '').filter((n: any) => n.id !== row.taskDefinitionKey)
    }
  } catch {
    fields.value = []
  }
}

function parseUserTasks(xml: string) {
  const out: any[] = []
  try {
    const doc = new DOMParser().parseFromString(xml, 'text/xml')
    doc.querySelectorAll('userTask').forEach(t => out.push({
      id: t.getAttribute('id') || '',
      name: t.getAttribute('name') || t.getAttribute('id') || ''
    }))
  } catch {
  }
  return out
}

async function doClaim(row: any) {
  await bpm.taskClaim(row.engine, row.taskId);
  msg('已认领');
  loadAll()
}

async function unclaim(row: any) {
  await bpm.taskUnclaim(row.engine, row.taskId);
  msg('已释放');
  loadAll()
}

async function doUrge() {
  const n = await bpm.taskUrge(cur.value.engine, cur.value.taskId);
  msg('催办已发 ' + n + ' 人')
}

async function complete(approve: boolean) {
  const m = message.value || (approve ? '同意' : '驳回')
  try {
    await bpm.taskComplete(cur.value.engine, cur.value.taskId, (approve ? '[同意] ' : '[驳回] ') + m, {
      ...values,
      approved: approve
    }, approve ? nextAssignees.value : undefined)
    msg(approve ? '已办结' : '已驳回（意见进轨迹）');
    hd.value = false;
    loadAll()
  } catch {
  }
}

async function doAssign(kind: string) {
  if (!assignTo.value) {
    ElMessage.warning('选目标账号');
    return
  }
  if (kind === 'transfer') await bpm.taskTransfer(cur.value.engine, cur.value.taskId, assignTo.value)
  else await bpm.taskDelegate(cur.value.engine, cur.value.taskId, assignTo.value)
  assignDlg.value = false;
  msg(kind === 'transfer' ? '已转办' : '已委派');
  loadAll()
}

function openReturn() {
  if (!userNodes.value.length) {
    ElMessage.info('无可退回节点');
    return
  }
  retKey.value = '';
  retDlg.value = true
}

async function doReturn() {
  if (!retKey.value) {
    ElMessage.warning('选目标节点');
    return
  }
  await bpm.taskReturn(cur.value.engine, cur.value.taskId, retKey.value, message.value || '退回重办')
  retDlg.value = false;
  hd.value = false;
  msg('已退回 ' + retKey.value);
  loadAll()
}

async function sign(type: string) {
  if (!signUsers.value.length) {
    ElMessage.warning('选加签人');
    return
  }
  await bpm.taskSign(cur.value.engine, cur.value.taskId, type, signUsers.value, message.value || undefined)
  msg(type === 'before' ? '前加签：子任务先行，父任务已挂起' : '后加签：你办结后子任务接管')
  signUsers.value = [];
  loadSigns()
}

async function loadSigns() {
  signs.value = (await bpm.taskSigns(cur.value.engine, cur.value.taskId)) || []
}

async function removeSign(row: any) {
  await bpm.taskSignRemove(cur.value.engine, row.subTaskId || row.taskId);
  msg('已减签');
  loadSigns()
}

async function withdraw(row: any) {
  await ElMessageBox.confirm('撤回=任务尚未被他人办理时拉回发起节点', '撤回', {type: 'warning'});
  await bpm.instanceWithdraw(row.engine, row.processInstanceId);
  msg('已撤回');
  loadAll()
}

async function cancel(row: any) {
  const {value} = await ElMessageBox.prompt('撤销原因', '撤销实例', {inputValue: '业务作废'});
  await bpm.instanceCancel(row.engine, row.processInstanceId, value);
  msg('已撤销');
  loadAll()
}

onMounted(async () => {
  loadAll() // 选人列表在打开任务办理时按任务所属引擎实时拉取，不读取 Admin 后台用户表
})
</script>
