<template>
  <div class="ff-head">
    <div><h2>流程分析</h2>
      <p class="desc">双引擎历史聚合 · 节点耗时 / 滞留预警 / 退回记录（30s 缓存）</p></div>
    <div class="spacer"></div>
    <el-radio-group v-model="days" size="small" @change="loadAll">
      <el-radio-button :value="7">7 天</el-radio-button>
      <el-radio-button :value="30">30 天</el-radio-button>
    </el-radio-group>
  </div>

  <el-row :gutter="14" v-loading="loading">
    <el-col :span="6">
      <div class="kpi lavender">
        <div class="num">{{ ov.started ?? '-' }}</div>
        <div class="lbl">发起（近 {{ days }} 天）</div>
      </div>
    </el-col>
    <el-col :span="6">
      <div class="kpi peach">
        <div class="num">{{ ov.finished ?? '-' }}</div>
        <div class="lbl">办结实例</div>
      </div>
    </el-col>
    <el-col :span="6">
      <div class="kpi ochre">
        <div class="num">{{ dur(ov.avgFinishMs) }}</div>
        <div class="lbl">平均办结周期</div>
      </div>
    </el-col>
    <el-col :span="6">
      <div class="kpi" :class="Number(ov.returnRate) > 10 ? 'pink' : 'cream'">
        <div class="num">{{ ov.returnRate ?? '-' }}%</div>
        <div class="lbl">退回率（办结口径）</div>
      </div>
    </el-col>
  </el-row>

  <el-card shadow="never" style="margin-top:14px">
    <template #header>发起 / 办结趋势（{{ trendDays }} 天）</template>
    <div class="chart">
      <div class="bars">
        <div class="bar-item" v-for="d in trend" :key="d.date">
          <div class="pair">
            <div class="bar started" :style="{ height: barH(d.started) + 'px' }" :title="'发起 ' + d.started"></div>
            <div class="bar finished" :style="{ height: barH(d.finished) + 'px' }" :title="'办结 ' + d.finished"></div>
          </div>
          <div class="day">{{ d.date.slice(5) }}</div>
        </div>
      </div>
      <div class="legend"><span><i class="sq started"/>发起</span><span><i class="sq finished"/>办结</span></div>
    </div>
  </el-card>

  <el-row :gutter="14" style="margin-top:14px">
    <el-col :span="12">
      <el-card shadow="never">
        <template #header>节点耗时 TOP（近 {{ days }} 天办结）</template>
        <el-table :data="nodes" size="small" border>
          <el-table-column prop="processKey" label="流程" width="130" show-overflow-tooltip/>
          <el-table-column prop="name" label="节点" min-width="130" show-overflow-tooltip/>
          <el-table-column prop="count" label="办结数" width="70"/>
          <el-table-column label="平均耗时" width="100">
            <template #default="{ row }">{{ dur(row.avgMs) }}</template>
          </el-table-column>
          <el-table-column label="最长" width="100">
            <template #default="{ row }">{{ dur(row.maxMs) }}</template>
          </el-table-column>
        </el-table>
      </el-card>
    </el-col>
    <el-col :span="12">
      <el-card shadow="never">
        <template #header>滞留预警（在办任务等待最久）</template>
        <el-table :data="pending" size="small" border>
          <el-table-column label="引擎" width="96">
            <template #default="{ row }">
              <el-tag size="small" effect="plain" :type="row.engine==='camunda'?'warning':'primary'">{{
                  row.engine
                }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="name" label="任务" min-width="120" show-overflow-tooltip/>
          <el-table-column prop="assignee" label="办理人" width="90"/>
          <el-table-column label="已滞留" width="100">
            <template #default="{ row }"><span :class="{ warn: row.waitingMs > 86400000 }">{{
                dur(row.waitingMs)
              }}</span></template>
          </el-table-column>
          <el-table-column label="动作" width="70">
            <template #default="{ row }">
              <el-button link type="primary" @click="goInstance(row)">追踪</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-card>
    </el-col>
  </el-row>

  <el-card shadow="never" style="margin-top:14px">
    <template #header>最近退回记录</template>
    <el-table :data="returns" size="small" border>
      <el-table-column label="时间" width="150">
        <template #default="{ row }">{{ fmt(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="引擎" width="96">
        <template #default="{ row }">{{ row.engine }}</template>
      </el-table-column>
      <el-table-column prop="fromActivity" label="退回源节点" width="130"/>
      <el-table-column prop="result" label="退回说明" min-width="220" show-overflow-tooltip/>
      <el-table-column label="动作" width="70">
        <template #default="{ row }">
          <el-button link type="primary" @click="goPid(row)">实例</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-empty v-if="!returns.length && !loading" :image-size="50" description="近期无退回记录"/>
    <div class="pager" style="margin-top:10px">
      <el-pagination background layout="total, prev, pager, next" :total="returnsTotal"
                     v-model:current-page="returnsPage" @change="loadReturns"/>
    </div>
  </el-card>
</template>

<script setup lang="ts">
import {computed, onMounted, ref} from 'vue'
import {useRouter} from 'vue-router'
import * as bpm from '@/api/bpm'

const router = useRouter()
const days = ref(7)
const trendDays = 14
const ov = ref<any>({});
const trend = ref<any[]>([]);
const nodes = ref<any[]>([])
const pending = ref<any[]>([]);
const returns = ref<any[]>([]);
const loading = ref(false)
const returnsPage = ref(1);
const returnsTotal = ref(0)

function dur(ms: any) {
  const v = Number(ms || 0)
  if (!v) return '0'
  if (v > 86400000) return Math.round(v / 86400000 * 10) / 10 + ' 天'
  if (v > 3600000) return Math.round(v / 3600000 * 10) / 10 + ' 小时'
  if (v > 60000) return Math.round(v / 60000) + ' 分'
  return Math.round(v / 1000) + ' 秒'
}

function fmt(s: string) {
  if (!s) return '-'
  const d = new Date(s)
  if (isNaN(d.getTime())) return String(s).replace('T', ' ').slice(0, 19)
  const p = (n: number) => String(n).padStart(2, '0')
  return `${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}

const maxTrend = computed(() => Math.max(1, ...trend.value.flatMap(d => [Number(d.started), Number(d.finished)])))

function barH(v: number) {
  return Math.max(3, Math.round(Number(v) / maxTrend.value * 120))
}

function goInstance(row: any) {
  router.push({path: '/work/instance', query: {engine: row.engine, pid: row.processInstanceId}})
}

function goPid(row: any) {
  router.push({path: '/work/instance', query: {engine: row.engine, pid: row.processInstanceId}})
}

async function loadReturns() {
  const p = await bpm.biReturns({page: returnsPage.value, size: 10}) || {}
  returns.value = p.records || [];
  returnsTotal.value = p.total || 0
}

async function loadAll() {
  loading.value = true
  try {
    const [o, t, n, p] = await Promise.all([
      bpm.biOverview(days.value), bpm.biTrend(trendDays), bpm.biNodeStats(days.value), bpm.biPending()])
    ov.value = o;
    trend.value = t || [];
    nodes.value = n || [];
    pending.value = p || []
    returnsPage.value = 1
    await loadReturns()
  } finally {
    loading.value = false
  }
}

onMounted(loadAll)
</script>

<style scoped>
.kpi {
  background: var(--color-surface-card);
  color: var(--color-ink);
  border-radius: var(--radius-xl);
  padding: 20px 22px;
}

.kpi.lavender {
  background: var(--color-brand-lavender);
  color: var(--color-ink);
}

.kpi.peach {
  background: var(--color-brand-peach);
  color: var(--color-ink);
}

.kpi.ochre {
  background: var(--color-brand-ochre);
  color: var(--color-ink);
}

.kpi.cream {
  background: var(--color-surface-card);
  color: var(--color-ink);
}

.kpi.pink {
  background: var(--color-brand-pink);
  color: var(--color-on-primary);
}

.kpi .num {
  font-family: var(--font-display);
  font-size: 32px;
  font-weight: 500;
  letter-spacing: -0.8px;
  line-height: 1.1;
  font-variant-numeric: tabular-nums;
}

.kpi .lbl {
  font-size: 13px;
  font-weight: 500;
  opacity: 0.84;
  margin-top: 8px;
}

.chart {
  position: relative;
}

.bars {
  display: flex;
  align-items: flex-end;
  gap: 10px;
  height: 164px;
  padding: 0 6px;
}

.bar-item {
  flex: 1;
  text-align: center;
}

.pair {
  display: flex;
  gap: 3px;
  align-items: flex-end;
  justify-content: center;
  height: 140px;
}

.bar {
  width: 42%;
  max-width: 18px;
  border-radius: 5px 5px 1px 1px;
  transition: opacity 0.15s;
}

.bar-item:hover .bar {
  opacity: 0.82;
}

.bar.started {
  background: var(--color-brand-teal);
}

.bar.finished {
  background: var(--color-success);
}

.day {
  color: var(--color-muted-soft);
  font-family: var(--font-mono);
  font-size: 10px;
  margin-top: 6px;
}

.legend {
  display: flex;
  gap: 18px;
  justify-content: center;
  margin-top: 10px;
  color: var(--color-muted);
  font-size: 12px;
  font-weight: 500;
}

.legend .sq {
  display: inline-block;
  width: 10px;
  height: 10px;
  border-radius: 3px;
  margin-right: 6px;
  vertical-align: -1px;
}

.legend .sq.started {
  background: var(--color-brand-teal);
}

.legend .sq.finished {
  background: var(--color-success);
}

.warn {
  color: var(--color-brand-pink);
  font-weight: 600;
}
</style>