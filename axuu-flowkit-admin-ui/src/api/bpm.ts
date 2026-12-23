import http from './http'

// ---- 模型 ----
export const modelPage = (params: any) => http.get('/bpm/models', {params}) as Promise<any>
export const modelGet = (id: number) => http.get('/bpm/models/' + id) as Promise<any>
export const modelCreate = (data: any) => http.post('/bpm/models', data) as Promise<any>
export const modelUpdate = (id: number, data: any) => http.put('/bpm/models/' + id, data) as Promise<any>
// ---- M22 导入/导出 ----
export const modelImport = (file: File, engine?: string, key?: string) => {
    const fd = new FormData()
    fd.append('file', file)
    const params: any = {}
    if (engine) params.engine = engine
    if (key) params.key = key
    return http.post('/bpm/models/import', fd, {
        params,
        headers: {'Content-Type': 'multipart/form-data'}
    }) as Promise<any>
}
export const modelExport = (id: number) => http.get('/bpm/models/' + id + '/export', {responseType: 'blob'}) as Promise<Blob>
export const modelExportZip = (ids: number[]) => http.post('/bpm/models/export-zip', {ids}, {responseType: 'blob'}) as Promise<Blob>

export const modelSaveXml = (id: number, xml: string) => http.put('/bpm/models/' + id + '/xml', {xml}) as Promise<any>
export const modelDelete = (id: number) => http.delete('/bpm/models/' + id) as Promise<any>
export const modelValidate = (id: number) => http.post('/bpm/models/' + id + '/validate') as Promise<any>
export const modelDeploy = (id: number) => http.post('/bpm/models/' + id + '/deploy') as Promise<any>
export const modelSnapshots = (id: number) => http.get('/bpm/models/' + id + '/definitions') as Promise<any>

// ---- 定义（快照） ----
export const definitionPage = (params: any) => http.get('/bpm/definitions', {params}) as Promise<any>
export const definitionGet = (definitionId: string) => http.get('/bpm/definitions/' + encodeURIComponent(definitionId)) as Promise<any>
export const definitionSuspend = (definitionId: string) => http.post('/bpm/definitions/' + encodeURIComponent(definitionId) + '/suspend') as Promise<any>
export const definitionActivate = (definitionId: string) => http.post('/bpm/definitions/' + encodeURIComponent(definitionId) + '/activate') as Promise<any>
export const definitionDeleteDeployment = (definitionId: string, force = false) =>
    http.delete('/bpm/definitions/' + encodeURIComponent(definitionId) + '/deployment?force=' + force) as Promise<any>

// ---- 分类/表单 ----
/** status 不传=全量（分类管理页）；传 1=仅启用（模型/模板下拉） */
export const categoryList = (params?: { status?: number }) => http.get('/bpm/categories', {params}) as Promise<any>
export const categoryCreate = (data: any) => http.post('/bpm/categories', data) as Promise<any>
export const categoryUpdate = (id: number, data: any) => http.put('/bpm/categories/' + id, data) as Promise<any>
export const categoryDelete = (id: number) => http.delete('/bpm/categories/' + id) as Promise<any>
export const formPage = (params: any) => http.get('/bpm/forms', {params}) as Promise<any>
export const formAll = () => http.get('/bpm/forms/all') as Promise<any>
export const formCreate = (data: any) => http.post('/bpm/forms', data) as Promise<any>
export const formUpdate = (id: number, data: any) => http.put('/bpm/forms/' + id, data) as Promise<any>
export const formDelete = (id: number) => http.delete('/bpm/forms/' + id) as Promise<any>

// ---- CUSTOM 表单适配器（ADR-0018）----
export const adapterPage = (params: any) => http.get('/bpm/adapters', {params}) as Promise<any>
export const adapterEnabled = () => http.get('/bpm/adapters/enabled') as Promise<any>
export const adapterCreate = (data: any) => http.post('/bpm/adapters', data) as Promise<any>
export const adapterUpdate = (id: number, data: any) => http.put('/bpm/adapters/' + id, data) as Promise<any>
export const adapterDelete = (id: number) => http.delete('/bpm/adapters/' + id) as Promise<any>
export const customStartForm = (definitionId: string) =>
    http.get('/bpm/custom-form/start-form', {params: {definitionId}}) as Promise<any>

// ---- 模板 ----
export const templatePage = (params: any) => http.get('/bpm/templates', {params}) as Promise<any>
export const templateEnabled = () => http.get('/bpm/templates/enabled') as Promise<any>
// ---- M13 抄送 ----
// ---- M17 流程 BI ----
export const biOverview = (days: number) => http.get('/bpm/bi/overview', {params: {days}}) as Promise<any>
export const biTrend = (days: number) => http.get('/bpm/bi/trend', {params: {days}}) as Promise<any>
export const biNodeStats = (days: number) => http.get('/bpm/bi/node-stats', {params: {days}}) as Promise<any>
export const biPending = () => http.get('/bpm/bi/pending') as Promise<any>
export const biReturns = (params?: any) => http.get('/bpm/bi/returns', {params}) as Promise<any>

export const modelSavePerms = (id: number, map: any) => http.put('/bpm/models/' + id + '/field-perms', map) as Promise<any>
export const ccPage = (params: any) => http.get('/bpm/cc', {params}) as Promise<any>
export const ccUnread = () => http.get('/bpm/cc/unread') as Promise<any>
export const ccRead = (id: number) => http.put('/bpm/cc/' + id + '/read') as Promise<any>
export const ccReadAll = () => http.put('/bpm/cc/read-all') as Promise<any>
export const ccDel = (id: number) => http.delete('/bpm/cc/' + id) as Promise<any>
export const templateCreate = (data: any) => http.post('/bpm/templates', data) as Promise<any>
export const templateUpdate = (id: number, data: any) => http.put('/bpm/templates/' + id, data) as Promise<any>
export const templateDelete = (id: number) => http.delete('/bpm/templates/' + id) as Promise<any>

// ---- 发起（归因/注入在 InstanceService.start 已实装） ----
export const startInstance = (engine: string, definitionId: string, variables: any, businessKey?: string, nodeAssignees?: Record<string, any>) =>
    http.post('/bpm/instances/start/' + engine + '/' + encodeURIComponent(definitionId), {
        variables,
        businessKey,
        nodeAssignees: nodeAssignees && Object.keys(nodeAssignees).length ? nodeAssignees : undefined
    }) as Promise<any>
// ---- M9 工作台 / 运维 / 驾驶舱 ----
export const dashboard = () => http.get('/bpm/dashboard') as Promise<any>
export const todoList = (params?: any) => http.get('/bpm/tasks/todo', {params}) as Promise<any>
export const doneList = (params?: any) => http.get('/bpm/tasks/done', {params}) as Promise<any>
export const taskDetail = (engine: string, taskId: string) => http.get('/bpm/tasks/' + engine + '/' + encodeURIComponent(taskId)) as Promise<any>
export const taskClaim = (engine: string, taskId: string) => http.post('/bpm/tasks/' + engine + '/' + taskId + '/claim') as Promise<any>
export const taskUnclaim = (engine: string, taskId: string) => http.post('/bpm/tasks/' + engine + '/' + taskId + '/unclaim') as Promise<any>
export const taskTransfer = (engine: string, taskId: string, to: string) => http.post('/bpm/tasks/' + engine + '/' + taskId + '/transfer', {to}) as Promise<any>
export const taskDelegate = (engine: string, taskId: string, to: string) => http.post('/bpm/tasks/' + engine + '/' + taskId + '/delegate', {to}) as Promise<any>
export const taskResolve = (engine: string, taskId: string) => http.post('/bpm/tasks/' + engine + '/' + taskId + '/resolve') as Promise<any>
export const taskComplete = (engine: string, taskId: string, message: string, variables?: any, nextAssignees?: string[]) =>
    http.post('/bpm/tasks/' + engine + '/' + taskId + '/complete', {
        message,
        variables: variables || {},
        nextAssignees: nextAssignees && nextAssignees.length ? nextAssignees : undefined
    }) as Promise<any>
export const instanceActiveTasks = (engine: string, pid: string) =>
    http.get('/bpm/tasks/of/' + engine + '/' + encodeURIComponent(pid)) as Promise<any>
export const taskReturnableNodes = (engine: string, taskId: string) =>
    http.get('/bpm/tasks/' + engine + '/' + encodeURIComponent(taskId) + '/returnable-nodes') as Promise<any>
export const taskReturn = (engine: string, taskId: string, toKey: string, reason: string) =>
    http.post('/bpm/tasks/' + engine + '/' + taskId + '/return', {toKey, reason}) as Promise<any>
export const taskUrge = (engine: string, taskId: string) => http.post('/bpm/tasks/' + engine + '/' + taskId + '/urge') as Promise<any>
export const taskSign = (engine: string, taskId: string, type: string, users: string[], reason?: string) =>
    http.post('/bpm/tasks/' + engine + '/' + taskId + '/sign', {type, users, reason}) as Promise<any>
export const taskSignRemove = (engine: string, subTaskId: string) => http.post('/bpm/tasks/' + engine + '/' + subTaskId + '/sign-remove') as Promise<any>
export const taskSigns = (engine: string, taskId: string) => http.get('/bpm/tasks/' + engine + '/' + taskId + '/signs') as Promise<any>
export const myStarted = (params: any) => http.get('/bpm/instances/mine', {params}) as Promise<any>
export const runningList = (engine: string, params?: any) => http.get('/bpm/instances/running/' + engine, {params}) as Promise<any>
export const instanceWithdraw = (engine: string, pid: string) => http.post('/bpm/instances/' + engine + '/' + pid + '/withdraw') as Promise<any>
export const instanceCancel = (engine: string, pid: string, reason: string) => http.post('/bpm/instances/' + engine + '/' + pid + '/cancel', {reason}) as Promise<any>
export const instanceTrace = (engine: string, pid: string) => http.get('/bpm/instances/' + engine + '/' + pid + '/trace') as Promise<any>
// ---- M15 打印导出（blob 直通，见 http.ts）----
export const instancePrintHtml = (engine: string, pid: string) =>
    http.get('/bpm/instances/' + engine + '/' + encodeURIComponent(pid) + '/print?format=html', {responseType: 'blob'}) as Promise<Blob>
export const instancePrintPdf = (engine: string, pid: string) =>
    http.get('/bpm/instances/' + engine + '/' + encodeURIComponent(pid) + '/print?format=pdf', {responseType: 'blob'}) as Promise<Blob>
export const instanceVars = (engine: string, pid: string) => http.get('/bpm/instances/' + engine + '/' + pid + '/variables') as Promise<any>
export const instancePutVars = (engine: string, pid: string, vars: any) => http.put('/bpm/instances/' + engine + '/' + pid + '/variables', {variables: vars}) as Promise<any>
export const instanceDelVar = (engine: string, pid: string, name: string) => http.delete('/bpm/instances/' + engine + '/' + pid + '/variables/' + encodeURIComponent(name)) as Promise<any>
export const migrationPreview = (engine: string, pid: string, targetDefinitionId: string) =>
    http.get('/bpm/instances/' + engine + '/' + pid + '/migration?targetDefinitionId=' + encodeURIComponent(targetDefinitionId)) as Promise<any>
export const migrationRun = (engine: string, pid: string, targetDefinitionId: string, mappings: any[]) =>
    http.post('/bpm/instances/' + engine + '/' + pid + '/migration', {targetDefinitionId, mappings}) as Promise<any>
export const hookLogs = (params: any) => http.get('/hooks/logs', {params}) as Promise<any>

// ---- 消息中心 ----
export const noticePage = (params: any) => http.get('/system/notifications', {params}) as Promise<any>
export const noticeUnread = () => http.get('/system/notifications/unread-count') as Promise<any>
export const noticeRead = (id: number) => http.post('/system/notifications/' + id + '/read') as Promise<any>
export const noticeReadAll = () => http.post('/system/notifications/read-all') as Promise<any>