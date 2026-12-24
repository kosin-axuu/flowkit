<template>
  <div class="ff-head">
    <div><h2>角色管理</h2>
      <p class="desc">管理台菜单与按钮权限（按全局统一账号 username 绑定角色成员，可对接公司 SSO / 用户中心）</p></div>
    <div class="spacer"></div>
  </div>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="q.keyword" placeholder="角色名/编码" clearable style="width:180px" @keyup.enter="load(1)"/>
      <el-button type="primary" @click="load(1)">查询</el-button>
      <div class="spacer"/>
      <el-button type="primary" v-perm="'system:role:create'" @click="openForm()">新增角色</el-button>
    </div>
    <el-table :data="rows" border v-loading="loading">
      <el-table-column prop="id" label="ID" width="64"/>
      <el-table-column prop="code" label="编码" width="150"/>
      <el-table-column prop="name" label="名称" width="150"/>
      <el-table-column label="数据范围" width="120">
        <template #default="{ row }">
          <el-tag size="small" effect="plain">{{ scopeLabel(row.dataScope) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="remark" label="备注" min-width="180" show-overflow-tooltip/>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag size="small" :type="statusTag(row.status)">{{ statusText(row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="280" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" v-perm="'system:role:update'" @click="openForm(row)">编辑</el-button>
          <el-button link type="success" v-perm="'system:role:update'" @click="openMembers(row)">成员授权</el-button>
          <el-button link type="warning" v-perm="'system:role:update'" @click="openPerms(row)">分配权限</el-button>
          <el-button link type="danger" v-perm="'system:role:delete'" @click="del(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination background layout="total, prev, pager, next" :total="total" v-model:current-page="q.page"
                     v-model:page-size="q.size" @change="load()"/>
    </div>

    <el-dialog v-model="dlg" :title="form.id ? '编辑角色' : '新增角色'" width="460px">
      <el-form :model="form" label-width="90px">
        <el-form-item label="编码" required>
          <el-input v-model="form.code" :disabled="!!form.id" placeholder="如 hr_admin"/>
        </el-form-item>
        <el-form-item label="名称" required>
          <el-input v-model="form.name"/>
        </el-form-item>
        <el-form-item label="数据范围">
          <el-select v-model="form.dataScope" style="width:100%">
            <el-option label="全部（ALL）" value="ALL"/>
            <el-option label="本部门及以下（DEPT）" value="DEPT"/>
            <el-option label="仅本人（SELF）" value="SELF"/>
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
        <el-form-item label="备注">
          <el-input v-model="form.remark"/>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dlg=false">取消</el-button>
        <el-button type="primary" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="pd" :title="'分配权限 · ' + (curRole?.name || '')" width="420px" destroy-on-close>
      <el-scrollbar max-height="480px">
        <el-tree ref="treeRef" :data="menuTreeData" show-checkbox node-key="id"
                 :props="{ label: 'name', children: 'children' }"
                 :default-checked-keys="checkedLeafs"/>
      </el-scrollbar>
      <template #footer>
        <el-button @click="pd=false">取消</el-button>
        <el-button type="primary" @click="savePerms">保存授权</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="md" :title="'成员授权 · ' + (curRole?.name || '')" width="520px">
      <p style="margin:0 0 12px;font-size:12px;color:var(--color-ink-subtle)">
        直接按公司统一登录账号（username）绑定该角色；可直接从目录选择或手动输入任意外部 SSO 账号。
      </p>
      <el-select v-model="memberUsernames" multiple filterable allow-create default-first-option
                 :loading="dirLoading" placeholder="搜索或输入账号（如 admin、zhangsan）" style="width:100%">
        <el-option v-for="u in dirUsers" :key="u.username"
                   :label="u.nickname && u.nickname !== u.username ? `${u.nickname}（${u.username}）` : u.username"
                   :value="u.username"/>
      </el-select>
      <template #footer>
        <el-button @click="md=false">取消</el-button>
        <el-button type="primary" @click="saveMembers">保存成员</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import {statusText, statusTag, S_ON} from '@/utils/dict'
import {nextTick, onMounted, reactive, ref} from 'vue'
import {ElMessage, ElMessageBox} from 'element-plus'
import * as api from '@/api/system'

const q = reactive<any>({page: 1, size: 10, keyword: ''})
const rows = ref<any[]>([]);
const total = ref(0);
const loading = ref(false)
const dlg = ref(false)
const form = reactive<any>({id: 0, code: '', name: '', sort: 0, dataScope: 'SELF', status: S_ON, remark: ''})
const pd = ref(false);
const md = ref(false);
const curRole = ref<any>(null);
const menuTreeData = ref<any[]>([]);
const checkedLeafs = ref<number[]>([])
const treeRef = ref<any>(null)
const memberUsernames = ref<string[]>([])
const dirUsers = ref<any[]>([])
const dirLoading = ref(false)

function scopeLabel(s: string) {
  return {ALL: '全部', DEPT: '本部门', SELF: '本人'}[s] || s
}

async function load(p?: number) {
  if (p) q.page = p;
  loading.value = true;
  try {
    const d = await api.rolePage(q);
    rows.value = d.records;
    total.value = d.total
  } finally {
    loading.value = false
  }
}

function openForm(row?: any) {
  Object.assign(form, row ? {...row} : {
    id: 0,
    code: '',
    name: '',
    sort: 0,
    dataScope: 'SELF',
    status: S_ON,
    remark: ''
  });
  dlg.value = true
}

async function save() {
  const body = {
    code: form.code,
    name: form.name,
    sort: form.sort,
    dataScope: form.dataScope,
    status: form.status,
    remark: form.remark
  }
  if (form.id) await api.roleUpdate(form.id, body); else await api.roleCreate(body)
  ElMessage.success('保存成功');
  dlg.value = false;
  load()
}

async function del(row: any) {
  await ElMessageBox.confirm('删除角色 ' + row.name + '？', '确认', {type: 'warning'});
  await api.roleDelete(row.id);
  load()
}

function leafIds(nodes: any[], acc: number[] = []) {
  for (const n of nodes) {
    if (n.children && n.children.length) leafIds(n.children, acc); else acc.push(n.id)
  }
  return acc
}

async function openPerms(row: any) {
  curRole.value = row
  checkedLeafs.value = []
  if (!menuTreeData.value.length) menuTreeData.value = await api.menuTree()
  const ids: number[] = await api.roleMenus(row.id)
  const all = leafIds(menuTreeData.value)
  checkedLeafs.value = ids.filter(i => all.includes(i))   // 半选父级交给 el-tree 自动推导
  pd.value = true
  await nextTick()
  treeRef.value?.setCheckedKeys(checkedLeafs.value, false)
}

async function savePerms() {
  const ids = [...treeRef.value.getCheckedKeys(), ...treeRef.value.getHalfCheckedKeys()]
  await api.roleAssignMenus(curRole.value.id, ids)
  ElMessage.success('已保存；该角色用户下次 /auth/me 生效');
  pd.value = false
}

async function openMembers(row: any) {
  curRole.value = row
  md.value = true
  dirLoading.value = true
  try {
    const [members, users] = await Promise.all([
      api.roleMembers(row.id),
      api.directoryUsers('', 200).catch(() => [])
    ])
    memberUsernames.value = (Array.isArray(members) ? members : []).map((m: any) => m.username)
    dirUsers.value = Array.isArray(users) ? users : []
  } finally {
    dirLoading.value = false
  }
}

async function saveMembers() {
  await api.roleAssignMembers(curRole.value.id, memberUsernames.value)
  ElMessage.success('成员授权已保存')
  md.value = false
}

onMounted(load)
</script>