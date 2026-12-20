/** 初始流程 XML：与 tools/e2e 模板同构（引擎 ns 前缀必须在 definitions 根声明，bpmn-js $attrs 序列化直通） */
export function diagramXml(engine: string, key = 'newProcess', name = '新建流程'): string {
    const p = engine === 'camunda' ? 'camunda' : 'flowable'
    const u = engine === 'camunda' ? 'http://camunda.org/schema/1.0/bpmn' : 'http://flowable.org/bpmn'
    return `<?xml version="1.0" encoding="UTF-8"?>
<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL" xmlns:${p}="${u}" targetNamespace="http://flowkit.local">
  <process id="${key}" name="${name}" isExecutable="true">
    <startEvent id="start" name="开始"/>
    <userTask id="t1" name="审批" ${p}:candidateStrategy="ROLE" ${p}:candidateParam="approver"/>
    <sequenceFlow id="f1" sourceRef="start" targetRef="t1"/>
    <endEvent id="end" name="结束"/>
    <sequenceFlow id="f2" sourceRef="t1" targetRef="end"/>
  </process>
  <bpmndi:BPMNDiagram xmlns:bpmndi="http://www.omg.org/spec/BPMN/20100524/DI" xmlns:dc="http://www.omg.org/spec/DD/20100524/DC" xmlns:di="http://www.omg.org/spec/DD/20100524/DI" id="AutoDiagram_1">
    <bpmndi:BPMNPlane id="AutoPlane_1" bpmnElement="${key}">
      <bpmndi:BPMNShape id="Auto_start_di" bpmnElement="start"><dc:Bounds x="182" y="202" width="36" height="36" /></bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="Auto_t1_di" bpmnElement="t1"><dc:Bounds x="330" y="180" width="100" height="80" /></bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="Auto_end_di" bpmnElement="end"><dc:Bounds x="542" y="202" width="36" height="36" /></bpmndi:BPMNShape>
      <bpmndi:BPMNEdge id="Auto_f1_di" bpmnElement="f1"><di:waypoint x="218" y="220" /><di:waypoint x="330" y="220" /></bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="Auto_f2_di" bpmnElement="f2"><di:waypoint x="430" y="220" /><di:waypoint x="542" y="220" /></bpmndi:BPMNEdge>
    </bpmndi:BPMNPlane>
  </bpmndi:BPMNDiagram></definitions>`
}