/**
 * Flowable/Camunda 私有属性 moddle 描述符（M11 正解）：
 * candidateStrategy/candidateParam/delegateExpression 等由 $attrs 直通升级为**类型化属性**——
 * 导入时从 $attrs 归位、序列化自动挂 xmlns，不再当未知属性。
 * 属性字面名与后端 StrategyTranslator / HookService 读取的完全一致（flowable:candidateStrategy 等）。
 */
const mk = (prefix: 'flowable' | 'camunda') => ({
  name: prefix === 'flowable' ? 'Flowable' : 'CamundaFF',
  prefix,
  uri: prefix === 'flowable' ? 'http://flowable.org/bpmn' : 'http://camunda.org/schema/1.0/bpmn',
  xml: { tag: 'definitions', name: 'definitions' },
  associations: [],
  types: [
    {
      name: 'UserTask', extends: ['bpmn:UserTask'], properties: [
        { name: 'candidateStrategy', isAttr: true, type: 'String' },
        { name: 'candidateParam', isAttr: true, type: 'String' },
        { name: 'ccStrategy', isAttr: true, type: 'String' },
        { name: 'ccParam', isAttr: true, type: 'String' }
      ]
    },
    {
      name: 'ServiceTask', extends: ['bpmn:ServiceTask'], properties: [
        { name: 'class', isAttr: true, type: 'String' },
        { name: 'delegateExpression', isAttr: true, type: 'String' },
        { name: 'expression', isAttr: true, type: 'String' }
      ]
    }
  ]
})
export const flowableModdle = mk('flowable')
export const camundaModdle = mk('camunda')