import http from './http'

/** M16 能力注册表：分组 {assign,cc,fieldperm,formtype,engine,notify} */
export const capabilities = () => http.get('/capabilities') as Promise<any>