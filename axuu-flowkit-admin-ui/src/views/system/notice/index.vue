<template>
  <div class="ff-head">
    <div><h2>消息中心</h2>
      <p class="desc">站内信 · 催办/驳回/办结/抄送通知</p></div>
    <div class="spacer"></div>
  </div>
  <div class="page-card">
    <div class="toolbar">
      <el-checkbox v-model="onlyUnread" @change="load(1)">只看未读</el-checkbox>
      <div class="spacer"/>
      <el-badge :value="unread" :hidden="!unread" type="danger"><span
          style="font-size:12px;color:var(--color-ink-subtle)">未读消息</span></el-badge>
      <el-button size="small" @click="readAll">全部已读</el-button>
    </div>
    <el-table v-if="!isMobile" :data="rows" border v-loading="loading">
      <el-table-column width="60">
        <template #default="{ row }">
          <el-badge is-dot :hidden="!!row.readFlag"><span style="width:6px"/></el-badge>
        </template>
      </el-table-column>
      <el-table-column prop="title" label="标题" width="180"/>
      <el-table-column prop="content" label="内容" min-width="300" show-overflow-tooltip/>
      <el-table-column prop="templateCode" label="类型" width="170">
        <template #default="{ row }">
          <el-tag size="small" effect="plain">{{ row.templateCode }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="createdAt" label="时间" width="180"/>
      <el-table-column label="操作" width="110">
        <template #default="{ row }">
          <el-button v-if="!row.readFlag" link type="primary" @click="read(row)">标记已读</el-button>
          <el-text v-else type="info" size="small">已读</el-text>
        </template>
      </el-table-column>
    </el-table>
    <div v-else class="m-list" v-loading="loading">
      <div class="m-card" v-for="row in rows" :key="row.id" :class="{ unread: !row.readFlag }">
        <div class="mc-head"><b>{{ row.title }}</b>
          <el-tag v-if="!row.readFlag" size="small" type="danger" effect="light">未读</el-tag>
        </div>
        <div class="mc-sub" style="white-space:normal">{{ row.content }}</div>
        <div class="mc-foot"><span>{{ row.createdAt }}</span>
          <el-button v-if="!row.readFlag" link type="primary" size="small" @click="read(row)">标记已读</el-button>
        </div>
      </div>
      <el-empty v-if="!rows.length && !loading" :image-size="50" description="暂无消息"/>
    </div>
    <div class="pager" v-if="!isMobile">
      <el-pagination background layout="total, prev, pager, next" :total="total" v-model:current-page="page"
                     @change="load()"/>
    </div>
  </div>
</template>

<script setup lang="ts">
import {onMounted, ref} from 'vue'
import {isMobile} from '@/utils/device'
import {ElMessage} from 'element-plus'
import * as bpm from '@/api/bpm'

const rows = ref<any[]>([]);
const total = ref(0);
const page = ref(1);
const loading = ref(false)
const onlyUnread = ref(false);
const unread = ref(0)

async function load(p?: number) {
  if (p) page.value = p
  loading.value = true
  try {
    const d = await bpm.noticePage({page: page.value, size: 10, unread: onlyUnread.value ? true : undefined})
    rows.value = d.records;
    total.value = d.total
    unread.value = await bpm.noticeUnread()
  } finally {
    loading.value = false
  }
}

async function read(row: any) {
  await bpm.noticeRead(row.id);
  load()
}

async function readAll() {
  await bpm.noticeReadAll();
  ElMessage.success('已全部标记已读');
  load(1)
}

onMounted(load)
</script>