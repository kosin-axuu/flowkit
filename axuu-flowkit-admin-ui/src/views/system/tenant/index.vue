<template>
  <div v-if="!embedded" class="ff-head">
    <div>
      <h2>租户管理</h2>
      <p class="desc">租户编码即引擎原生 tenantId（如子公司、业务单元编码），用于流程定义与运行实例隔离</p>
    </div>
    <div class="spacer"></div>
  </div>
  <div :class="embedded ? '' : 'page-card'">
    <div class="toolbar">
      <el-select v-model="q.domain" clearable placeholder="适用引擎" style="width:150px" @change="load">
        <el-option label="Camunda" value="camunda"/>
        <el-option label="Flowable" value="flowable"/>
        <el-option label="全部引擎共用" value="shared"/>
      </el-select>
      <div class="spacer"/>
      <el-button type="primary" plain @click="load">刷新</el-button>
      <el-button type="primary" v-perm="'system:tenant:create'" @click="openForm()">新增租户</el-button>
    </div>
    <el-table :data="filtered" border v-loading="loading" :size="embedded ? 'small' : 'default'">
      <el-table-column prop="id" label="ID" width="70"/>
      <el-table-column prop="code" label="租户编码 (tenantId)" width="170"/>
      <el-table-column prop="name" label="名称" min-width="160"/>
      <el-table-column label="适用引擎" width="130">
        <template #default="{ row }">
          <el-tag size="small"
                  :type="row.domain === 'camunda' ? 'warning' : row.domain === 'flowable' ? 'primary' : 'info'">
            {{ domainText(row.domain) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag size="small" :type="statusTag(row.status)">{{ statusText(row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="createdAt" label="创建时间" width="175"/>
      <el-table-column label="操作" width="140" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" v-perm="'system:tenant:update'" @click="openForm(row)">编辑</el-button>
          <el-button link type="danger" v-perm="'system:tenant:delete'" @click="del(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="dlg" :title="form.id ? '编辑租户' : '新增租户'" width="460px" destroy-on-close>
      <el-form :model="form" label-width="96px">
        <el-form-item label="租户编码" required>
          <el-input v-model="form.code" :disabled="!!form.id" maxlength="32"
                    placeholder="如 SUB-A / ORG-01（建后不可改）"/>
        </el-form-item>
        <el-form-item label="名称" required>
          <el-input v-model="form.name" placeholder="如 华东分公司"/>
        </el-form-item>
        <el-form-item label="适用引擎" required>
          <el-radio-group v-model="form.domain">
            <el-radio value="shared">全部共用</el-radio>
            <el-radio value="flowable">Flowable</el-radio>
            <el-radio value="camunda">Camunda</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="form.status">
            <el-radio :value="1">启用</el-radio>
            <el-radio :value="0">停用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dlg = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import {statusText, statusTag, S_ON} from '@/utils/dict'
import {computed, onMounted, reactive, ref} from 'vue'
import {ElMessage, ElMessageBox} from 'element-plus'
import * as api from '@/api/system'

const props = withDefaults(defineProps<{ embedded?: boolean }>(), {embedded: false})
const emit = defineEmits<{ changed: [] }>()
const embedded = computed(() => props.embedded)

const rows = ref<any[]>([])
const loading = ref(false)
const saving = ref(false)
const dlg = ref(false)
const q = reactive({domain: '' as string})
const form = reactive<any>({id: 0, code: '', name: '', domain: 'shared', status: S_ON})

const filtered = computed(() => q.domain ? rows.value.filter(r => r.domain === q.domain) : rows.value)

function domainText(d: string) {
  return ({camunda: 'Camunda', flowable: 'Flowable', shared: '全部共用'} as any)[d] || d
}

async function load() {
  loading.value = true
  try {
    rows.value = await api.tenantList()
  } finally {
    loading.value = false
  }
}

function openForm(row?: any) {
  Object.assign(form, row ? {...row} : {id: 0, code: '', name: '', domain: 'shared', status: S_ON})
  dlg.value = true
}

async function save() {
  if (!form.code?.trim() || !form.name?.trim()) {
    ElMessage.warning('编码和名称必填');
    return
  }
  saving.value = true
  try {
    const body = {code: form.code.trim(), name: form.name.trim(), domain: form.domain, status: form.status}
    if (form.id) await api.tenantUpdate(form.id, body)
    else await api.tenantCreate(body)
    ElMessage.success('保存成功');
    dlg.value = false;
    await load();
    emit('changed')
  } finally {
    saving.value = false
  }
}

async function del(row: any) {
  await ElMessageBox.confirm(`删除租户「${row.name}」？`, '确认', {type: 'warning'})
  await api.tenantDelete(row.id)
  ElMessage.success('已删除');
  await load();
  emit('changed')
}

onMounted(load)
</script>
