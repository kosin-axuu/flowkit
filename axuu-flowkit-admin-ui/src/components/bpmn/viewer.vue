<template>
  <div class="viewer-box">
    <div ref="boxRef" class="viewer"></div>
    <div v-if="hint" class="hint">{{ hint }}</div>
  </div>
</template>

<script setup lang="ts">
import {onBeforeUnmount, onMounted, ref, shallowRef, watch, nextTick} from 'vue'
import BpmnViewer from 'bpmn-js/lib/NavigatedViewer'
import 'bpmn-js/dist/assets/diagram-js.css'
import 'bpmn-js/dist/assets/bpmn-js.css'

/** 轨迹叠加（M9）：done=薄荷绿 current=粉紫高亮；overlays 标办理人。数据=GET /instances/{engine}/{pid}/trace 归一行 */
const props = defineProps<{ xml: string; activities?: any[] }>()
const boxRef = ref<HTMLElement>()
const viewer = shallowRef<any>()
const hint = ref('')

import {ensureDiagram, stillNoDiagram} from '@/utils/ensureDiagram'

async function render() {
  if (!props.xml) {
    hint.value = '无流程快照 XML';
    return
  }
  if (!viewer.value) {
    viewer.value = new BpmnViewer({container: boxRef.value})
  }
  try {
    const laid = ensureDiagram(props.xml)
    await viewer.value.importXML(laid)
    if (stillNoDiagram(laid)) {
      hint.value = '该快照无图形层且自动布局失败，仅支持 designer 绘制的流程';
      return
    }
    viewer.value.get('canvas').zoom('fit-viewport')
    const canvas = viewer.value.get('canvas')
    const overlays = viewer.value.get('overlays')
    const done = new Set((props.activities || []).filter(a => a.endTime).map(a => a.activityId))
    const cur = new Set((props.activities || []).filter(a => !a.endTime).map(a => a.activityId))
    // 服务必须经 get() 取（NavigatedViewer 不直接暴露属性）；importXML 会重建画布，旧标记无需手动清
    const registry = viewer.value.get('elementRegistry')
    for (const id of done) {
      const el = registry.get(id);
      if (el) canvas.addMarker(el, 'ff-done')
    }
    for (const id of cur) {
      const el = registry.get(id)
      if (!el) continue
      canvas.addMarker(el, 'ff-current')
      const a = (props.activities || []).find(x => x.activityId === id && !x.endTime)
      if (a && a.assignee) overlays.add(el, {
        position: {bottom: -14},
        html: '<span class="ff-badge">' + a.assignee + '</span>'
      })
    }
    hint.value = ''
  } catch (e: any) {
    hint.value = '渲染失败：' + e.message
  }
}

onMounted(() => nextTick(render))
watch(() => [props.xml, props.activities], () => nextTick(render), {deep: true})
onBeforeUnmount(() => viewer.value?.destroy())
</script>

<style>
/* 叠加样式必须全局（SVG 动态 class，scoped 不命中），高优先级覆盖 index.css 暖奶油画布默认描边/填充 */
.viewer-box .djs-container .djs-element.ff-done .djs-visual > :nth-child(1) {
  fill: #e2f3ec !important;
  stroke: #1a3a3a !important;
}

.viewer-box .djs-container .djs-element.ff-current .djs-visual > :nth-child(1) {
  fill: #f0ebfc !important;
  stroke: #ff4d8b !important;
  stroke-width: 2.4px !important;
}

.ff-badge {
  background: #0a0a0a;
  color: #ffffff;
  font-size: 11px;
  font-weight: 600;
  padding: 2px 9px;
  border-radius: 9999px;
  white-space: nowrap;
}
</style>

<style scoped>
.viewer-box {
  height: 300px;
  border: 1px solid var(--color-hairline);
  border-radius: var(--radius-lg);
  overflow: hidden;
  background: var(--color-surface-soft);
  position: relative;
}

.viewer {
  height: 100%;
}

.hint {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--color-muted);
}
</style>