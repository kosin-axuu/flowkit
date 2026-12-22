<template>
  <div class="ff-head">
    <div><h2>用户管理</h2>
      <p class="desc">管理台登录账号与角色分配（仅用于 Admin 后台权限，不同步流程引擎）</p></div>
    <div class="spacer"></div>
  </div>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="q.keyword" placeholder="账号/昵称" clearable style="width:180px" @keyup.enter="load(1)"/>
      <el-select v-model="q.status" placeholder="状态" clearable style="width:110px">
        <el-option label="启用" :value="1"/>
        <el-option label="停用" :value="0"/>
      </el-select>
      <el-tree-select v-model="q.deptId" :data="deptOpts" check-strictly clearable placeholder="部门"
                      style="width:170px"
                      :props="{ label: 'name', children: 'children' }" node-key="id"/>
      <el-button type="primary" @click="load(1)">查询</el-button>
      <div class="spacer"/>
      <el-button type="primary" v-perm="'system:user:create'" @click="openForm()">新增用户</el-button>
    </div>
    <el-table :data="rows" v-loading="loading" border stripe>
      <el-table-column prop="id" label="ID" width="64"/>
      <el-table-column prop="username" label="账号" width="130"/>
      <el-table-column prop="nickname" label="昵称" width="130"/>
      <el-table-column label="部门" width="140">
        <template #default="{ row }">{{ deptName(row.deptId) }}</template>
      </el-table-column>
      <el-table-column prop="email" label="邮箱" min-width="180" show-overflow-tooltip/>
      <el-table-column prop="mobile" label="手机" width="120"/>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag :type="statusTag(row.status)" size="small">{{ statusText(row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="240" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" v-perm="'system:user:update'" @click="openForm(row)">编辑</el-button>
          <el-button link type="warning" v-perm="'system:user:update'" @click="resetPwd(row)">重置密码</el-button>
          <el-button link type="danger" v-perm="'system:user:delete'" @click="del(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination background layout="total, sizes, prev, pager, next" :total="total"
                     v-model:current-page="q.page" v-model:page-size="q.size" @change="load()"/>
    </div>

    <el-dialog v-model="dlg" :title="form.id ? '编辑用户' : '新增用户'" width="520px" destroy-on-close>
      <el-form :model="form" label-width="90px">
        <el-form-item label="账号" required>
          <el-input v-model="form.username" :disabled="!!form.id" placeholder="字母开头，仅字母数字_-，2-64 位"/>
        </el-form-item>
        <el-form-item label="昵称" required>
          <el-input v-model="form.nickname"/>
        </el-form-item>
        <el-form-item v-if="!form.id" label="初始密码" required>
          <el-input v-model="form.password" type="password" show-password/>
        </el-form-item>
        <el-form-item label="部门">
          <el-tree-select v-model="form.deptId" :data="deptOpts" check-strictly clearable style="width:100%"
                          :props="{ label: 'name', children: 'children' }" node-key="id"/>
        </el-form-item>
        <el-form-item label="角色">
          <el-select v-model="form.roleIds" multiple style="width:100%">
            <el-option v-for="r in roles" :key="r.id" :label="r.name + '（' + r.code + '）'" :value="r.id"/>
          </el-select>
        </el-form-item>
        <el-form-item label="岗位">
          <el-select v-model="form.postIds" multiple style="width:100%">
            <el-option v-for="p in posts" :key="p.id" :label="p.name" :value="p.id"/>
          </el-select>
        </el-form-item>
        <el-form-item label="邮箱">
          <el-input v-model="form.email"/>
        </el-form-item>
        <el-form-item label="手机">
          <el-input v-model="form.mobile"/>
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="form.status">
            <el-radio :value="1">启用</el-radio>
            <el-radio :value="0">停用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2"/>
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

const q = reactive<any>({page: 1, size: 10, keyword: '', status: '', deptId: undefined})
const rows = ref<any[]>([]);
const total = ref(0);
const loading = ref(false)
const deptOpts = ref<any[]>([]);
const roles = ref<any[]>([]);
const posts = ref<any[]>([])
const deptMap = ref<Record<number, string>>({})
const dlg = ref(false);
const saving = ref(false)
const blank = {
  id: 0,
  username: '',
  nickname: '',
  password: '',
  email: '',
  mobile: '',
  deptId: undefined,
  status: S_ON,
  remark: '',
  roleIds: [],
  postIds: []
}
const form = reactive<any>({...blank})

async function load(p?: number) {
  if (p) q.page = p
  loading.value = true
  try {
    const data = await api.userPage({
      page: q.page,
      size: q.size,
      keyword: q.keyword || undefined,
      status: q.status || undefined,
      deptId: q.deptId || undefined
    })
    rows.value = data.records;
    total.value = data.total
  } finally {
    loading.value = false
  }
}

function walk(list: any[]) {
  for (const d of list) {
    deptMap.value[d.id] = d.name;
    if (d.children) walk(d.children)
  }
}

function deptName(id: number) {
  return deptMap.value[id] || '-'
}

async function loadRefs() {
  deptOpts.value = await api.deptTree();
  walk(deptOpts.value)
  roles.value = await api.roleAll();
  posts.value = await api.postAll()
}

async function openForm(row?: any) {
  Object.assign(form, blank)
  if (row) {
    const d = await api.userDetail(row.id)
    Object.assign(form, d.user, {password: '', roleIds: d.roleIds, postIds: d.postIds})
  }
  dlg.value = true
}

async function save() {
  saving.value = true
  try {
    const body: any = {...form}
    if (body.id) {
      delete body.password;
      await api.userUpdate(body.id, body)
    } else {
      delete body.id;
      await api.userCreate(body)
    }
    ElMessage.success('保存成功');
    dlg.value = false;
    load()
  } finally {
    saving.value = false
  }
}

async function resetPwd(row: any) {
  const {value} = await ElMessageBox.prompt('输入新密码（将 BCrypt 入库）', '重置密码 · ' + row.username, {inputType: 'password'})
  await api.userResetPwd(row.id, value);
  ElMessage.success('已重置')
}

async function del(row: any) {
  await ElMessageBox.confirm('删除用户 ' + row.username + '？（引擎侧由同步链路移除）', '确认', {type: 'warning'})
  await api.userDelete(row.id);
  ElMessage.success('已删除');
  load()
}

onMounted(async () => {
  await loadRefs();
  load()
})
</script>