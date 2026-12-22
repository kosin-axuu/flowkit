<template>
  <div class="ff-head">
    <div><h2>操作日志</h2>
      <p class="desc">管理台写操作审计（POST/PUT/DELETE），便于追责与排障</p></div>
    <div class="spacer"></div>
  </div>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="q.keyword" placeholder="描述 / URI / 错误" clearable style="width:200px"
                @keyup.enter="load(1)"/>
      <el-input v-model="q.operator" placeholder="操作人" clearable style="width:120px" @keyup.enter="load(1)"/>
      <el-select v-model="q.module" clearable placeholder="模块" style="width:120px">
        <el-option label="system" value="system"/>
        <el-option label="bpm" value="bpm"/>
        <el-option label="hooks" value="hooks"/>
      </el-select>
      <el-select v-model="q.opType" clearable placeholder="类型" style="width:120px">
        <el-option label="CREATE" value="CREATE"/>
        <el-option label="UPDATE" value="UPDATE"/>
        <el-option label="DELETE" value="DELETE"/>
      </el-select>
      <el-button type="primary" @click="load(1)">查询</el-button>
      <div class="spacer"/>
      <el-button type="danger" plain v-perm="'system:operlog:delete'" @click="clearAll">清空</el-button>
    </div>
    <el-table :data="rows" border v-loading="loading" size="small">
      <el-table-column prop="id" label="ID" width="70"/>
      <el-table-column prop="createdAt" label="时间" width="170"/>
      <el-table-column prop="operator" label="操作人" width="110"/>
      <el-table-column prop="module" label="模块" width="90"/>
      <el-table-column prop="opType" label="类型" width="90">
        <template #default="{ row }">
          <el-tag size="small" :type="row.opType === 'DELETE' ? 'danger' : row.opType === 'CREATE' ? 'success' : ''">
            {{ row.opType }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="opDesc" label="描述" min-width="220" show-overflow-tooltip/>
      <el-table-column prop="responseCode" label="状态" width="70"/>
      <el-table-column prop="costMs" label="耗时ms" width="80"/>
      <el-table-column prop="ip" label="IP" width="120" show-overflow-tooltip/>
      <el-table-column label="操作" width="90" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="detail(row)">详情</el-button>
          <el-button link type="danger" v-perm="'system:operlog:delete'" @click="del(row)">删</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination background layout="total, prev, pager, next" :total="total"
                     v-model:current-page="q.page" v-model:page-size="q.size" @change="load()"/>
    </div>

    <el-dialog v-model="dlg" title="日志详情" width="560px">
      <el-descriptions :column="1" border size="small">
        <el-descriptions-item label="时间">{{ cur?.createdAt }}</el-descriptions-item>
        <el-descriptions-item label="操作人">{{ cur?.operator }} (#{{ cur?.operatorId }})</el-descriptions-item>
        <el-descriptions-item label="模块/类型">{{ cur?.module }} / {{ cur?.opType }}</el-descriptions-item>
        <el-descriptions-item label="URI">{{ cur?.requestUri }}</el-descriptions-item>
        <el-descriptions-item label="参数">{{ cur?.requestParam || '-' }}</el-descriptions-item>
        <el-descriptions-item label="响应码">{{ cur?.responseCode }}</el-descriptions-item>
        <el-descriptions-item label="耗时">{{ cur?.costMs }} ms</el-descriptions-item>
        <el-descriptions-item label="IP">{{ cur?.ip }}</el-descriptions-item>
        <el-descriptions-item label="错误">{{ cur?.errorMsg || '-' }}</el-descriptions-item>
      </el-descriptions>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import {onMounted, reactive, ref} from 'vue'
import {ElMessage, ElMessageBox} from 'element-plus'
import * as api from '@/api/system'

const rows = ref<any[]>([])
const total = ref(0)
const loading = ref(false)
const dlg = ref(false)
const cur = ref<any>(null)
const q = reactive({page: 1, size: 15, keyword: '', operator: '', module: '', opType: ''})

async function load(p?: number) {
  if (p) q.page = p
  loading.value = true
  try {
    const d = await api.operLogPage(q)
    rows.value = d.records
    total.value = d.total
  } finally {
    loading.value = false
  }
}

function detail(row: any) {
  cur.value = row;
  dlg.value = true
}

async function del(row: any) {
  await ElMessageBox.confirm('删除该条日志？', '确认')
  await api.operLogDelete(row.id)
  ElMessage.success('已删除');
  load()
}

async function clearAll() {
  await ElMessageBox.confirm('清空全部操作日志？不可恢复', '危险操作', {type: 'warning'})
  await api.operLogClear()
  ElMessage.success('已清空');
  load(1)
}

onMounted(() => load(1))
</script>
