<template>
  <div class="ff-head">
    <div><h2>岗位管理</h2>
      <p class="desc">岗位主数据 · 供人员挂靠与派单规则引用</p></div>
    <div class="spacer"></div>
  </div>
  <div class="page-card">
    <div class="toolbar">
      <div class="spacer"/>
      <el-button type="primary" v-perm="'system:post:create'" @click="openForm()">新增岗位</el-button>
    </div>
    <el-table :data="rows" border v-loading="loading">
      <el-table-column prop="id" label="ID" width="70"/>
      <el-table-column prop="code" label="编码" width="160"/>
      <el-table-column prop="name" label="名称" min-width="160"/>
      <el-table-column prop="sort" label="排序" width="80"/>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag size="small" :type="statusTag(row.status)">{{ statusText(row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="150">
        <template #default="{ row }">
          <el-button link type="primary" v-perm="'system:post:update'" @click="openForm(row)">编辑</el-button>
          <el-button link type="danger" v-perm="'system:post:delete'" @click="del(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination background layout="total, prev, pager, next" :total="total" v-model:current-page="q.page"
                     v-model:page-size="q.size" @change="load"/>
    </div>
    <el-dialog v-model="dlg" :title="form.id ? '编辑岗位' : '新增岗位'" width="420px">
      <el-form :model="form" label-width="80px">
        <el-form-item label="编码" required>
          <el-input v-model="form.code"/>
        </el-form-item>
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
        <el-button @click="dlg=false">取消</el-button>
        <el-button type="primary" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import {statusText, statusTag, S_ON} from '@/utils/dict'
import {onMounted, reactive, ref} from 'vue'
import {ElMessage, ElMessageBox} from 'element-plus'
import * as api from '@/api/system'

const rows = ref<any[]>([]);
const total = ref(0);
const loading = ref(false)
const q = reactive({page: 1, size: 10})
const dlg = ref(false)
const form = reactive<any>({id: 0, code: '', name: '', sort: 0, status: S_ON})

async function load() {
  loading.value = true;
  try {
    const d = await api.postPage(q);
    rows.value = d.records;
    total.value = d.total
  } finally {
    loading.value = false
  }
}

function openForm(row?: any) {
  Object.assign(form, row ? {...row} : {id: 0, code: '', name: '', sort: 0, status: S_ON});
  dlg.value = true
}

async function save() {
  const body = {code: form.code, name: form.name, sort: form.sort, status: form.status}
  if (form.id) await api.postUpdate(form.id, body); else await api.postCreate(body)
  ElMessage.success('保存成功');
  dlg.value = false;
  load()
}

async function del(row: any) {
  await ElMessageBox.confirm('删除岗位 ' + row.name + '？', '确认');
  await api.postDelete(row.id);
  load()
}

onMounted(load)
</script>