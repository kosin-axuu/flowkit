<template>
  <div>
    <div class="org-banner">
      <div class="org-banner-left">
        <span>当前引擎：<b>{{ engine }}</b>（经 HTTP/HMAC 代理，Admin 不直连引擎库）</span>
        <el-tag size="small" :type="cfg.managed ? 'success' : 'info'">
          {{ cfg.managed ? 'MANAGED（启用校验与数据权限）' : 'EXTERNAL（外部自管组织，不校验处理人）' }}
        </el-tag>
        <el-tag v-if="cfg.managed" size="small" type="warning">
          兜底策略：{{ cfg.invalidAssigneePolicy || 'REJECT' }}
        </el-tag>
      </div>
      <div class="org-banner-right">
        <el-input v-model="tenantId" placeholder="租户编码（留空=公共）" clearable style="width:170px"
                  @keyup.enter="reloadAll"/>
        <el-button @click="reloadAll">刷新</el-button>
      </div>
    </div>

    <el-tabs v-model="subTab" type="card">
      <!-- 1. 部门组织 -->
      <el-tab-pane label="部门组织" name="depts">
        <div class="toolbar">
          <el-button type="primary" v-perm="'system:access:update'" @click="openDeptDialog()">新增部门</el-button>
        </div>
        <el-table :data="depts" border size="small" v-loading="loading">
          <el-table-column prop="deptCode" label="部门编码" width="140"/>
          <el-table-column prop="name" label="部门名称" min-width="140"/>
          <el-table-column prop="parentCode" label="上级编码" width="120"/>
          <el-table-column prop="ancestors" label="祖先路径" min-width="150" show-overflow-tooltip/>
          <el-table-column prop="leaderUser" label="负责人" width="110"/>
          <el-table-column prop="sort" label="排序" width="70"/>
          <el-table-column label="状态" width="80">
            <template #default="{ row }">
              <el-tag size="small" :type="row.status === 1 ? 'success' : 'info'">{{
                  row.status === 1 ? '启用' : '停用'
                }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="130" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" v-perm="'system:access:update'" @click="openDeptDialog(row)">编辑
              </el-button>
              <el-button link type="danger" v-perm="'system:access:update'" @click="removeDept(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <!-- 2. 人员管理 -->
      <el-tab-pane label="人员管理" name="users">
        <div class="toolbar">
          <el-input v-model="userKeyword" placeholder="账号/姓名搜索" clearable style="width:180px"
                    @keyup.enter="loadUsers"/>
          <el-button @click="loadUsers">查询</el-button>
          <el-button type="primary" v-perm="'system:access:update'" @click="openUserDialog()">新增人员</el-button>
        </div>
        <el-table :data="users" border size="small" v-loading="loading">
          <el-table-column prop="username" label="账号" width="130"/>
          <el-table-column prop="nickname" label="姓名" width="120"/>
          <el-table-column prop="deptCode" label="所属部门" width="120"/>
          <el-table-column label="角色" min-width="160">
            <template #default="{ row }">
              <el-tag v-for="rc in (row.roleCodes || [])" :key="rc" size="small" style="margin-right:4px">{{
                  rc
                }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="email" label="邮箱" min-width="140" show-overflow-tooltip/>
          <el-table-column label="状态" width="80">
            <template #default="{ row }">
              <el-tag size="small" :type="row.status === 1 ? 'success' : 'info'">{{
                  row.status === 1 ? '启用' : '停用'
                }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="130" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" v-perm="'system:access:update'" @click="openUserDialog(row)">编辑
              </el-button>
              <el-button link type="danger" v-perm="'system:access:update'" @click="removeUser(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <!-- 3. 角色与数据权限 -->
      <el-tab-pane label="角色与数据权限" name="roles">
        <div class="toolbar">
          <el-button type="primary" v-perm="'system:access:update'" @click="openRoleDialog()">新增角色</el-button>
        </div>
        <el-table :data="roles" border size="small" v-loading="loading">
          <el-table-column prop="roleCode" label="角色编码" width="140"/>
          <el-table-column prop="name" label="角色名称" width="140"/>
          <el-table-column label="数据权限" width="140">
            <template #default="{ row }">
              <el-tag size="small" type="primary">{{ row.dataScope }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="自定义部门" min-width="140">
            <template #default="{ row }">{{ (row.customDeptCodes || []).join(', ') || '-' }}</template>
          </el-table-column>
          <el-table-column label="成员数" width="80">
            <template #default="{ row }">{{ (row.usernames || []).length }}</template>
          </el-table-column>
          <el-table-column label="状态" width="80">
            <template #default="{ row }">
              <el-tag size="small" :type="row.status === 1 ? 'success' : 'info'">{{
                  row.status === 1 ? '启用' : '停用'
                }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="130" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" v-perm="'system:access:update'" @click="openRoleDialog(row)">编辑
              </el-button>
              <el-button link type="danger" v-perm="'system:access:update'" @click="removeRole(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <!-- 部门弹窗 -->
    <el-dialog v-model="deptVisible" title="引擎部门配置" width="460px">
      <el-form :model="deptForm" label-width="90px">
        <el-form-item label="部门编码">
          <el-input v-model="deptForm.deptCode" placeholder="如 TECH"/>
        </el-form-item>
        <el-form-item label="部门名称">
          <el-input v-model="deptForm.name" placeholder="如 研发中心"/>
        </el-form-item>
        <el-form-item label="上级编码">
          <el-input v-model="deptForm.parentCode" placeholder="留空表示根部门"/>
        </el-form-item>
        <el-form-item label="负责人">
          <el-input v-model="deptForm.leaderUser" placeholder="负责人账号（用于 LEADER 兜底）"/>
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="deptForm.sort" :min="0"/>
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="deptForm.status">
            <el-radio :value="1">启用</el-radio>
            <el-radio :value="0">停用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="deptVisible = false">取消</el-button>
        <el-button type="primary" @click="submitDept">保存</el-button>
      </template>
    </el-dialog>

    <!-- 人员弹窗 -->
    <el-dialog v-model="userVisible" title="引擎人员配置" width="480px">
      <el-form :model="userForm" label-width="90px">
        <el-form-item label="账号">
          <el-input v-model="userForm.username" placeholder="如 zhang"/>
        </el-form-item>
        <el-form-item label="姓名">
          <el-input v-model="userForm.nickname" placeholder="如 张三"/>
        </el-form-item>
        <el-form-item label="所属部门">
          <el-select v-model="userForm.deptCode" clearable filterable allow-create style="width:100%">
            <el-option v-for="d in depts" :key="d.deptCode" :label="d.name + ' (' + d.deptCode + ')'"
                       :value="d.deptCode"/>
          </el-select>
        </el-form-item>
        <el-form-item label="绑定角色">
          <el-select v-model="userForm.roleCodes" multiple clearable filterable allow-create style="width:100%">
            <el-option v-for="r in roles" :key="r.roleCode" :label="r.name + ' (' + r.roleCode + ')'"
                       :value="r.roleCode"/>
          </el-select>
        </el-form-item>
        <el-form-item label="邮箱">
          <el-input v-model="userForm.email"/>
        </el-form-item>
        <el-form-item label="手机号">
          <el-input v-model="userForm.mobile"/>
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="userForm.status">
            <el-radio :value="1">启用</el-radio>
            <el-radio :value="0">停用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="userVisible = false">取消</el-button>
        <el-button type="primary" @click="submitUser">保存</el-button>
      </template>
    </el-dialog>

    <!-- 角色弹窗 -->
    <el-dialog v-model="roleVisible" title="引擎角色与数据权限" width="480px">
      <el-form :model="roleForm" label-width="100px">
        <el-form-item label="角色编码">
          <el-input v-model="roleForm.roleCode" placeholder="如 DEPT_MGR"/>
        </el-form-item>
        <el-form-item label="角色名称">
          <el-input v-model="roleForm.name" placeholder="如 部门经理"/>
        </el-form-item>
        <el-form-item label="数据权限">
          <el-select v-model="roleForm.dataScope" style="width:100%">
            <el-option label="ALL（全部实例）" value="ALL"/>
            <el-option label="DEPT_AND_CHILD（本部门及下级）" value="DEPT_AND_CHILD"/>
            <el-option label="DEPT_ONLY（仅本部门）" value="DEPT_ONLY"/>
            <el-option label="CUSTOM_DEPT（自定义部门）" value="CUSTOM_DEPT"/>
            <el-option label="SELF（仅本人发起/参与）" value="SELF"/>
          </el-select>
        </el-form-item>
        <el-form-item v-if="roleForm.dataScope === 'CUSTOM_DEPT'" label="自定义部门">
          <el-select v-model="roleForm.customDeptCodes" multiple clearable filterable allow-create style="width:100%">
            <el-option v-for="d in depts" :key="d.deptCode" :label="d.name + ' (' + d.deptCode + ')'"
                       :value="d.deptCode"/>
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="roleForm.status">
            <el-radio :value="1">启用</el-radio>
            <el-radio :value="0">停用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="roleForm.remark"/>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="roleVisible = false">取消</el-button>
        <el-button type="primary" @click="submitRole">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import {reactive, ref, watch} from 'vue'
import {ElMessage, ElMessageBox} from 'element-plus'
import * as api from '@/api/system'

const props = defineProps<{ engine: string }>()

const subTab = ref('depts')
const tenantId = ref('')
const loading = ref(false)
const cfg = reactive<any>({mode: 'external', managed: false, invalidAssigneePolicy: 'REJECT'})
const depts = ref<any[]>([])
const users = ref<any[]>([])
const roles = ref<any[]>([])
const userKeyword = ref('')

const deptVisible = ref(false)
const deptForm = reactive<any>({deptCode: '', name: '', parentCode: '', leaderUser: '', sort: 0, status: 1})
const userVisible = ref(false)
const userForm = reactive<any>({
  username: '',
  nickname: '',
  deptCode: '',
  roleCodes: [],
  email: '',
  mobile: '',
  status: 1
})
const roleVisible = ref(false)
const roleForm = reactive<any>({roleCode: '', name: '', dataScope: 'SELF', customDeptCodes: [], status: 1, remark: ''})

async function reloadAll() {
  loading.value = true
  try {
    const [c, d, u, r] = await Promise.all([
      api.engineOrgConfig(props.engine).catch(() => ({mode: 'external', managed: false})),
      api.engineOrgDepts(props.engine, tenantId.value).catch(() => []),
      api.engineOrgUsers(props.engine, {
        tenantId: tenantId.value || undefined,
        keyword: userKeyword.value || undefined
      }).catch(() => []),
      api.engineOrgRoles(props.engine, tenantId.value).catch(() => [])
    ])
    Object.assign(cfg, c || {})
    depts.value = d || []
    users.value = u || []
    roles.value = r || []
  } finally {
    loading.value = false
  }
}

async function loadUsers() {
  users.value = await api.engineOrgUsers(props.engine, {
    tenantId: tenantId.value || undefined,
    keyword: userKeyword.value || undefined
  }).catch(() => [])
}

function openDeptDialog(row?: any) {
  Object.assign(deptForm, row
      ? {
        deptCode: row.deptCode,
        name: row.name,
        parentCode: row.parentCode || '',
        leaderUser: row.leaderUser || '',
        sort: row.sort || 0,
        status: row.status ?? 1
      }
      : {deptCode: '', name: '', parentCode: '', leaderUser: '', sort: 0, status: 1})
  deptVisible.value = true
}

async function submitDept() {
  await api.engineOrgDeptSave(props.engine, {...deptForm}, tenantId.value)
  ElMessage.success('部门已保存')
  deptVisible.value = false
  reloadAll()
}

async function removeDept(row: any) {
  await ElMessageBox.confirm('删除部门 ' + row.deptCode + '？', '确认', {type: 'warning'})
  await api.engineOrgDeptDelete(props.engine, row.deptCode, tenantId.value)
  ElMessage.success('已删除')
  reloadAll()
}

function openUserDialog(row?: any) {
  Object.assign(userForm, row
      ? {
        username: row.username,
        nickname: row.nickname,
        deptCode: row.deptCode || '',
        roleCodes: [...(row.roleCodes || [])],
        email: row.email || '',
        mobile: row.mobile || '',
        status: row.status ?? 1
      }
      : {username: '', nickname: '', deptCode: '', roleCodes: [], email: '', mobile: '', status: 1})
  userVisible.value = true
}

async function submitUser() {
  await api.engineOrgUserSave(props.engine, {...userForm}, tenantId.value)
  ElMessage.success('人员已保存')
  userVisible.value = false
  reloadAll()
}

async function removeUser(row: any) {
  await ElMessageBox.confirm('删除人员 ' + row.username + '？', '确认', {type: 'warning'})
  await api.engineOrgUserDelete(props.engine, row.username, tenantId.value)
  ElMessage.success('已删除')
  reloadAll()
}

function openRoleDialog(row?: any) {
  Object.assign(roleForm, row
      ? {
        roleCode: row.roleCode,
        name: row.name,
        dataScope: row.dataScope || 'SELF',
        customDeptCodes: [...(row.customDeptCodes || [])],
        status: row.status ?? 1,
        remark: row.remark || ''
      }
      : {roleCode: '', name: '', dataScope: 'SELF', customDeptCodes: [], status: 1, remark: ''})
  roleVisible.value = true
}

async function submitRole() {
  await api.engineOrgRoleSave(props.engine, {...roleForm}, tenantId.value)
  ElMessage.success('角色已保存')
  roleVisible.value = false
  reloadAll()
}

async function removeRole(row: any) {
  await ElMessageBox.confirm('删除角色 ' + row.roleCode + '？', '确认', {type: 'warning'})
  await api.engineOrgRoleDelete(props.engine, row.roleCode, tenantId.value)
  ElMessage.success('已删除')
  reloadAll()
}

watch(() => props.engine, () => reloadAll(), {immediate: true})
</script>

<style scoped>
.org-banner {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  background: var(--color-surface-raised);
  border: 1px solid var(--color-border-subtle);
  border-radius: var(--radius-md);
  padding: 12px 14px;
  margin-bottom: 14px;
  font-size: 13px;
}

.org-banner-left, .org-banner-right {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
</style>
