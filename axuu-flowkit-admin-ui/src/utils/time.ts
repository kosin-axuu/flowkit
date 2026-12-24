/**
 * 统一将引擎（Camunda / Flowable）及后端返回的时间字符串格式化为 `YYYY-MM-DD HH:mm:ss`（本地时区）。
 * 兼容 Camunda (`2026-12-24T14:15:53.000+0800`)、Flowable (`2026-12-24T06:15:53.123Z`) 与普通 ISO 字符串。
 */
export function fmtTime(val?: string | number | Date | null): string {
  if (val == null || val === '') return '-'
  if (val instanceof Date) return formatDate(val)
  const raw = String(val).trim()
  if (!raw || raw === 'null') return '-'
  const normalized = raw.replace(/([+-]\d{2})(\d{2})$/, '$1:$2')
  const d = new Date(normalized)
  if (!Number.isNaN(d.getTime())) return formatDate(d)
  return raw.replace('T', ' ').replace(/\.\d+(Z|[+-]\d{2}:?\d{2})?$/, '')
}

function formatDate(d: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
}
