<template>
  <div class="ff-head">
    <div><h2>部门管理</h2>
      <p class="desc">管理台组织树（仅用于 Admin 后台管理，不同步流程引擎）</p></div>
    <div class="spacer"></div>
  </div>
  <div class="page-card">
    <div class="toolbar">
      <span
          style="color:var(--color-ink-subtle)">仅管理 Admin 后台部门；流程业务组织请前往「开放接入 → 引擎组织」维护</span>
      <div class="spacer"/>
      <el-button type="primary" plain @click="load">刷新</el-button>
      <el-button type="primary" v-perm="'system:dept:create'" @click="openForm(null, 0)">新增部门</el-button>
    </div>
    <el-table :data="tree" row-key="id" :tree-props="{ children: 'children' }" default-expand-all border
              v-loading="loading">
      <el-table-column prop="name" label="名称" min-width="220"/>
      <el-table-column label="负责人" width="160">
        <template #default="{ row }">{{ userName(row.leaderUserId) }}</template>
      </el-table-column>
      <el-table-column prop="sort" label="排序" width="80"/>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag :type="statusTag(row.status)" size="small">{{ statusText(row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="220" fixed="right">
        <template #default="{ row }">
          <el-button link type="success" v-perm="'system:dept:create'" @click="openForm(null, row.id)">加子部门
          </el-button>
          <el-button link type="primary" v-perm="'system:dept:update'" @click="openForm(row)">编辑</el-button>
          <el-button link type="danger" v-perm="'system:dept:delete'" @click="del(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="dlg" :title="form.id ? '编辑部门' : '新增部门'" width="460px" destroy-on-close>
      <el-form :model="form" label-width="90px">
        <el-form-item label="上级部门">
          <el-tree-select v-model="form.parentId" :data="[{ id: 0, name: '顶级', children: tree }]" check-strictly
                          :props="{ label: 'name', children: 'children' }" node-key="id" style="width:100%"/>
        </el-form-item>
        <el-form-item label="名称" required>
          <el-input v-model="form.name"/>
        </el-form-item>
        <el-form-item label="负责人">
          <el-select v-model="form.leaderUserId" clearable filterable style="width:100%">
            <el-option v-for="u in users" :key="u.id" :label="u.nickname + '（' + u.username + '）'" :value="u.id"/>
          </el-select>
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
import {onMounted, reactive, ref} from 'vue'
import {ElMessage, ElMessageBox} from 'element-plus'
import * as api from '@/api/system'

const tree = ref<any[]>([]);
const loading = ref(false)
const users = ref<any[]>([]);
const userMap = ref<Record<number, string>>({})
const dlg = ref(false);
const saving = ref(false)
const form = reactive<any>({id: 0, parentId: 0, name: '', leaderUserId: undefined, sort: 0, status: S_ON})

function userName(id: number) {
  return id ? userMap.value[id] || ('#' + id) : '-'
}

async function load() {
  loading.value = true;
  try {
    tree.value = await api.deptTree()
  } finally {
    loading.value = false
  }
}

async function loadUsers() {
  const data = await api.userPage({page: 1, size: 500})
  users.value = data.records
  data.records.forEach((u: any) => {
    userMap.value[u.id] = u.nickname
  })
}

function openForm(row: any, parentId?: number) {
  if (row) Object.assign(form, {...row, children: undefined, tenantId: undefined})
  else Object.assign(form, {id: 0, parentId: parentId ?? 0, name: '', leaderUserId: undefined, sort: 0, status: S_ON})
  dlg.value = true
}

async function save() {
  saving.value = true
  try {
    const body = {
      parentId: form.parentId,
      name: form.name,
      leaderUserId: form.leaderUserId,
      sort: form.sort,
      status: form.status
    }
    if (form.id) await api.deptUpdate(form.id, body); else await api.deptCreate(body)
    ElMessage.success('保存成功（同步任务已入队）');
    dlg.value = false;
    load()
  } finally {
    saving.value = false
  }
}

async function del(row: any) {
  await ElMessageBox.confirm('删除部门「' + row.name + '」？需无子部门且无成员', '确认', {type: 'warning'})
  await api.deptDelete(row.id);
  ElMessage.success('已删除');
  load()
}

onMounted(async () => {
  await loadUsers();
  load()
})
</script>