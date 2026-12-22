<template>
  <div class="ff-head">
    <div><h2>表单管理</h2>
      <p class="desc">字段配置 · 设计器表单与工作台动态渲染的来源</p></div>
    <div class="spacer"></div>
  </div>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="q.keyword" placeholder="表单名" clearable style="width:180px" @keyup.enter="load(1)"/>
      <el-button type="primary" @click="load(1)">查询</el-button>
      <div class="spacer"/>
      <el-button type="primary" v-perm="'bpm:form:create'" @click="openForm()">新建表单</el-button>
    </div>
    <el-table :data="rows" border v-loading="loading">
      <el-table-column prop="id" label="ID" width="70"/>
      <el-table-column prop="name" label="名称" min-width="160"/>
      <el-table-column prop="remark" label="说明" min-width="160" show-overflow-tooltip/>
      <el-table-column label="字段数" width="90">
        <template #default="{ row }">{{ parse(row.fields).length }}</template>
      </el-table-column>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag size="small" :type="statusTag(row.status)">{{ statusText(row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="220" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" v-perm="'bpm:form:update'" @click="openForm(row)">设计</el-button>
          <el-button link type="info" @click="preview(row)">预览</el-button>
          <el-button link type="danger" v-perm="'bpm:form:delete'" @click="del(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination background layout="total, prev, pager, next" :total="total" v-model:current-page="q.page"
                     v-model:page-size="q.size" @change="load()"/>
    </div>

    <el-dialog v-model="dlg" :title="form.id ? '设计表单 · ' + form.name : '新建表单'" width="760px">
      <el-form inline size="small" style="margin-bottom:6px">
        <el-form-item label="名称">
          <el-input v-model="form.name" style="width:180px"/>
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="form.remark" style="width:240px"/>
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="form.status" style="width:110px">
            <el-option label="启用" :value="1"/>
            <el-option label="停用" :value="0"/>
          </el-select>
        </el-form-item>
      </el-form>
      <el-table :data="form.fields" border size="small">
        <el-table-column label="字段名(field)" width="150">
          <template #default="{ row }">
            <el-input v-model="row.field" size="small"/>
          </template>
        </el-table-column>
        <el-table-column label="标签" width="150">
          <template #default="{ row }">
            <el-input v-model="row.label" size="small"/>
          </template>
        </el-table-column>
        <el-table-column label="组件" width="130">
          <template #default="{ row }">
            <el-select v-model="row.type" size="small">
              <el-option v-for="t in typeOpts" :key="t.code" :label="t.label" :value="t.code"/>
            </el-select>
          </template>
        </el-table-column>
        <el-table-column label="必填" width="70" align="center">
          <template #default="{ row }">
            <el-checkbox v-model="row.required"/>
          </template>
        </el-table-column>
        <el-table-column label="选项（逗号分隔）">
          <template #default="{ row }">
            <el-input v-model="row.optionsText" size="small" :disabled="row.type !== 'select'"/>
          </template>
        </el-table-column>
        <el-table-column label="" width="60" align="center">
          <template #default="{ $index }">
            <el-button link type="danger" @click="form.fields.splice($index, 1)">删</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-button size="small" style="margin-top:8px" @click="addField">+ 添加字段</el-button>
      <template #footer>
        <el-button @click="dlg=false">取消</el-button>
        <el-button type="primary" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="pv" title="表单预览（与发起弹窗同一渲染器）" width="520px">
      <FormRender :fields="pvFields" :model="pvModel"/>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import {statusText, statusTag, S_ON} from '@/utils/dict'
import {computed, onMounted, reactive, ref} from 'vue'
import {ElMessage, ElMessageBox} from 'element-plus'
import * as bpm from '@/api/bpm'
import {useCapStore} from '@/stores/capability'

const cap = useCapStore()
const typeOpts = computed(() => cap.of('formtype').length ? cap.of('formtype') : [
  {code: 'string', label: '单行'}, {code: 'textarea', label: '多行'}, {code: 'number', label: '数字'},
  {code: 'select', label: '下拉'}, {code: 'date', label: '日期'}, {code: 'boolean', label: '开关'}])
cap.load()
import FormRender from '@/components/form/FormRender.vue'

const q = reactive<any>({page: 1, size: 10, keyword: ''})
const rows = ref<any[]>([]);
const total = ref(0);
const loading = ref(false)
const dlg = ref(false)
const form = reactive<any>({id: 0, name: '', remark: '', status: S_ON, fields: [] as any[]})
const pv = ref(false);
const pvFields = ref<any[]>([]);
const pvModel = reactive<any>({})

function parse(j: string) {
  try {
    const x = JSON.parse(j || '[]');
    return Array.isArray(x) ? x : []
  } catch {
    return []
  }
}

async function load(p?: number) {
  if (p) q.page = p;
  loading.value = true;
  try {
    const d = await bpm.formPage(q);
    rows.value = d.records;
    total.value = d.total
  } finally {
    loading.value = false
  }
}

function openForm(row?: any) {
  if (row) form.id = row.id, form.name = row.name, form.remark = row.remark, form.status = row.status,
      form.fields = parse(row.fields).map((f: any) => ({...f, optionsText: (f.options || []).join(',')}))
  else Object.assign(form, {id: 0, name: '', remark: '', status: S_ON, fields: []})
  dlg.value = true
}

function addField() {
  form.fields.push({field: '', label: '', type: 'string', required: false, optionsText: ''})
}

async function save() {
  const fields = form.fields.filter((f: any) => f.field).map((f: any) => ({
    field: f.field, label: f.label || f.field, type: f.type, required: !!f.required,
    ...(f.type === 'select' ? {options: (f.optionsText || '').split(',').map((s: string) => s.trim()).filter(Boolean)} : {})
  }))
  const body = {
    name: form.name,
    remark: form.remark,
    status: form.status,
    conf: JSON.stringify({labelWidth: '110px'}),
    fields: JSON.stringify(fields)
  }
  if (form.id) await bpm.formUpdate(form.id, body); else await bpm.formCreate(body)
  ElMessage.success('已保存');
  dlg.value = false;
  load()
}

function preview(row: any) {
  pvFields.value = parse(row.fields);
  pvFields.value.forEach(f => {
    pvModel[f.field] = f.type === 'number' ? undefined : f.type === 'boolean' ? false : ''
  });
  pv.value = true
}

async function del(row: any) {
  await ElMessageBox.confirm('删除表单 ' + row.name + '？', '确认', {type: 'warning'});
  await bpm.formDelete(row.id);
  load()
}

onMounted(load)
</script>
