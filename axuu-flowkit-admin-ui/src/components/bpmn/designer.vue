<template>
  <div class="canvas-wrap">
    <div ref="canvasRef" class="canvas"></div>
  </div>
</template>

<script setup lang="ts">
import {onBeforeUnmount, onMounted, ref, shallowRef, watch} from 'vue'
import BpmnModeler from 'bpmn-js/lib/Modeler'
import 'bpmn-js/dist/assets/diagram-js.css'
import 'bpmn-js/dist/assets/bpmn-js.css'
import 'bpmn-js/dist/assets/bpmn-font/css/bpmn.css'
import {ElMessage} from 'element-plus'
import {ensureDiagram} from '@/utils/ensureDiagram'
import {flowableModdle, camundaModdle} from './ffModdle'

/**
 * bpmn-js Modeler 封装（M8；M11 起 moddle 类型化，$attrs 只留旧图兜底）：
 * - 引擎私有属性（flowable:/camunda: candidateStrategy/candidateParam/delegateExpression/class/expression）
 *   由 ./ffModdle 描述符注册为类型化属性，读写走限定名 bo.get('flowable:x')，序列化自动挂 xmlns；
 * - 生成形态与 e2e-admin-m5b 模板一致（引擎实测可触发）。
 */
const props = defineProps<{ xml: string; engine: string }>()
const emit = defineEmits(['selection', 'dirty'])
const canvasRef = ref<HTMLElement>()
const modeler = shallowRef<any>()

function ns() {
  return props.engine === 'camunda' ? 'camunda' : 'flowable'
}

async function loadDiagram(rawXml?: string) {
  if (!modeler.value) return
  const xml = rawXml || (await import('@/utils/bpmXml')).diagramXml(props.engine)
  try {
    await modeler.value.importXML(ensureDiagram(xml))
    try {
      modeler.value.get('canvas').zoom('fit-viewport', 'auto')
    } catch {
    }
  } catch (e: any) {
    ElMessage.error('流程导入失败：' + e.message)
  }
}

onMounted(async () => {
  const moddleExtensions: Record<string, any> = props.engine === 'camunda'
      ? {camunda: camundaModdle}
      : {flowable: flowableModdle}
  modeler.value = new BpmnModeler({container: canvasRef.value, moddleExtensions})
  await loadDiagram(props.xml)
  modeler.value.get('eventBus').on('selection.changed', (e: any) => {
    const el = e.newSelection && e.newSelection.length === 1 ? e.newSelection[0] : null
    emit('selection', el ? describe(el) : null)
  })
  modeler.value.get('commandStack').on('stackChanged', () => emit('dirty'))
})
watch(() => props.xml, (val, oldVal) => {
  if (val && val !== oldVal) loadDiagram(val)
})
onBeforeUnmount(() => modeler.value?.destroy())

function describe(el: any) {
  const bo = el.businessObject
  const q = ns()
  const attr = (n: string) => {
    const direct = bo.get ? bo.get(q + ':' + n) : undefined
    return direct || (bo.$attrs && (bo.$attrs[q + ':' + n] ?? bo.$attrs[n])) || ''
  }
  return {
    id: bo.id,
    type: el.type,
    name: bo.name || '',
    isUserTask: el.type === 'bpmn:UserTask',
    isBoundaryTimer: el.type === 'bpmn:BoundaryEvent',
    strategy: attr('candidateStrategy'),
    param: attr('candidateParam'),
    ccStrategy: attr('ccStrategy'),
    ccParam: attr('ccParam'),
    delegate: attr('delegateExpression')
  }
}

/** 写元素属性：name + 引擎命名空间策略属性（值传 '' 即删除） */
async function applyProps(elId: string, patch: Record<string, string>) {
  const el = modeler.value!.get('elementRegistry').get(elId)
  if (!el) return
  const q = ns()
  const out: any = {}
  for (const [k, v] of Object.entries(patch)) {
    if (k === 'name') out.name = v ?? ''
    else out[q + ':' + k] = v === '' ? null : v
  }
  modeler.value!.get('modeling').updateProperties(el, out)
  emit('dirty')
}

/** 一键加催办：userTask → 非中断边界定时器 → ${fkTimeoutNotifyDelegate} serviceTask → end */
async function addUrge(elId: string, cycle: string) {
  const m = modeler.value!
  const el = m.get('elementRegistry').get(elId)
  if (!el) return
  const q = ns()
  const ef = m.get('elementFactory')
  const modeling = m.get('modeling')
  const moddle = m.get('moddle')
  const existing = m.get('elementRegistry').get(elId + '_urge')
  const b = el.businessObject.di.bounds
  if (!existing) {
    const ev = moddle.create('bpmn:TimerEventDefinition', {timeCycle: moddle.create('bpmn:FormalExpression', {body: cycle})})
    const be = ef.createShape({type: 'bpmn:BoundaryEvent', eventDefinitions: [ev], isInterrupting: false})
    const timer = modeling.attachEvent(el, be)
    modeling.updateProperties(timer, {id: elId + '_urge', name: '催办'})
    const svc = modeling.createShape({type: 'bpmn:ServiceTask'}, {
      x: b.x + b.width + 240,
      y: b.y + b.height + 110
    }, el.parent)
    modeling.updateProperties(svc, {name: '超时通知'})
    ;modeling.updateProperties(svc, {[q + ':delegateExpression']: '${fkTimeoutNotifyDelegate}'}) // M11 moddle 类型化直写（原 $attrs 手工合并退役）
    const end = modeling.createShape({type: 'bpmn:EndEvent'}, {
      x: b.x + b.width + 460,
      y: b.y + b.height + 110
    }, el.parent)
    modeling.connect(timer, svc)
    modeling.connect(svc, end)
  } else {
    existing.businessObject.eventDefinitions[0].timeCycle = moddle.create('bpmn:FormalExpression', {body: cycle})
    modeling.updateProperties(existing, {})
  }
  emit('dirty')
  ElMessage.success('已挂非中断定时器 ' + cycle + '（出口 Delegate: fkTimeoutNotifyDelegate）')
}

async function getXml(): Promise<string> {
  const {xml} = await modeler.value!.saveXML({format: true})
  return xml
}

async function setXml(xml: string) {
  await loadDiagram(xml)
}

defineExpose({applyProps, addUrge, getXml, setXml, ns})
</script>

<style scoped>
.canvas-wrap {
  height: 100%;
  position: relative;
  background: var(--color-surface-soft);
}

.canvas {
  height: 100%;
  width: 100%;
}
</style>
