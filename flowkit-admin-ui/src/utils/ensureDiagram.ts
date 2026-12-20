/**
 * 零依赖 BPMN DI 自动布局（浏览器原生 DOMParser 实现，可经 tools/diagram-node-test 在 Node 侧验证）。
 * 背景：脚本/API 部署的流程 XML 没有图形层（BPMNShape/BPMNEdge），bpmn-js import 直接报
 * "no diagram to display"；官方 bpmn-auto-layout 存在异步 API 与 Node 版本坑，故本仓库自写确定性布局：
 *  1) 主链 = 从 startEvent 沿"非边界事件"边做最长路径分层（row 0，同列并行分支竖向堆叠）；
 *  2) 每个边界事件（超时催办支路）独占一行：圆心贴宿主下沿，其下游节点按链顺延该行；
 *  3) 未被任何流引用的孤立节点排到主链尾部；未知元素类型按 Task/Event/Gateway 后缀兜底尺寸；
 *  4) 原 XML 已含图形层（BPMNPlane，即设计器产物）时原样返回。
 */
const SHAPE_SIZES: Record<string, [number, number]> = {
  startEvent: [36, 36], endEvent: [36, 36], boundaryEvent: [36, 36],
  intermediateCatchEvent: [36, 36], intermediateThrowEvent: [36, 36],
  exclusiveGateway: [50, 50], parallelGateway: [50, 50], inclusiveGateway: [50, 50],
  eventBasedGateway: [50, 50],
  userTask: [100, 80], serviceTask: [100, 80], scriptTask: [100, 80],
  sendTask: [100, 80], receiveTask: [100, 80], manualTask: [100, 80],
  businessRuleTask: [100, 80], analyzeTask: [100, 80], task: [100, 80],
  subProcess: [140, 100], transaction: [140, 100], callActivity: [140, 100]
}
const SKIP_TAGS = ['extensionElements', 'documentation', 'incoming', 'outgoing', 'laneSet',
  'property', 'properties', 'dataObjectReference', 'dataStoreReference', 'textAnnotation', 'association', 'group']

interface FNode { id: string; tag: string; w: number; h: number; attached?: string; depth: number; row: number }
interface Flow { id: string; from: string; to: string }

function sizeOf(tag: string): [number, number] | null {
  const s = SHAPE_SIZES[tag]
  if (s) return s
  if (/Gateway$/.test(tag)) return [50, 50]
  if (/Event$/.test(tag)) return [36, 36]
  if (/Task$/.test(tag)) return [100, 80]
  return null
}

export function ensureDiagram(xml: string): string {
  if (!xml) return xml
  if (xml.includes('BPMNPlane')) return xml
  try { return autoLayout(xml) } catch { return xml }
}

export function stillNoDiagram(xml: string): boolean {
  return !!xml && !xml.includes('BPMNPlane')
}

function autoLayout(xml: string): string {
  const doc = new DOMParser().parseFromString(xml, 'text/xml')
  const procs = Array.from(doc.getElementsByTagNameNS('*', 'process')) as Element[]
  const proc = procs.find(p => p.getAttribute('isExecutable') === 'true') || procs[0]
  if (!proc) throw new Error('no process')

  const nodes = new Map<string, FNode>()
  const order: string[] = []
  const flows: Flow[] = []
  Array.from(proc.children).forEach(child => {
    const el = child as Element
    const tag = el.localName || ''
    if (SKIP_TAGS.includes(tag)) return
    if (tag === 'sequenceFlow') {
      const id = el.getAttribute('id') || ''
      if (id) flows.push({ id, from: el.getAttribute('sourceRef') || '', to: el.getAttribute('targetRef') || '' })
      return
    }
    const size = sizeOf(tag)
    if (!size) return
    const id = el.getAttribute('id') || ''
    if (!id || nodes.has(id)) return
    nodes.set(id, { id, tag, w: size[0], h: size[1], attached: el.getAttribute('attachedToRef') || undefined, depth: 0, row: 0 })
    order.push(id)
  })
  if (!nodes.size) throw new Error('no shapes')
  const isBoundary = (id?: string) => !!id && nodes.get(id)?.tag === 'boundaryEvent'

  // —— 主链集合与 rank：从 startEvent 沿"两端非边界"边 BFS，rank=最短路；
  //    分层=正向边(rank 严格递增)最长路径（按 rank 升序单遍收敛；退回环不参与分层，
  //    由边路由走底部绕行，杜绝旧版迭代松弛在环上深度爆炸的问题） ——
  const adj = new Map<string, string[]>()
  for (const f of flows) {
    if (isBoundary(f.from) || isBoundary(f.to) || !nodes.has(f.from) || !nodes.has(f.to)) continue
    if (!adj.has(f.from)) adj.set(f.from, [])
    adj.get(f.from)!.push(f.to)
  }
  const mainSet = new Set<string>()
  const rank = new Map<string, number>()
  let queue: string[] = []
  for (const n of nodes.values()) if (n.tag === 'startEvent') { queue.push(n.id); rank.set(n.id, 0); mainSet.add(n.id) }
  while (queue.length) {
    const next: string[] = []
    for (const id of queue) for (const t of adj.get(id) || []) if (!mainSet.has(t)) { mainSet.add(t); rank.set(t, (rank.get(id) || 0) + 1); next.push(t) }
    queue = next
  }
  if (!mainSet.size) for (const n of nodes.values()) if (!isBoundary(n.id)) { mainSet.add(n.id); rank.set(n.id, 0) } // 无开始事件：全量平铺兜底
  for (const n of nodes.values()) n.depth = rank.get(n.id) || 0
  for (const n of Array.from(nodes.values()).filter(n => mainSet.has(n.id)).sort((a, b) => (rank.get(a.id) || 0) - (rank.get(b.id) || 0))) {
    for (const f of flows) {
      if (f.to !== n.id || isBoundary(f.from) || isBoundary(f.to)) continue
      const s = nodes.get(f.from)
      if (!s || !mainSet.has(f.from) || (rank.get(f.from) || 0) >= (rank.get(n.id) || 0)) continue
      if (n.depth < s.depth + 1) n.depth = s.depth + 1
    }
  }

  // —— 边界事件支路：每个边界一行，claimed = 主链 ∪ 已认领支路 ——
  const claimed = new Set<string>(mainSet)
  let sideRow = 0
  for (const b of Array.from(nodes.values()).filter(n => isBoundary(n.id))) {
    sideRow += 1
    const host = b.attached ? nodes.get(b.attached) : undefined
    b.row = sideRow
    b.depth = host ? host.depth + 1 : 0
    claimed.add(b.id)
    for (let pass = 0; pass <= nodes.size; pass++) {
      let moved = false
      for (const f of flows) {
        if (!claimed.has(f.from) || !nodes.has(f.to) || claimed.has(f.to) || isBoundary(f.to)) continue
        if (nodes.get(f.from)!.row !== sideRow) continue
        const s = nodes.get(f.from)!; const t = nodes.get(f.to)!
        t.row = sideRow
        t.depth = s.depth + 1
        claimed.add(t.id)
        moved = true
      }
      if (!moved) break
    }
  }

  // —— 孤立节点（不在主链也没被支路认领）：排到主链尾后 ——
  let maxMain = 0
  for (const n of nodes.values()) if (n.row === 0) maxMain = Math.max(maxMain, n.depth)
  let next = maxMain + 1
  for (const id of order) if (!claimed.has(id)) { const n = nodes.get(id)!; n.row = 0; n.depth = next++; claimed.add(id) }

  // —— 坐标：主链 row0；支路按行下沉；同格堆叠 110 ——
  const COL = 180, BASE_Y = 170, ROW_GAP = 190, MARGIN_X = 150, BAND = 100, CELL_STACK = 110
  const pos = new Map<string, { x: number; y: number; w: number; h: number }>()
  const cell = new Map<string, number>()
  const gridNodes = Array.from(nodes.values()).filter(n => !isBoundary(n.id))
    .sort((a, b) => a.row - b.row || a.depth - b.depth || order.indexOf(a.id) - order.indexOf(b.id))
  for (const n of gridNodes) {
    const key = n.depth + ':' + n.row
    const idx = cell.get(key) || 0
    cell.set(key, idx + 1)
    pos.set(n.id, {
      x: MARGIN_X + n.depth * COL + (100 - n.w) / 2,
      y: BASE_Y + n.row * ROW_GAP + (BAND - n.h) / 2 + idx * CELL_STACK,
      w: n.w, h: n.h
    })
  }
  for (const b of Array.from(nodes.values()).filter(n => isBoundary(n.id))) {
    const host = b.attached ? pos.get(b.attached) : undefined
    if (host) pos.set(b.id, { x: host.x + host.w / 2 - b.w / 2, y: host.y + host.h - 18, w: b.w, h: b.h })
    else pos.set(b.id, { x: MARGIN_X + b.depth * COL, y: BASE_Y + b.row * ROW_GAP, w: b.w, h: b.h })
  }

  // —— 生成 DI（前缀命名空间就地声明；正向边直连，回退/同列边走底部绕行） ——
  const shapes: string[] = []
  const edges: string[] = []
  for (const [id, p] of pos) {
    shapes.push('<bpmndi:BPMNShape id="Auto_' + esc(id) + '_di" bpmnElement="' + esc(id) + '"><dc:Bounds x="' + Math.round(p.x) + '" y="' + Math.round(p.y) + '" width="' + p.w + '" height="' + p.h + '" /></bpmndi:BPMNShape>')
  }
  for (const f of flows) {
    const s = pos.get(f.from); const t = pos.get(f.to)
    if (!s || !t) continue
    let pts: number[][]
    if (t.x >= s.x + s.w - 2) {
      pts = [[s.x + s.w, s.y + s.h / 2], [t.x, t.y + t.h / 2]]
    } else {
      const midY = Math.max(s.y + s.h, t.y + t.h) + 34
      pts = [[s.x + s.w / 2, s.y + s.h], [s.x + s.w / 2, midY], [t.x + t.w / 2, midY], [t.x + t.w / 2, t.y + t.h]]
    }
    edges.push('<bpmndi:BPMNEdge id="Auto_' + esc(f.id) + '_di" bpmnElement="' + esc(f.id) + '">' + pts.map(p => '<di:waypoint x="' + Math.round(p[0]) + '" y="' + Math.round(p[1]) + '" />').join('') + '</bpmndi:BPMNEdge>')
  }
  const di = '<bpmndi:BPMNDiagram xmlns:bpmndi="http://www.omg.org/spec/BPMN/20100524/DI" xmlns:dc="http://www.omg.org/spec/DD/20100524/DC" xmlns:di="http://www.omg.org/spec/DD/20100524/DI" id="AutoDiagram_1"><bpmndi:BPMNPlane id="AutoPlane_1" bpmnElement="' + esc(proc.getAttribute('id') || '') + '">' + shapes.join('') + edges.join('') + '</bpmndi:BPMNPlane></bpmndi:BPMNDiagram>'
  const idx = xml.lastIndexOf('</definitions>')
  if (idx < 0) throw new Error('bad definitions close tag')
  return xml.slice(0, idx) + di + xml.slice(idx)
}

function esc(s: string) { return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;') }