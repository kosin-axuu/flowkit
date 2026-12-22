<template>
  <div class="ff-head">
    <div><h2>我的抄送</h2>
      <p class="desc">节点办结时按抄送策略送达 · 查看即定位流程实例</p></div>
    <div class="spacer"></div>
  </div>
  <div class="page-card">
    <div class="toolbar">
      <el-select v-model="q.readFlag" placeholder="阅读状态" clearable style="width:130px" @change="load">
        <el-option label="未读" :value="0"/>
        <el-option label="已读" :value="1"/>
      </el-select>
      <el-button type="primary" @click="load">查询</el-button>
      <div class="spacer"/>
      <el-tag v-if="unread > 0" type="danger" effect="light" style="margin-right:8px">未读 {{ unread }}</el-tag>
      <el-button v-perm="'bpm:cc:read'" :disabled="!unread" @click="readAll">全部已读</el-button>
    </div>
    <el-table v-if="!isMobile" :data="rows" v-loading="loading" border>
      <el-table-column prop="processName" label="流程名称" min-width="170" show-overflow-tooltip/>
      <el-table-column prop="nodeName" label="办结节点" width="150" show-overflow-tooltip/>
      <el-table-column prop="fromUser" label="办结人" width="100"/>
      <el-table-column label="抄送时间" width="150">
        <template #default="{ row }">{{ fmt(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="80">
        <template #default="{ row }">
          <el-tag size="small" effect="light" :type="row.readFlag === 0 ? 'danger' : 'info'">
            {{ row.readFlag === 0 ? '未读' : '已读' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="210" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="view(row)">查看实例</el-button>
          <el-button v-if="row.readFlag === 0" v-perm="'bpm:cc:read'" link type="success" @click="read(row)">已读
          </el-button>
          <el-button link type="danger" @click="del(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div v-else class="m-list" v-loading="loading">
      <div class="m-card" v-for="row in rows" :key="row.id">
        <div class="mc-head"><b>{{ row.processName }}</b>
          <el-tag size="small" effect="light" :type="row.readFlag === 0 ? 'danger' : 'info'">
            {{ row.readFlag === 0 ? '未读' : '已读' }}
          </el-tag>
        </div>
        <div class="mc-sub">节点「{{ row.nodeName }}」 · {{ row.fromUser }} · {{ fmt(row.createdAt) }}</div>
        <div class="mc-acts">
          <el-button size="small" type="primary" plain @click="view(row)">查看实例</el-button>
          <el-button v-if="row.readFlag === 0" v-perm="'bpm:cc:read'" size="small" type="success" plain
                     @click="read(row)">已读
          </el-button>
          <el-button size="small" text type="danger" @click="del(row)">删除</el-button>
        </div>
      </div>
      <el-empty v-if="!rows.length && !loading" :image-size="50" description="暂无抄送"/>
    </div>
    <div class="pager" v-if="!isMobile">
      <el-pagination v-model:current-page="q.page" :page-size="q.size" :total="total" layout="total, prev, pager, next"
                     @current-change="load"/>
    </div>
  </div>
</template>

<script setup lang="ts">
import {onMounted, reactive, ref} from 'vue'
import {isMobile} from '@/utils/device'
import {useRouter} from 'vue-router'
import {ElMessage} from 'element-plus'
import * as bpm from '@/api/bpm'

const router = useRouter()
const rows = ref<any[]>([]);
const loading = ref(false);
const total = ref(0);
const unread = ref(0)
const q = reactive<any>({page: 1, size: 10, readFlag: undefined as any})

function fmt(s: string) {
  if (!s) return '-'
  const d = new Date(s)
  if (isNaN(d.getTime())) return s
  const p = (n: number) => String(n).padStart(2, '0')
  return `${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}

async function load() {
  loading.value = true
  try {
    const p = await bpm.ccPage({page: q.page, size: q.size, readFlag: q.readFlag ?? undefined})
    rows.value = p?.records || [];
    total.value = p?.total || 0
    unread.value = Number(await bpm.ccUnread()) || 0
  } finally {
    loading.value = false
  }
}

async function read(row: any) {
  await bpm.ccRead(row.id);
  ElMessage.success('已标记已读');
  load()
}

async function readAll() {
  await bpm.ccReadAll();
  ElMessage.success('全部已读');
  load()
}

async function del(row: any) {
  await bpm.ccDel(row.id);
  load()
}

async function view(row: any) {
  if (row.readFlag === 0) await bpm.ccRead(row.id).catch(() => {
  })
  router.push({path: '/work/instance', query: {engine: row.engine, pid: row.processInstanceId}})
}

onMounted(load)
</script>