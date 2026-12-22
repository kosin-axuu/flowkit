<template>
  <div class="ff-head">
    <div><h2>菜单管理</h2>
      <p class="desc">目录 / 菜单 / 按钮三级维护 · 授权后登录即时生效</p></div>
    <div class="spacer"></div>
  </div>
  <div class="page-card">
    <div class="toolbar">
      <span style="color:var(--color-ink-subtle)">M=目录 C=菜单 F=按钮；C 型 component 对应 src/views 下路径（如 system/user/index）</span>
      <div class="spacer"/>
      <el-button type="primary" v-perm="'system:menu:create'" @click="openForm(null, 0)">新增菜单</el-button>
    </div>
    <el-table :data="tree" row-key="id" :tree-props="{ children: 'children' }" default-expand-all border
              v-loading="loading">
      <el-table-column prop="name" label="名称" min-width="160"/>
      <el-table-column prop="type" label="类型" width="80">
        <template #default="{ row }">
          <el-tag size="small" :type="row.type === 'F' ? 'warning' : row.type === 'C' ? 'primary' : 'info'">{{
              row.type
            }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="path" label="路由" width="130"/>
      <el-table-column prop="component" label="组件" width="190" show-overflow-tooltip/>
      <el-table-column prop="perms" label="权限标识" width="200" show-overflow-tooltip/>
      <el-table-column prop="sort" label="排序" width="70"/>
      <el-table-column label="操作" width="150" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" v-perm="'system:menu:update'" @click="openForm(row)">编辑</el-button>
          <el-button link type="danger" v-perm="'system:menu:delete'" @click="del(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="dlg" :title="form.id ? '编辑菜单' : '新增菜单'" width="500px">
      <el-form :model="form" label-width="90px">
        <el-form-item label="上级">
          <el-tree-select v-model="form.parentId" check-strictly :data="[{ id: 0, name: '顶级', children: tree }]"
                          :props="{ label: 'name', children: 'children' }" node-key="id" style="width:100%"/>
        </el-form-item>
        <el-form-item label="类型">
          <el-radio-group v-model="form.type">
            <el-radio value="M">目录</el-radio>
            <el-radio value="C">菜单</el-radio>
            <el-radio value="F">按钮</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="名称" required>
          <el-input v-model="form.name"/>
        </el-form-item>
        <el-form-item v-if="form.type !== 'F'" label="路由 path">
          <el-input v-model="form.path"/>
        </el-form-item>
        <el-form-item v-if="form.type === 'C'" label="组件 component">
          <el-input v-model="form.component" placeholder="system/user/index"/>
        </el-form-item>
        <el-form-item v-if="form.type !== 'M'" label="权限标识">
          <el-input v-model="form.perms" placeholder="system:user:list"/>
        </el-form-item>
        <el-form-item v-if="form.type !== 'F'" label="图标">
          <el-input v-model="form.icon" placeholder="Element 图标名，如 Setting"/>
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
import {S_ON} from '@/utils/dict'
import {onMounted, reactive, ref} from 'vue'
import {ElMessage, ElMessageBox} from 'element-plus'
import * as api from '@/api/system'

const tree = ref<any[]>([]);
const loading = ref(false)
const dlg = ref(false)
const form = reactive<any>({
  id: 0,
  parentId: 0,
  name: '',
  type: 'C',
  path: '',
  component: '',
  perms: '',
  icon: '',
  sort: 0,
  status: S_ON
})

async function load() {
  loading.value = true;
  try {
    tree.value = await api.menuTree()
  } finally {
    loading.value = false
  }
}

function openForm(row: any, parentId?: number) {
  if (row) Object.assign(form, {...row, children: undefined})
  else Object.assign(form, {
    id: 0,
    parentId: parentId ?? 0,
    name: '',
    type: parentId ? 'C' : 'M',
    path: '',
    component: '',
    perms: '',
    icon: '',
    sort: 0,
    status: S_ON
  })
  dlg.value = true
}

async function save() {
  const body = {
    parentId: form.parentId,
    name: form.name,
    type: form.type,
    path: form.path,
    component: form.component,
    perms: form.perms,
    icon: form.icon,
    sort: form.sort,
    status: form.status
  }
  if (form.id) await api.menuUpdate(form.id, body); else await api.menuCreate(body)
  ElMessage.success('保存成功；受影响用户刷新后菜单生效');
  dlg.value = false;
  load()
}

async function del(row: any) {
  await ElMessageBox.confirm('删除菜单「' + row.name + '」？', '确认', {type: 'warning'});
  await api.menuDelete(row.id);
  load()
}

onMounted(load)
</script>