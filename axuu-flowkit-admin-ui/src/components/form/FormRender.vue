<template>
  <el-form :model="model" label-width="110px">
    <el-form-item v-for="f in visibleList" :key="f.field" :label="f.label || f.field"
                  :required="!!f.required || lv(f) === 'REQUIRED'">
      <el-input v-if="!f.type || f.type === 'string'" v-model="model[f.field]" :placeholder="f.placeholder || ''"
                :disabled="lv(f) === 'READ'"/>
      <el-input v-else-if="f.type === 'textarea'" v-model="model[f.field]" type="textarea" :rows="3"
                :disabled="lv(f) === 'READ'"/>
      <el-input-number v-else-if="f.type === 'number'" v-model="model[f.field]" style="width:100%"
                       :disabled="lv(f) === 'READ'"/>
      <el-switch v-else-if="f.type === 'boolean'" v-model="model[f.field]" :disabled="lv(f) === 'READ'"/>
      <el-select v-else-if="f.type === 'select'" v-model="model[f.field]" style="width:100%"
                 :disabled="lv(f) === 'READ'">
        <el-option v-for="o in f.options || []" :key="optVal(o)" :label="optLabel(o)" :value="optVal(o)"/>
      </el-select>
      <el-date-picker v-else-if="f.type === 'date'" v-model="model[f.field]" type="date" value-format="YYYY-MM-DD"
                      style="width:100%" :disabled="lv(f) === 'READ'"/>
      <el-input v-else v-model="model[f.field]" :disabled="lv(f) === 'READ'"/>
    </el-form-item>
    <el-form-item v-if="!visibleList.length">
      <el-text type="info">{{ list.length ? '当前节点无可写字段（字段权限控制）' : '该表单未配置字段' }}</el-text>
    </el-form-item>
  </el-form>
</template>

<script setup lang="ts">
import {computed} from 'vue'

/**
 * 表单动态渲染（M4a 基础版 + M14 字段级权限）。
 * perms = {field: EDIT|READ|HIDDEN|REQUIRED}：HIDDEN 不渲染、READ 只读、REQUIRED 强制必填；
 * 安全边界在 admin 服务端提交裁剪（这里只管呈现）。
 */
const props = defineProps<{ fields: any; model: Record<string, any>; perms?: Record<string, string> }>()
const list = computed<any[]>(() => {
  if (Array.isArray(props.fields)) return props.fields
  try {
    const j = JSON.parse(props.fields || '[]');
    return Array.isArray(j) ? j : []
  } catch {
    return []
  }
})
const lv = (f: any) => props.perms?.[f.field] || 'EDIT'
const visibleList = computed(() => list.value.filter(f => lv(f) !== 'HIDDEN'))
const optVal = (o: any) => (o && typeof o === 'object' ? (o.value ?? o.label) : o)
const optLabel = (o: any) => (o && typeof o === 'object' ? (o.label ?? o.value) : o)
</script>