<template>
  <div class="ff-head">
    <div><h2>流程分类</h2>
      <p class="desc">模型与模板的业务分组；启停不影响已挂分类的历史数据</p></div>
    <div class="spacer"></div>
  </div>
  <div class="page-card">
    <div class="toolbar">
      <el-select v-model="q.status" cjlearable placeholder="状态" style="width:120px" @change="load">
        <el-option label="启用" :value="1"/>
        <el-option label="停用" :value="0"/>
      </el-select>
      <div class="spacer"/>
      <el-button type="primary" plain @click="load">刷新</el-button>
      <el-button type="primary" v-perm="'bpm:category:create'" @click="openForm()">新增分类</el-button>
    </div>
    <el-table :data="filtered" border v-loading="loading">
      <el-table-column prop="id" label="ID" width="70"/>
      <el-table-column prop="name" label="名称" min-width="180"/>
      <el-table-column prop="sort" label="排序" width="90"/>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag size="small" :type="statusTag(row.status)">{{ statusText(row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="createdAt" label="创建时间" width="170"/>
      <el-table-column label="操作" width="150" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" v-perm="'bpm:category:update'" @click="openForm(row)">编辑</el-button>
          <el-button link type="danger" v-perm="'bpm:category:delete'" @click="del(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="dlg" :title="form.id ? '编辑分类' : '新增分类'" width="420px" destroy-on-close>
      <el-form :model="form" label-width="80px">
        <el-form-item label="名称" required>
          <el-input v-model="form.name"/>
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sort" :min="0"/>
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
import * as bpm from '@/api/bpm'

const rows = ref<any[]>([])
const loading = ref(false)
const saving = ref(false)
const dlg = ref(false)
const q = reactive<{ status?: number }>({status: undefined})
const form = reactive<any>({id: 0, name: '', sort: 0, status: S_ON})

const filtered = computed(() =>
    q.status === undefined || q.status === null ? rows.value : rows.value.filter(r => r.status === q.status)
)

async function load() {
  loading.value = true
  try {
    rows.value = await bpm.categoryList()
  } finally {
    loading.value = false
  }
}

function openForm(row?: any) {
  Object.assign(form, row ? {...row} : {id: 0, name: '', sort: 0, status: S_ON})
  dlg.value = true
}

async function save() {
  if (!form.name?.trim()) {
    ElMessage.warning('名称必填');
    return
  }
  saving.value = true
  try {
    const body = {name: form.name.trim(), sort: form.sort, status: form.status}
    if (form.id) await bpm.categoryUpdate(form.id, body)
    else await bpm.categoryCreate(body)
    ElMessage.success('保存成功');
    dlg.value = false;
    load()
  } finally {
    saving.value = false
  }
}

async function del(row: any) {
  await ElMessageBox.confirm(`删除分类「${row.name}」？已绑定模型的分类请先解绑`, '确认', {type: 'warning'})
  await bpm.categoryDelete(row.id)
  ElMessage.success('已删除');
  load()
}

onMounted(load)
</script>
