<template>
  <div v-loading="loading">
    <div class="page-head">
      <div>
        <h2>运行态势</h2>
        <p class="dt">{{ today }}</p>
      </div>
      <div class="spacer"></div>
      <el-button :icon="Refresh" @click="load" :loading="loading">刷新</el-button>
      <el-button type="primary" :icon="Promotion" @click="$router.push('/work/task')">去办理待办</el-button>
    </div>

    <el-row :gutter="16" class="kpi-row">
      <el-col :xs="12" :sm="12" :md="6" v-for="c in cards" :key="c.t">
        <div class="kpi" :class="c.k === 'r' && Number(c.v) > 0 ? 'pink' : c.tone">
          <div class="kpi-top">
            <span class="lbl">{{ c.t }}</span>
            <span class="kpi-badge"><el-icon :size="16"><component :is="c.i"/></el-icon></span>
          </div>
          <div class="num">{{ c.v }}</div>
        </div>
      </el-col>
    </el-row>

    <el-row :gutter="16" class="panel-row" style="margin-top:16px">
      <el-col :xs="24" :md="14">
        <el-card shadow="never">
          <template #header>近 7 日发起趋势</template>
          <div class="chart">
            <div class="grid-lines"><i v-for="n in 4" :key="n"/></div>
            <div class="bars">
              <div class="bar-item" v-for="d in trend" :key="d.date">
                <div class="val">{{ d.count }}</div>
                <div class="bar" :style="{ height: barH(d.count) + 'px' }"></div>
                <div class="day">{{ d.date.slice(5) }}</div>
              </div>
            </div>
          </div>
        </el-card>
      </el-col>
      <el-col :xs="24" :md="10">
        <el-card shadow="never">
          <template #header>引擎与提醒</template>
          <div class="rows">
            <div class="row"><span><i class="dot" :class="engOn.camunda ? 'on' : 'off'"/>Camunda 运行实例</span><b>{{
                d.runningByEngine?.camunda ?? '-'
              }}</b></div>
            <div class="row"><span><i class="dot" :class="engOn.flowable ? 'on' : 'off'"/>Flowable 运行实例</span><b>{{
                d.runningByEngine?.flowable ?? '-'
              }}</b></div>
            <div class="row"><span>近 7 日超时催办</span><b
                :class="{ warn: Number(d.timeout7d) > 0 }">{{ d.timeout7d ?? '-' }}</b></div>
            <div class="row"><span>未读消息</span><b :class="{ warn: Number(d.unread) > 0 }">{{ d.unread ?? '-' }}</b>
            </div>
          </div>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup lang="ts">
import {computed, onMounted, ref} from 'vue'
import {Odometer, Promotion, AlarmClock, Bell, Refresh} from '@element-plus/icons-vue'
import {dashboard} from '@/api/bpm'

import {useCapStore} from '@/stores/capability'

const cap = useCapStore()
const engOn = computed<Record<string, boolean>>(() => {
  const m: Record<string, boolean> = {}
  cap.of('engine').forEach((e: any) => {
    m[e.code] = !!e.enabled
  })
  return m
})
cap.load()

const d = ref<any>({})
const loading = ref(false)
const today = new Date().toLocaleDateString('zh-CN', {year: 'numeric', month: 'long', day: 'numeric', weekday: 'long'})
const cards = computed(() => [
  {t: '运行中实例', v: d.value.runningTotal ?? '-', i: Odometer, k: 'b', tone: 'teal'},
  {t: '今日发起', v: d.value.todayStarted ?? '-', i: Promotion, k: 'g', tone: 'lavender'},
  {t: '我的待办', v: d.value.myTodo ?? '-', i: Bell, k: 'o', tone: 'peach'},
  {t: '超时催办(7d)', v: d.value.timeout7d ?? '-', i: AlarmClock, k: 'r', tone: 'ochre'}
])
const trend = computed(() => d.value.trend7d || [])
const maxCount = computed(() => Math.max(1, ...trend.value.map((x: any) => Number(x.count))))

function barH(c: number) {
  return Math.max(4, Math.round((Number(c) / maxCount.value) * 116))
}

async function load() {
  loading.value = true;
  try {
    d.value = await dashboard()
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.page-head {
  display: flex;
  align-items: flex-end;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 22px;
}

.page-head h2 {
  margin: 0;
  font-family: var(--font-display);
  font-size: 28px;
  font-weight: 500;
  letter-spacing: -0.7px;
  line-height: 1.2;
  color: var(--color-ink);
}

.page-head .dt {
  margin: 4px 0 0;
  color: var(--color-muted);
  font-size: 14px;
}

.page-head .spacer {
  flex: 1;
}

/* Clay 6-color saturated feature cards: 24px radius, zero shadow, color-block depth */
.kpi {
  border-radius: var(--radius-xl);
  padding: 22px 24px;
  display: flex;
  flex-direction: column;
  gap: 18px;
  background: var(--color-surface-card);
  color: var(--color-ink);
}

.kpi.teal {
  background: var(--color-brand-teal);
  color: var(--color-on-dark);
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

.kpi.pink {
  background: var(--color-brand-pink);
  color: var(--color-on-primary);
}

.kpi-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.lbl {
  font-size: 14px;
  font-weight: 500;
  opacity: 0.88;
}

.kpi-badge {
  width: 34px;
  height: 34px;
  border-radius: var(--radius-pill);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: rgba(10, 10, 10, 0.08);
  flex: none;
}

.kpi.teal .kpi-badge,
.kpi.pink .kpi-badge {
  background: rgba(255, 255, 255, 0.16);
}

.num {
  font-family: var(--font-display);
  font-size: 36px;
  font-weight: 500;
  letter-spacing: -1px;
  line-height: 1;
  font-variant-numeric: tabular-nums;
}

.chart {
  position: relative;
  height: 180px;
}

.grid-lines {
  position: absolute;
  inset: 20px 0 24px;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
}

.grid-lines i {
  border-top: 1px dashed var(--color-surface-strong);
}

.bars {
  position: relative;
  height: 100%;
  display: flex;
  align-items: flex-end;
  gap: 16px;
  padding: 0 10px;
}

.bar-item {
  flex: 1;
  text-align: center;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: flex-end;
  height: 100%;
}

.val {
  color: var(--color-muted);
  font-family: var(--font-mono);
  font-size: 11px;
  margin-bottom: 6px;
  font-variant-numeric: tabular-nums;
}

.bar {
  width: 56%;
  max-width: 44px;
  border-radius: 8px 8px 2px 2px;
  background: var(--color-brand-teal);
  transition: background-color 0.15s;
}

.bar-item:hover .bar {
  background: var(--color-brand-pink);
}

.bar-item:hover .val {
  color: var(--color-ink);
  font-weight: 600;
}

.day {
  color: var(--color-muted-soft);
  font-family: var(--font-mono);
  font-size: 11px;
  margin-top: 6px;
}

.rows {
  display: flex;
  flex-direction: column;
}

.row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 13px 2px;
  border-bottom: 1px solid var(--color-hairline-soft);
  font-size: 14px;
  color: var(--color-body);
}

.row:last-child {
  border-bottom: none;
}

.row b {
  color: var(--color-ink);
  font-size: 16px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.row b.warn {
  color: var(--color-brand-pink);
}

.row .dot {
  display: inline-block;
  width: 8px;
  height: 8px;
  border-radius: 50%;
  margin-right: 9px;
  vertical-align: 1px;
}

.row .dot.on {
  background: var(--color-success);
}

.row .dot.off {
  background: var(--color-surface-strong);
}

.panel-row :deep(.el-col) {
  display: flex;
}

.panel-row :deep(.el-card) {
  width: 100%;
  height: 100%;
}

@media (max-width: 991px) {
  .kpi-row :deep(.el-col) {
    margin-bottom: 12px;
  }

  .panel-row :deep(.el-col) {
    margin-bottom: 14px;
  }

  .kpi {
    padding: 18px;
    border-radius: var(--radius-lg);
  }

  .num {
    font-size: 28px;
  }
}
</style>