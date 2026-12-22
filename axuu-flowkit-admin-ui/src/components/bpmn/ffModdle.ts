/**
 * Flowable/Camunda 引擎私有属性与常用扩展元素 moddle 描述符：
 * - 注意：同一个 BpmnModeler 实例只能挂载当前引擎对应的单份描述符（不可同时挂载 flowable + camunda，
 *   否则同名扩展属性会触发 moddle "already defined without redefines" 导致所有 userTask/serviceTask 被丢弃）。
 * - 完整声明本仓库高频引擎属性及监听器/字段元素，确保 importXML -> saveXML 零丢失无损往返。
 */
const mk = (prefix: 'flowable' | 'camunda') => ({
    name: prefix === 'flowable' ? 'Flowable' : 'CamundaFF',
    prefix,
    uri: prefix === 'flowable' ? 'http://flowable.org/bpmn' : 'http://camunda.org/schema/1.0/bpmn',
    xml: {tagAlias: 'lowerCase'},
    associations: [],
    types: [
        {
            name: 'ProcessExt', extends: ['bpmn:Process'], properties: [
                {name: 'historyTimeToLive', isAttr: true, type: 'String'}
            ]
        },
        {
            name: 'UserTaskExt', extends: ['bpmn:UserTask'], properties: [
                {name: 'assignee', isAttr: true, type: 'String'},
                {name: 'candidateUsers', isAttr: true, type: 'String'},
                {name: 'candidateGroups', isAttr: true, type: 'String'},
                {name: 'formKey', isAttr: true, type: 'String'},
                {name: 'candidateStrategy', isAttr: true, type: 'String'},
                {name: 'candidateParam', isAttr: true, type: 'String'},
                {name: 'ccStrategy', isAttr: true, type: 'String'},
                {name: 'ccParam', isAttr: true, type: 'String'}
            ]
        },
        {
            name: 'ServiceTaskExt', extends: ['bpmn:ServiceTask'], properties: [
                {name: 'class', isAttr: true, type: 'String'},
                {name: 'delegateExpression', isAttr: true, type: 'String'},
                {name: 'expression', isAttr: true, type: 'String'},
                {name: 'type', isAttr: true, type: 'String'},
                {name: 'topic', isAttr: true, type: 'String'},
                {name: 'resultVariable', isAttr: true, type: 'String'}
            ]
        },
        {
            name: 'BusinessRuleTaskExt', extends: ['bpmn:BusinessRuleTask'], properties: [
                {name: 'decisionRef', isAttr: true, type: 'String'},
                {name: 'resultVariable', isAttr: true, type: 'String'},
                {name: 'mapDecisionResult', isAttr: true, type: 'String'},
                {name: 'class', isAttr: true, type: 'String'},
                {name: 'delegateExpression', isAttr: true, type: 'String'}
            ]
        },
        {
            name: 'ScriptTaskExt', extends: ['bpmn:ScriptTask'], properties: [
                {name: 'resultVariable', isAttr: true, type: 'String'},
                {name: 'autoStoreVariables', isAttr: true, type: 'Boolean'}
            ]
        },
        {
            name: 'FlowNodeExt', extends: ['bpmn:FlowNode'], properties: [
                {name: 'asyncBefore', isAttr: true, type: 'Boolean'},
                {name: 'asyncAfter', isAttr: true, type: 'Boolean'},
                {name: 'async', isAttr: true, type: 'Boolean'},
                {name: 'exclusive', isAttr: true, type: 'Boolean'}
            ]
        },
        {
            name: 'MultiInstanceExt', extends: ['bpmn:MultiInstanceLoopCharacteristics'], properties: [
                {name: 'collection', isAttr: true, type: 'String'},
                {name: 'elementVariable', isAttr: true, type: 'String'}
            ]
        },
        {
            name: 'ConditionalEventExt', extends: ['bpmn:ConditionalEventDefinition'], properties: [
                {name: 'variableName', isAttr: true, type: 'String'},
                {name: 'variableEvent', isAttr: true, type: 'String'}
            ]
        },
        {
            name: 'ExecutionListener', superClass: ['Element'], properties: [
                {name: 'event', isAttr: true, type: 'String'},
                {name: 'class', isAttr: true, type: 'String'},
                {name: 'expression', isAttr: true, type: 'String'},
                {name: 'delegateExpression', isAttr: true, type: 'String'},
                {name: 'fields', type: 'Field', isMany: true}
            ]
        },
        {
            name: 'TaskListener', superClass: ['Element'], properties: [
                {name: 'event', isAttr: true, type: 'String'},
                {name: 'class', isAttr: true, type: 'String'},
                {name: 'expression', isAttr: true, type: 'String'},
                {name: 'delegateExpression', isAttr: true, type: 'String'},
                {name: 'fields', type: 'Field', isMany: true}
            ]
        },
        {
            name: 'Field', superClass: ['Element'], properties: [
                {name: 'name', isAttr: true, type: 'String'},
                {name: 'stringValue', isAttr: true, type: 'String'},
                {name: 'expression', isAttr: true, type: 'String'},
                {name: 'string', type: 'String'}
            ]
        }
    ]
})
export const flowableModdle = mk('flowable')
export const camundaModdle = mk('camunda')
