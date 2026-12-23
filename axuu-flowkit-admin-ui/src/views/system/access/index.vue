<template>
  <div class="ff-head">
    <div>
      <h2>开放接入</h2>
      <p class="desc">接入授权（发码 / 鉴权 / 回调）与租户管理（引擎原生 tenantId 隔离）统一入口；各引擎独立承接
        /api/open/**</p>
    </div>
    <el-radio-group v-if="tab === 'access' || tab === 'engineOrg'" v-model="engine" @change="onEngineChange">
      <el-radio-button value="flowable">Flowable (10082)</el-radio-button>
      <el-radio-button value="camunda">Camunda (10081)</el-radio-button>
    </el-radio-group>
  </div>

  <div class="page-card">
    <el-tabs v-model="tab">
      <el-tab-pane label="接入授权" name="access">
        <div class="bind-box">
          <div class="bind-hint">
            当前引擎：<b>{{ engine }}</b>。审批流末节点办理时需写入变量 <code class="mono">approved=true</code> 或 <code
              class="mono">false</code>；接入申请可绑定可选 <code class="mono">tenantId</code>（留空表示公共流程）。界面保存为当前进程运行时生效，持久化请在引擎配置
            <code class="mono">flowkit.open.access-process-key</code>。
          </div>
          <el-form inline class="bind-form">
            <el-form-item label="审批流程标识">
              <el-input v-model="binding.processKey" placeholder="该引擎已发布的 processKey" style="width:240px"/>
            </el-form-item>
            <el-form-item label="备注">
              <el-input v-model="binding.remark" style="width:220px"/>
            </el-form-item>
            <el-form-item>
              <el-button type="primary" v-perm="'system:access:update'" :loading="saving" @click="saveBinding">
                保存绑定
              </el-button>
            </el-form-item>
          </el-form>
        </div>

        <div class="toolbar">
          <el-input v-model="q.systemCode" placeholder="系统编码" clearable style="width:150px" @keyup.enter="load(1)"/>
          <el-select v-model="q.env" clearable placeholder="环境" style="width:105px">
            <el-option label="dev" value="dev"/>
            <el-option label="test" value="test"/>
            <el-option label="prod" value="prod"/>
          </el-select>
          <el-select v-if="tenants.length" v-model="q.tenantId" clearable filterable placeholder="租户"
                     style="width:140px">
            <el-option v-for="t in tenants" :key="t.code" :label="t.name + ' (' + t.code + ')'" :value="t.code"/>
          </el-select>
          <el-select v-model="q.status" clearable placeholder="状态" style="width:120px">
            <el-option label="审批中" value="PENDING"/>
            <el-option label="已通过" value="APPROVED"/>
            <el-option label="已拒绝" value="REJECTED"/>
          </el-select>
          <el-button type="primary" @click="load(1)">查询</el-button>
        </div>

        <el-table :data="rows" border v-loading="loading" size="small">
          <el-table-column prop="applyNo" label="单号" width="140"/>
          <el-table-column prop="systemName" label="系统" min-width="110"/>
          <el-table-column prop="systemCode" label="编码" width="120" show-overflow-tooltip/>
          <el-table-column prop="env" label="环境" width="65"/>
          <el-table-column label="租户" width="100" show-overflow-tooltip>
            <template #default="{ row }">
              <el-tag v-if="row.tenantId" size="small" type="primary">{{ row.tenantId }}</el-tag>
              <span v-else style="color:var(--color-ink-subtle)">公共</span>
            </template>
          </el-table-column>
          <el-table-column label="组织模式" width="120">
            <template #default="{ row }">
              <el-tag v-if="row.orgMode === 'SELF_MANAGED'" size="small" type="warning">自维护组织</el-tag>
              <el-tag v-else size="small" type="info">公司公共 OA</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="clients" label="端" width="110"/>
          <el-table-column prop="actions" label="动作" min-width="170" show-overflow-tooltip/>
          <el-table-column prop="owner" label="负责人" width="90"/>
          <el-table-column label="状态" width="100">
            <template #default="{ row }">
              <el-tag v-if="row.status === 'APPROVED' && row.grantStatus === 0" size="small" type="info">已吊销</el-tag>
              <el-tag v-else size="small"
                      :type="row.status === 'APPROVED' ? 'success' : row.status === 'REJECTED' ? 'danger' : 'warning'">
                {{ row.status }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="callbackStatus" label="回调" width="80"/>
          <el-table-column prop="createdAt" label="申请时间" width="170"/>
          <el-table-column label="操作" width="200" fixed="right">
            <template #default="{ row }">
              <el-button v-if="row.plainCode" link type="primary" @click="showCode(row)">授权码</el-button>
              <el-button v-if="row.status !== 'PENDING' && row.callbackUrl && row.callbackStatus !== 'OK'"
                         link type="warning" v-perm="'system:access:update'" @click="retryCallback(row)">重试回调
              </el-button>
              <el-button v-if="row.status === 'APPROVED' && row.grantStatus === 1" link type="danger"
                         v-perm="'system:access:update'" @click="revoke(row)">吊销
              </el-button>
            </template>
          </el-table-column>
        </el-table>
        <div class="pager">
          <el-pagination background layout="total, prev, pager, next" :total="total"
                         v-model:current-page="q.page" v-model:page-size="q.size" @change="load()"/>
        </div>
      </el-tab-pane>

      <el-tab-pane label="引擎组织与权限" name="engineOrg">
        <EngineOrgPanel :engine="engine"/>
      </el-tab-pane>

      <el-tab-pane v-if="auth.hasPerm('system:tenant:list')" label="租户管理" name="tenant">
        <TenantView embedded @changed="loadTenants"/>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script setup lang="ts">
import {onMounted, reactive, ref} from 'vue'
import {ElMessage, ElMessageBox} from 'element-plus'
import * as api from '@/api/system'
import {useAuthStore} from '@/stores/auth'
import TenantView from '@/views/system/tenant/index.vue'
import EngineOrgPanel from './EngineOrgPanel.vue'

const auth = useAuthStore()
const tab = ref('access')
const engine = ref('flowable')
const binding = reactive<any>({processKey: '', remark: ''})
const saving = ref(false)
const rows = ref<any[]>([])
const total = ref(0)
const loading = ref(false)
const tenants = ref<any[]>([])
const q = reactive<any>({page: 1, size: 10, systemCode: '', env: '', tenantId: '', status: ''})

async function loadTenants() {
  if (!auth.hasPerm('system:tenant:list')) return
  try {
    tenants.value = await api.tenantList()
  } catch {
    tenants.value = []
  }
}

async function loadBinding() {
  binding.processKey = ''
  binding.remark = ''
  try {
    const b = await api.openBinding(engine.value)
    if (b) Object.assign(binding, {processKey: b.processKey || '', remark: b.remark || ''})
  } catch {
  }
}

async function saveBinding() {
  saving.value = true
  try {
    await api.openBindingSave({engine: engine.value, processKey: binding.processKey, remark: binding.remark})
    ElMessage.success('已绑定到 ' + engine.value)
  } finally {
    saving.value = false
  }
}

async function load(p?: number) {
  if (p) q.page = p
  loading.value = true
  try {
    const d = await api.openApplies({...q, engine: engine.value})
    rows.value = d?.records || []
    total.value = d?.total || 0
  } catch {
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function onEngineChange() {
  loadBinding()
  load(1)
}

async function showCode(row: any) {
  await ElMessageBox.alert(row.plainCode, '授权码（交付后请点确定清除）', {confirmButtonText: '已交付，清除明文'})
  await api.openDelivered(engine.value, row.id)
  load()
}

async function retryCallback(row: any) {
  await api.openRetryApplyCallback(engine.value, row.id)
  ElMessage.success('已触发重发')
  load()
}

async function revoke(row: any) {
  await ElMessageBox.confirm('吊销 ' + row.systemCode + ' / ' + row.env + ' 的授权码？', '确认', {type: 'warning'})
  await api.openRevoke(engine.value, row.id)
  ElMessage.success('已吊销')
  load()
}

onMounted(() => {
  loadTenants();
  loadBinding();
  load(1)
})
</script>

<style scoped>
.bind-box {
  background: var(--color-surface-soft);
  border: 1px solid var(--color-surface-strong);
  border-radius: var(--radius-md);
  padding: 14px 16px 2px;
  margin-bottom: 16px;
}

.bind-hint {
  font-size: 13px;
  color: var(--color-ink-subtle);
  margin-bottom: 12px;
}

.bind-hint b {
  color: var(--color-ink);
}

.bind-hint code {
  font-size: 12px;
  color: var(--color-brand-teal);
}

.bind-form :deep(.el-form-item) {
  margin-bottom: 12px;
}
</style>
