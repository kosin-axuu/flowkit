<template>
  <div class="ff-head">
    <div>
      <h2>调用审计</h2>
      <p class="desc">各引擎独立落库的 /api/open 调用审计与业务流办结回调</p>
    </div>
    <el-radio-group v-model="engine" @change="onEngineChange">
      <el-radio-button value="flowable">Flowable (10082)</el-radio-button>
      <el-radio-button value="camunda">Camunda (10081)</el-radio-button>
    </el-radio-group>
  </div>
  <div class="page-card">
    <el-tabs v-model="tab" @tab-change="onTab">
      <el-tab-pane label="调用记录" name="audit">
        <div class="toolbar">
          <el-input v-model="q.systemCode" placeholder="系统编码" clearable style="width:160px" @keyup.enter="load(1)"/>
          <el-input v-model="q.action" placeholder="动作，如 instance:start" clearable style="width:200px"
                    @keyup.enter="load(1)"/>
          <el-button type="primary" @click="load(1)">查询</el-button>
        </div>
        <el-table :data="rows" border v-loading="loading" size="small">
          <el-table-column prop="id" label="ID" width="70"/>
          <el-table-column prop="createdAt" label="时间" width="170"/>
          <el-table-column prop="systemCode" label="系统" width="120"/>
          <el-table-column prop="client" label="端" width="80"/>
          <el-table-column prop="operator" label="操作人" width="100"/>
          <el-table-column prop="action" label="动作" width="150"/>
          <el-table-column prop="businessKey" label="业务单号" width="150" show-overflow-tooltip/>
          <el-table-column label="结果" width="80">
            <template #default="{ row }">
              <el-tag size="small" :type="row.ok ? 'success' : 'danger'">{{ row.ok ? '成功' : '失败' }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="errorMsg" label="错误" min-width="180" show-overflow-tooltip/>
        </el-table>
        <div class="pager">
          <el-pagination background layout="total, prev, pager, next" :total="total"
                         v-model:current-page="q.page" v-model:page-size="q.size" @change="load()"/>
        </div>
      </el-tab-pane>

      <el-tab-pane label="业务流回调" name="instance">
        <div class="toolbar">
          <el-input v-model="iq.systemCode" placeholder="系统编码" clearable style="width:140px"
                    @keyup.enter="loadInst(1)"/>
          <el-input v-model="iq.businessKey" placeholder="业务单号" clearable style="width:160px"
                    @keyup.enter="loadInst(1)"/>
          <el-select v-model="iq.env" clearable placeholder="环境" style="width:100px">
            <el-option label="dev" value="dev"/>
            <el-option label="test" value="test"/>
            <el-option label="prod" value="prod"/>
          </el-select>
          <el-select v-model="iq.status" clearable placeholder="状态" style="width:120px">
            <el-option label="运行中" value="RUNNING"/>
            <el-option label="已办结" value="COMPLETED"/>
          </el-select>
          <el-button type="primary" @click="loadInst(1)">查询</el-button>
        </div>
        <el-table :data="instRows" border v-loading="instLoading" size="small">
          <el-table-column prop="systemCode" label="系统" width="110"/>
          <el-table-column prop="env" label="环境" width="65"/>
          <el-table-column label="租户" width="95" show-overflow-tooltip>
            <template #default="{ row }">{{ row.tenantId || '公共' }}</template>
          </el-table-column>
          <el-table-column prop="processKey" label="流程" width="130" show-overflow-tooltip/>
          <el-table-column prop="businessKey" label="业务单号" width="150" show-overflow-tooltip/>
          <el-table-column label="状态" width="90">
            <template #default="{ row }">
              <el-tag size="small" :type="row.status === 'COMPLETED' ? 'success' : 'warning'">{{ row.status }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="审批结果" width="85">
            <template #default="{ row }">
              <span v-if="row.approved === 1">通过</span>
              <span v-else-if="row.approved === 0">拒绝</span>
              <span v-else>-</span>
            </template>
          </el-table-column>
          <el-table-column prop="callbackStatus" label="回调" width="80"/>
          <el-table-column prop="callbackRetries" label="重试" width="60"/>
          <el-table-column prop="callbackError" label="回调错误" min-width="160" show-overflow-tooltip/>
          <el-table-column prop="finishedAt" label="办结时间" width="165"/>
          <el-table-column label="操作" width="100" fixed="right">
            <template #default="{ row }">
              <el-button v-if="row.status === 'COMPLETED' && row.callbackUrl && row.callbackStatus !== 'OK'"
                         link type="primary" v-perm="'system:access:update'" @click="retry(row)">重试回调
              </el-button>
            </template>
          </el-table-column>
        </el-table>
        <div class="pager">
          <el-pagination background layout="total, prev, pager, next" :total="instTotal"
                         v-model:current-page="iq.page" v-model:page-size="iq.size" @change="loadInst()"/>
        </div>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script setup lang="ts">
import {onMounted, reactive, ref} from 'vue'
import {ElMessage} from 'element-plus'
import * as api from '@/api/system'

const engine = ref('flowable')
const tab = ref('audit')
const rows = ref<any[]>([])
const total = ref(0)
const loading = ref(false)
const q = reactive<any>({page: 1, size: 15, systemCode: '', action: ''})

const instRows = ref<any[]>([])
const instTotal = ref(0)
const instLoading = ref(false)
const iq = reactive<any>({page: 1, size: 15, systemCode: '', businessKey: '', env: '', status: ''})

async function load(p?: number) {
  if (p) q.page = p
  loading.value = true
  try {
    const d = await api.openAudits({...q, engine: engine.value})
    rows.value = d?.records || []
    total.value = d?.total || 0
  } catch {
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

async function loadInst(p?: number) {
  if (p) iq.page = p
  instLoading.value = true
  try {
    const d = await api.openInstances({...iq, engine: engine.value})
    instRows.value = d?.records || []
    instTotal.value = d?.total || 0
  } catch {
    instRows.value = []
    instTotal.value = 0
  } finally {
    instLoading.value = false
  }
}

async function retry(row: any) {
  await api.openRetryInstanceCallback(engine.value, row.id)
  ElMessage.success('已触发重发')
  loadInst()
}

function onTab(name: any) {
  if (name === 'instance') loadInst(1)
  else load(1)
}

function onEngineChange() {
  if (tab.value === 'instance') loadInst(1)
  else load(1)
}

onMounted(() => load(1))
</script>
