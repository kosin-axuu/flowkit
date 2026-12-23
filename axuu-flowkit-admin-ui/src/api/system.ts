import http from './http'
import {seal} from '@/utils/rsa'

// ---- 用户 ----
export const userPage = (params: any) => http.get('/system/users', {params}) as Promise<any>
export const userDetail = (id: number) => http.get('/system/users/' + id) as Promise<any>
export const userCreate = async (data: any) =>
    http.post('/system/users', data?.password ? {...data, password: await seal(data.password)} : data) as Promise<any>
export const userUpdate = async (id: number, data: any) =>
    http.put('/system/users/' + id, data?.password ? {
        ...data,
        password: await seal(data.password)
    } : data) as Promise<any>
export const userDelete = (id: number) => http.delete('/system/users/' + id) as Promise<any>
export const userResetPwd = async (id: number, newPassword: string) =>
    http.put('/system/users/' + id + '/password', {newPassword: await seal(newPassword)}) as Promise<any>

// ---- 部门 ----
export const deptTree = () => http.get('/system/depts/tree') as Promise<any>
export const deptCreate = (data: any) => http.post('/system/depts', data) as Promise<any>
export const deptUpdate = (id: number, data: any) => http.put('/system/depts/' + id, data) as Promise<any>
export const deptDelete = (id: number) => http.delete('/system/depts/' + id) as Promise<any>

// ---- 岗位 ----
export const postPage = (params: any) => http.get('/system/posts', {params}) as Promise<any>
export const postAll = () => http.get('/system/posts/all') as Promise<any>
export const postCreate = (data: any) => http.post('/system/posts', data) as Promise<any>
export const postUpdate = (id: number, data: any) => http.put('/system/posts/' + id, data) as Promise<any>
export const postDelete = (id: number) => http.delete('/system/posts/' + id) as Promise<any>

// ---- 角色 ----
export const rolePage = (params: any) => http.get('/system/roles', {params}) as Promise<any>
export const roleAll = () => http.get('/system/roles/all') as Promise<any>
export const roleMenus = (id: number) => http.get('/system/roles/' + id + '/menus') as Promise<any>
export const roleCreate = (data: any) => http.post('/system/roles', data) as Promise<any>
export const roleUpdate = (id: number, data: any) => http.put('/system/roles/' + id, data) as Promise<any>
export const roleDelete = (id: number) => http.delete('/system/roles/' + id) as Promise<any>
export const roleAssignMenus = (id: number, ids: number[]) =>
    http.put('/system/roles/' + id + '/menus', {ids}) as Promise<any>
export const roleMembers = (id: number) => http.get('/system/roles/' + id + '/members') as Promise<any>
export const roleAssignMembers = (id: number, usernames: string[]) =>
    http.put('/system/roles/' + id + '/members', {usernames}) as Promise<any>

// ---- 只读用户目录（委托后端 UserDirectorySpi，支持外部用户中心 / 本地兜底） ----
export const directoryUsers = (keyword?: string, limit = 100) =>
    http.get('/directory/users', {params: {keyword: keyword || undefined, limit}}) as Promise<any>

// ---- 菜单 ----
export const menuTree = () => http.get('/system/menus/tree') as Promise<any>
export const menuCreate = (data: any) => http.post('/system/menus', data) as Promise<any>
export const menuUpdate = (id: number, data: any) => http.put('/system/menus/' + id, data) as Promise<any>
export const menuDelete = (id: number) => http.delete('/system/menus/' + id) as Promise<any>

// ---- 租户 ----
export const tenantList = () => http.get('/system/tenants') as Promise<any>
export const tenantCreate = (data: any) => http.post('/system/tenants', data) as Promise<any>
export const tenantUpdate = (id: number, data: any) => http.put('/system/tenants/' + id, data) as Promise<any>
export const tenantDelete = (id: number) => http.delete('/system/tenants/' + id) as Promise<any>

// ---- 操作日志 ----
export const operLogPage = (params: any) => http.get('/system/operlogs', {params}) as Promise<any>
export const operLogDelete = (id: number) => http.delete('/system/operlogs/' + id) as Promise<any>
export const operLogClear = () => http.delete('/system/operlogs') as Promise<any>

// ---- 开放接入（转发至所选引擎的 /api/open/admin/**） ----
export const openBinding = (engine: string) => http.get('/open/binding', {params: {engine}}) as Promise<any>
export const openBindingSave = (data: any) => http.put('/open/binding', data) as Promise<any>
export const openApplies = (params: any) => http.get('/open/applies', {params}) as Promise<any>
export const openRevoke = (engine: string, id: number) => http.post('/open/applies/' + id + '/revoke', null, {params: {engine}}) as Promise<any>
export const openDelivered = (engine: string, id: number) => http.post('/open/applies/' + id + '/delivered', null, {params: {engine}}) as Promise<any>
export const openRetryApplyCallback = (engine: string, id: number) => http.post('/open/applies/' + id + '/retry-callback', null, {params: {engine}}) as Promise<any>
export const openAudits = (params: any) => http.get('/open/audits', {params}) as Promise<any>
export const openInstances = (params: any) => http.get('/open/instances', {params}) as Promise<any>
export const openRetryInstanceCallback = (engine: string, id: number) => http.post('/open/instances/' + id + '/retry-callback', null, {params: {engine}}) as Promise<any>
export const openScopes = (engine: string) => http.get('/open/scopes', {params: {engine}}) as Promise<any>

// ---- 探活（后端 permitAll，用于登录页连通性自检） ----
export const ping = () => http.get('/ping') as Promise<any>