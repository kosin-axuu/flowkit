/** 状态数字约定（M11）：启停类 status 一律 tinyint，1=启用 0=停用。
 *  生命周期状态机保留字符串码（bpm_model DRAFT/DEPLOYED/OFFLINE、bpm_sign_task WAIT/DONE、admin_sync_task PENDING）。 */
export const S_ON = 1
export const S_OFF = 0
export const isOn = (v: any) => Number(v) === S_ON
export const statusText = (v: any) => (isOn(v) ? '启用' : '停用')
export const statusTag = (v: any) => (isOn(v) ? 'success' : 'info')