<template>
  <div class="ff-head">
    <div><h2>流程定义</h2>
      <p class="desc">已部署版本快照 · 挂起只拦新发起，在途实例继续</p></div>
    <div class="spacer"></div>
  </div>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="q.keyword" placeholder="标识/名称" clearable style="width:180px" @keyup.enter="load(1)"/>
      <el-select v-model="q.engine" placeholder="引擎" clearable style="width:120px">
        <el-option label="Camunda" value="camunda"/>
        <el-option label="Flowable" value="flowable"/>
      </el-select>
      <el-select v-model="q.suspended" placeholder="状态" clearable style="width:120px">
        <el-option label="激活" :value="0"/>
        <el-option label="挂起" :value="1"/>
      </el-select>
      <el-checkbox v-model="q.latestOnly" @change="load(1)" style="margin:0 4px">仅看最新版本</el-checkbox>
      <el-button type="primary" @click="load(1)">查询</el-button>
    </div>
    <el-table :data="rows" border v-loading="loading">
      <el-table-column prop="name" label="名称" min-width="140"/>
      <el-table-column prop="flowKey" label="流程标识" width="170" show-overflow-tooltip/>
      <el-table-column prop="version" label="版本" width="70"/>
      <el-table-column label="引擎" width="110">
        <template #default="{ row }">
          <el-tag size="small" effect="plain" :type="row.engine==='camunda'?'warning':'primary'">{{
              row.engine
            }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="definitionId" label="定义 ID" min-width="220" show-overflow-tooltip/>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag size="small" :type="row.suspended ? 'danger' : 'success'">{{
              row.suspended ? '挂起' : '激活'
            }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="策略翻译" width="100">
        <template #default="{ row }">
          <el-button link type="info" @click="showReport(row)">报告</el-button>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="230" fixed="right">
        <template #default="{ row }">
          <el-button v-if="!row.suspended" link type="warning" v-perm="'bpm:definition:update'" @click="suspend(row)">
            挂起
          </el-button>
          <el-button v-else link type="success" v-perm="'bpm:definition:update'" @click="activate(row)">激活</el-button>
          <el-button link type="primary" @click="$router.push('/design/model?kw=' + row.flowKey)">模型</el-button>
          <el-button link type="danger" v-perm="'bpm:definition:update'" @click="del(row)">删部署</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination background layout="total, prev, pager, next" :total="total" v-model:current-page="q.page"
                     v-model:page-size="q.size" @change="load()"/>
    </div>
  </div>
</template>

<script setup lang="ts">
import {onMounted, reactive, ref} from 'vue'
import {ElMessage, ElMessageBox} from 'element-plus'
import * as bpm from '@/api/bpm'

const q = reactive<any>({page: 1, size: 10, keyword: '', engine: '', suspended: undefined, latestOnly: true})
const rows = ref<any[]>([]);
const total = ref(0);
const loading = ref(false)

async function load(p?: number) {
  if (p) q.page = p
  loading.value = true
  try {
    const d = await bpm.definitionPage({
      page: q.page,
      size: q.size,
      keyword: q.keyword || undefined,
      engine: q.engine || undefined,
      suspended: q.suspended ?? undefined,
      latestOnly: q.latestOnly
    });
    rows.value = d.records;
    total.value = d.total
  } finally {
    loading.value = false
  }
}

function showReport(row: any) {
  let rep: any[] = []
  try {
    rep = JSON.parse(row.candidateReport || '[]')
  } catch {
    rep = []
  }
  if (!rep.length) {
    ElMessage.info('该定义无人工节点报告');
    return
  }
  ElMessageBox.alert(rep.map(r => r.activityId + ' [' + (r.name || '') + '] 策略=' + (r.strategy || '-') + ' → ' + r.action + (r.detail ? '（' + r.detail + '）' : '')).join('<br>'), '策略翻译报告', {dangerouslyUseHTMLString: true})
}

async function suspend(row: any) {
  await bpm.definitionSuspend(row.definitionId);
  ElMessage.success('已挂起（只拦新发起）');
  load()
}

async function activate(row: any) {
  await bpm.definitionActivate(row.definitionId);
  ElMessage.success('已激活');
  load()
}

async function del(row: any) {
  await ElMessageBox.confirm('删除部署？cascade 将带走该定义的在办实例（force=true）', '确认', {type: 'warning'})
  await bpm.definitionDeleteDeployment(row.definitionId, true);
  ElMessage.success('已删除');
  load()
}

onMounted(load)
</script>