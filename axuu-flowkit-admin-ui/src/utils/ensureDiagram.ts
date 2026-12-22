/**
 * 零依赖 BPMN DI 自动布局（与后端 BpmnLayoutService 同构：支持默认命名空间与 bpmn: 前缀、
 * 递归展开子流程、多边界事件底边均匀分散、可变列宽/行高避免重叠）。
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
    'property', 'properties', 'dataObjectReference', 'dataStoreReference', 'textAnnotation', 'group']

interface Pos {
    x: number;
    y: number;
    w: number;
    h: number;
    expanded?: boolean
}

interface Flow {
    id: string;
    from: string;
    to: string
}

interface LayoutResult {
    shapes: Map<string, Pos>;
    flows: Flow[];
    width: number;
    height: number
}

interface FNode {
    id: string;
    tag: string;
    w: number;
    h: number;
    attached?: string;
    depth: number;
    row: number;
    subLayout?: LayoutResult
}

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
    try {
        return autoLayout(xml)
    } catch {
        return xml
    }
}

export function stillNoDiagram(xml: string): boolean {
    return !!xml && !xml.includes('BPMNPlane')
}

function autoLayout(xml: string): string {
    const doc = new DOMParser().parseFromString(xml, 'text/xml')
    const procs = Array.from(doc.getElementsByTagNameNS('*', 'process')) as Element[]
    const proc = procs.find(p => p.getAttribute('isExecutable') === 'true') || procs[0]
    if (!proc) throw new Error('no process')

    const root = layoutContainer(proc, 120, 120)
    if (!root.shapes.size) throw new Error('no shapes')

    const shapes: string[] = []
    const edges: string[] = []
    for (const [id, p] of root.shapes) {
        shapes.push(
            '<bpmndi:BPMNShape id="Auto_' + esc(id) + '_di" bpmnElement="' + esc(id) + '"' +
            (p.expanded ? ' isExpanded="true"' : '') +
            '><dc:Bounds x="' + Math.round(p.x) + '" y="' + Math.round(p.y) + '" width="' + Math.round(p.w) + '" height="' + Math.round(p.h) + '" /></bpmndi:BPMNShape>'
        )
    }
    for (const f of root.flows) {
        const s = root.shapes.get(f.from)
        const t = root.shapes.get(f.to)
        if (!s || !t) continue
        const pts = routeEdge(s, t)
        edges.push(
            '<bpmndi:BPMNEdge id="Auto_' + esc(f.id) + '_di" bpmnElement="' + esc(f.id) + '">' +
            pts.map(pt => '<di:waypoint x="' + Math.round(pt[0]) + '" y="' + Math.round(pt[1]) + '" />').join('') +
            '</bpmndi:BPMNEdge>'
        )
    }
    const di =
        '<bpmndi:BPMNDiagram xmlns:bpmndi="http://www.omg.org/spec/BPMN/20100524/DI" xmlns:dc="http://www.omg.org/spec/DD/20100524/DC" xmlns:di="http://www.omg.org/spec/DD/20100524/DI" id="AutoDiagram_1">' +
        '<bpmndi:BPMNPlane id="AutoPlane_1" bpmnElement="' + esc(proc.getAttribute('id') || '') + '">' +
        shapes.join('') + edges.join('') +
        '</bpmndi:BPMNPlane></bpmndi:BPMNDiagram>'

    const closeRe = /<\/(?:[A-Za-z0-9_-]+:)?definitions\s*>/g
    let idx = -1
    let m: RegExpExecArray | null
    while ((m = closeRe.exec(xml)) !== null) idx = m.index
    if (idx < 0) throw new Error('bad definitions close tag')
    return xml.slice(0, idx) + di + xml.slice(idx)
}

function layoutContainer(container: Element, originX: number, originY: number): LayoutResult {
    const nodes = new Map<string, FNode>()
    const order: string[] = []
    const flows: Flow[] = []
    Array.from(container.children).forEach(child => {
        const el = child as Element
        const tag = el.localName || ''
        if (SKIP_TAGS.includes(tag)) return
        if (tag === 'sequenceFlow' || tag === 'association') {
            const id = el.getAttribute('id') || ''
            if (id) flows.push({id, from: el.getAttribute('sourceRef') || '', to: el.getAttribute('targetRef') || ''})
            return
        }
        const size = sizeOf(tag)
        if (!size) return
        const id = el.getAttribute('id') || ''
        if (!id || nodes.has(id)) return
        const node: FNode = {
            id, tag, w: size[0], h: size[1],
            attached: el.getAttribute('attachedToRef') || undefined,
            depth: 0, row: 0
        }
        if (tag === 'subProcess' || tag === 'transaction') {
            const sub = layoutContainer(el, 32, 42)
            if (sub.shapes.size > 0) {
                node.subLayout = sub
                node.w = Math.max(size[0], sub.width + 32)
                node.h = Math.max(size[1], sub.height + 32)
            }
        }
        nodes.set(id, node)
        order.push(id)
    })
    if (!nodes.size) return {shapes: new Map(), flows: [], width: 0, height: 0}
    const isBoundary = (id?: string) => !!id && nodes.get(id)?.tag === 'boundaryEvent'

    const adj = new Map<string, string[]>()
    for (const f of flows) {
        if (isBoundary(f.from) || isBoundary(f.to) || !nodes.has(f.from) || !nodes.has(f.to)) continue
        if (!adj.has(f.from)) adj.set(f.from, [])
        adj.get(f.from)!.push(f.to)
    }
    const mainSet = new Set<string>()
    const rank = new Map<string, number>()
    let queue: string[] = []
    for (const n of nodes.values()) {
        if (n.tag === 'startEvent') {
            queue.push(n.id);
            rank.set(n.id, 0);
            mainSet.add(n.id)
        }
    }
    while (queue.length) {
        const next: string[] = []
        for (const id of queue) {
            for (const t of adj.get(id) || []) {
                if (!mainSet.has(t)) {
                    mainSet.add(t);
                    rank.set(t, (rank.get(id) || 0) + 1);
                    next.push(t)
                }
            }
        }
        queue = next
    }
    if (!mainSet.size) {
        for (const n of nodes.values()) {
            if (!isBoundary(n.id)) {
                mainSet.add(n.id);
                rank.set(n.id, 0)
            }
        }
    }
    for (const n of nodes.values()) n.depth = rank.get(n.id) || 0
    for (const n of Array.from(nodes.values()).filter(x => mainSet.has(x.id)).sort((a, b) => (rank.get(a.id) || 0) - (rank.get(b.id) || 0))) {
        for (const f of flows) {
            if (f.to !== n.id || isBoundary(f.from) || isBoundary(f.to)) continue
            const s = nodes.get(f.from)
            if (!s || !mainSet.has(f.from) || (rank.get(f.from) || 0) >= (rank.get(n.id) || 0)) continue
            if (n.depth < s.depth + 1) n.depth = s.depth + 1
        }
    }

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
                const s = nodes.get(f.from)!
                const t = nodes.get(f.to)!
                t.row = sideRow
                t.depth = s.depth + 1
                claimed.add(t.id)
                moved = true
            }
            if (!moved) break
        }
    }
    const orphanRow = sideRow + 1
    let orphanCol = 0
    for (const id of order) {
        if (!claimed.has(id)) {
            const n = nodes.get(id)!
            n.row = orphanRow
            n.depth = orphanCol++
            claimed.add(id)
        }
    }

    const grid = Array.from(nodes.values()).filter(n => !isBoundary(n.id))
        .sort((a, b) => a.row - b.row || a.depth - b.depth || order.indexOf(a.id) - order.indexOf(b.id))
    const colW = new Map<number, number>()
    const cells = new Map<string, FNode[]>()
    for (const n of grid) {
        colW.set(n.depth, Math.max(colW.get(n.depth) || 100, n.w))
        const k = n.depth + ':' + n.row
        if (!cells.has(k)) cells.set(k, [])
        cells.get(k)!.push(n)
    }
    const rowH = new Map<number, number>()
    for (const list of cells.values()) {
        const r = list[0].row
        let sumH = 0
        list.forEach((n, i) => {
            sumH += n.h + (i > 0 ? 30 : 0)
        })
        rowH.set(r, Math.max(rowH.get(r) || 100, sumH))
    }
    const maxCol = Math.max(0, ...Array.from(colW.keys()))
    const maxRow = Math.max(0, ...Array.from(rowH.keys()))
    const colX = new Map<number, number>()
    let cx = originX
    for (let c = 0; c <= maxCol; c++) {
        colX.set(c, cx);
        cx += (colW.get(c) || 100) + 70
    }
    const rowY = new Map<number, number>()
    let cy = originY
    for (let r = 0; r <= maxRow; r++) {
        rowY.set(r, cy);
        cy += (rowH.get(r) || 100) + 70
    }

    const directPos = new Map<string, Pos>()
    for (const list of cells.values()) {
        const col = list[0].depth, row = list[0].row
        const cw = colW.get(col) || 100
        let totalH = 0
        list.forEach((n, i) => {
            totalH += n.h + (i > 0 ? 30 : 0)
        })
        let curY = (rowY.get(row) || originY) + Math.max(0, ((rowH.get(row) || 100) - totalH) / 2)
        for (const n of list) {
            directPos.set(n.id, {
                x: (colX.get(col) || originX) + (cw - n.w) / 2,
                y: curY,
                w: n.w,
                h: n.h,
                expanded: !!n.subLayout
            })
            curY += n.h + 30
        }
    }

    const byHost = new Map<string, FNode[]>()
    for (const b of Array.from(nodes.values()).filter(n => isBoundary(n.id))) {
        const hk = b.attached || ''
        if (!byHost.has(hk)) byHost.set(hk, [])
        byHost.get(hk)!.push(b)
    }
    for (const [hk, list] of byHost) {
        const host = directPos.get(hk)
        list.forEach((b, i) => {
            if (host) {
                directPos.set(b.id, {
                    x: host.x + Math.round(((i + 1) * host.w) / (list.length + 1)) - b.w / 2,
                    y: host.y + host.h - b.h / 2,
                    w: b.w, h: b.h
                })
            } else {
                directPos.set(b.id, {x: colX.get(b.depth) || originX, y: rowY.get(b.row) || originY, w: b.w, h: b.h})
            }
        })
    }

    const allShapes = new Map<string, Pos>()
    const allFlows: Flow[] = [...flows]
    let maxX = originX, maxY = originY
    for (const n of nodes.values()) {
        const p = directPos.get(n.id)
        if (!p) continue
        allShapes.set(n.id, p)
        maxX = Math.max(maxX, p.x + p.w)
        maxY = Math.max(maxY, p.y + p.h)
        if (n.subLayout) {
            for (const [sid, sp] of n.subLayout.shapes) {
                allShapes.set(sid, {x: p.x + sp.x, y: p.y + sp.y, w: sp.w, h: sp.h, expanded: sp.expanded})
            }
            allFlows.push(...n.subLayout.flows)
        }
    }
    return {shapes: allShapes, flows: allFlows, width: maxX, height: maxY}
}

function routeEdge(s: Pos, t: Pos): number[][] {
    if (t.x >= s.x + s.w - 2) {
        return [[s.x + s.w, s.y + s.h / 2], [t.x, t.y + t.h / 2]]
    }
    if (t.y >= s.y + s.h - 2) {
        return [[s.x + s.w / 2, s.y + s.h], [s.x + s.w / 2, t.y + t.h / 2], [t.x, t.y + t.h / 2]]
    }
    const midY = Math.max(s.y + s.h, t.y + t.h) + 30
    return [[s.x + s.w / 2, s.y + s.h], [s.x + s.w / 2, midY], [t.x + t.w / 2, midY], [t.x + t.w / 2, t.y + t.h]]
}

function esc(s: string) {
    return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;')
}
