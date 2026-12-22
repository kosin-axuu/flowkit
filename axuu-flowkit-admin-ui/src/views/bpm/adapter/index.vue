<template>
  <div class="ff-head">
    <div><h2>表单适配器</h2>
      <p class="desc">CUSTOM 远程业务表单登记 · 业务案例在 axuu-flowkit-biz-example，平台只认 HTTP 契约</p></div>
    <div class="spacer"/>
  </div>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="q.keyword" placeholder="编码/名称" clearable style="width:200px" @keyup.enter="load(1)"/>
      <el-button type="primary" @click="load(1)">查询</el-button>
      <div class="spacer"/>
      <el-button type="primary" v-perm="'bpm:adapter:create'" @click="open()">新建适配器</el-button>
    </div>
    <el-table :data="rows" border v-loading="loading">
      <el-table-column prop="code" label="编码" width="140"/>
      <el-table-column prop="name" label="名称" min-width="160"/>
      <el-table-column prop="baseUrl" label="Base URL" min-width="220" show-overflow-tooltip/>
      <el-table-column label="HMAC" width="90">
        <template #default="{ row }">{{ row.hmacSecret ? '已配置' : '—' }}</template>
      </el-table-column>
      <el-table-column prop="timeoutMs" label="超时ms" width="90"/>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag size="small" :type="isOn(row.status) ? 'success' : 'info'">{{
              isOn(row.status) ? '启用' : '停用'
            }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="160" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" v-perm="'bpm:adapter:update'" @click="open(row)">编辑</el-button>
          <el-button link type="danger" v-perm="'bpm:adapter:delete'" @click="del(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination background layout="total, prev, pager, next" :total="total" v-model:current-page="q.page"
                     @change="load()"/>
    </div>
  </div>

  <el-dialog v-model="dlg" :title="form.id ? '编辑适配器' : '新建适配器'" width="520px">
    <el-form :model="form" label-width="100px">
      <el-form-item label="编码" required>
        <el-input v-model="form.code" :disabled="!!form.id" placeholder="小写，如 leave"/>
      </el-form-item>
      <el-form-item label="名称" required>
        <el-input v-model="form.name"/>
      </el-form-item>
      <el-form-item label="Base URL" required>
        <el-input v-model="form.baseUrl" placeholder="http://localhost:8084"/>
      </el-form-item>
      <el-form-item label="HMAC 密钥">
        <el-input v-model="form.hmacSecret" placeholder="空=不验签" show-password/>
      </el-form-item>
      <el-form-item label="超时(ms)">
        <el-input-number v-model="form.timeoutMs" :min="1000" :max="60000"/>
      </el-form-item>
      <el-form-item label="状态">
        <el-radio-group v-model="form.status">
          <el-radio :value="1">启用</el-radio>
          <el-radio :value="0">停用</el-radio>
        </el-radio-group>
      </el-form-item>
      <el-form-item label="说明">
        <el-input v-model="form.remark" type="textarea" :rows="2"/>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="dlg=false">取消</el-button>
      <el-button type="primary" @click="save">保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import {onMounted, reactive, ref} from 'vue'
import {ElMessage, ElMessageBox} from 'element-plus'
import * as bpm from '@/api/bpm'
import {isOn, S_ON} from '@/utils/dict'

const q = reactive<any>({page: 1, size: 10, keyword: ''})
const rows = ref<any[]>([]);
const total = ref(0);
const loading = ref(false)
const dlg = ref(false)
const form = reactive<any>({
  id: 0,
  code: '',
  name: '',
  baseUrl: '',
  hmacSecret: '',
  timeoutMs: 8000,
  status: S_ON,
  remark: ''
})

async function load(p?: number) {
  if (p) q.page = p
  loading.value = true
  try {
    const d = await bpm.adapterPage({page: q.page, size: q.size, keyword: q.keyword || undefined})
    rows.value = d.records || [];
    total.value = d.total || 0
  } finally {
    loading.value = false
  }
}

function open(row?: any) {
  if (row) Object.assign(form, {
    id: row.id,
    code: row.code,
    name: row.name,
    baseUrl: row.baseUrl,
    hmacSecret: row.hmacSecret || '',
    timeoutMs: row.timeoutMs || 8000,
    status: row.status,
    remark: row.remark || ''
  })
  else Object.assign(form, {
    id: 0,
    code: '',
    name: '',
    baseUrl: 'http://localhost:8084',
    hmacSecret: '',
    timeoutMs: 8000,
    status: S_ON,
    remark: ''
  })
  dlg.value = true
}

async function save() {
  if (!form.name || !form.baseUrl || (!form.id && !form.code)) {
    ElMessage.warning('编码/名称/URL 必填');
    return
  }
  const body = {
    code: form.code,
    name: form.name,
    baseUrl: form.baseUrl,
    hmacSecret: form.hmacSecret || null,
    timeoutMs: form.timeoutMs,
    status: form.status,
    remark: form.remark
  }
  if (form.id) await bpm.adapterUpdate(form.id, body)
  else await bpm.adapterCreate(body)
  ElMessage.success('已保存');
  dlg.value = false;
  load()
}

async function del(row: any) {
  await ElMessageBox.confirm('删除适配器「' + row.code + '」？已绑定模型需改绑', '确认', {type: 'warning'})
  await bpm.adapterDelete(row.id);
  load()
}

onMounted(() => load())
</script>
