export function fmtDateTime(v?: string | null): string {
  if (!v) return '未设置'
  const s = v.replace('T', ' ')
  return s.length >= 16 ? s.slice(0, 16) : s
}

export function fmtDate(v?: string | null): string {
  if (!v) return '—'
  return v.replace('T', ' ').slice(0, 10)
}

export function toInputDateTime(v?: string | null): string {
  if (!v) return ''
  return v.replace(' ', 'T').slice(0, 16)
}

export function toApiDateTime(v?: string | null): string | null {
  if (!v) return null
  const s = v.trim().replace('T', ' ')
  if (!s) return null
  return s.length === 16 ? `${s}:00` : s
}

export function fmtSize(bytes?: number | null): string {
  if (bytes == null) return '—'
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`
}

export function fmtMillis(ms?: number | null): string {
  if (!ms) return '—'
  const d = new Date(ms)
  const p = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`
}

export function sevCount(map: Record<string, number> | undefined | null, sev: number): number {
  if (!map) return 0
  return Number(map[String(sev)] ?? 0)
}

export const PROJECT_STATUS: Record<number, string> = { 0: '进行中', 1: '已完成', 2: '已归档' }
export const TASK_STATUS: Record<number, string> = { 0: '待解析', 1: '解析中', 2: '审查中', 3: '已完成', 4: '失败', 5: '已取消' }
export const PARSE_STATUS: Record<number, string> = { 0: '待解析', 1: '解析中', 2: '解析成功', 3: '解析失败' }
export const SEVERITY: Record<number, string> = { 1: '致命', 2: '严重', 3: '一般' }
export const REVIEW_STATUS: Record<number, string> = { 0: '待复核', 1: '已确认', 2: '误报' }
export const DOC_TYPE: Record<number, string> = { 1: '法规', 2: '范本', 3: '规范' }
export const KNOWLEDGE_STATUS: Record<number, string> = { 0: '待向量化', 1: '已向量化', 2: '失败' }
export const NOTIFY_TYPE: Record<number, string> = { 1: '系统通知', 2: '审查完成', 3: '任务失败' }
export const ROLE_TEXT: Record<string, string> = { ADMIN: '管理员', REVIEWER: '审查专家', USER: '投标专员' }
export const RULE_TYPE: Record<number, string> = { 1: '页数', 2: '目录', 3: '业绩', 4: '混装', 5: '时间', 6: '签章' }
export const RULE_NAME: Record<string, string> = {
  PAGE_LIMIT: '页数超限',
  TOC_ORDER: '目录顺序错误',
  PERF_QRCODE: '业绩二维码缺失',
  MIX_BIND: '商务技术混装',
  PASSWORD_TIME: '密码时间不符',
  SIGNATURE: '签字盖章缺失',
}

export function ruleName(code: string): string {
  return RULE_NAME[code] || code
}

export function taskTone(status: number): string {
  if (status === 3) return 'pine'
  if (status === 4) return 'seal'
  if (status === 5) return 'muted'
  return 'proof'
}

export function projectStatusTone(status: number): string {
  if (status === 1) return 'pine'
  if (status === 2) return 'muted'
  return 'proof'
}

export function parseStatusTone(status: number): string {
  if (status === 2) return 'pine'
  if (status === 3) return 'seal'
  return 'proof'
}

export function severityTone(sev: number): string {
  if (sev === 1) return 'seal'
  if (sev === 2) return 'ochre'
  return 'muted'
}
