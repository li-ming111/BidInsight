export interface PageResp<T> {
  total: number
  page: number
  size: number
  records: T[]
}

export interface UserInfo {
  id: number
  username: string
  nickname?: string | null
  roles: string[]
}

export interface LoginResp {
  token: string
  tokenType: string
  expiresIn: number
  user: UserInfo
}

export interface ProjectResp {
  id: number
  projectName: string
  tenderer?: string | null
  bidDeadline?: string | null
  description?: string | null
  status: number
  createdAt?: string | null
}

export interface ProjectStatsResp {
  taskCount: number
  doneCount: number
  issueCount: number
  severityDistribution: Record<string, number>
  ruleDistribution: RuleCount[]
}

export interface RuleCount {
  ruleCode: string
  count: number
}

export interface DocumentResp {
  id: number
  projectId: number
  fileName: string
  fileSize: number
  pageCount?: number | null
  version: number
  parseStatus: number
  createdAt?: string | null
}

export interface UploadInitResp {
  uploadId: string
  uploadedChunks: number[]
  instant: boolean
}

export interface ReviewTaskResp {
  id: number
  projectId: number
  documentId: number
  status: number
  progress: number
  issueCount: number
  fatalCount: number
  errorMessage?: string | null
  startedAt?: string | null
  finishedAt?: string | null
  createdAt?: string | null
}

export interface ReviewIssueResp {
  id: number
  ruleCode: string
  severity: number
  chapter?: string | null
  pageNo?: number | null
  content: string
  suggestion: string
  legalBasis?: string | null
  reviewStatus: number
  reviewRemark?: string | null
  reviewedAt?: string | null
}

export interface ChatSessionResp {
  id: number
  projectId?: number | null
  title: string
  createdAt?: string | null
  updatedAt?: string | null
}

export interface ChatMessageResp {
  id: number
  role: string
  content: string
  citations?: string | null
  createdAt?: string | null
}

export interface Citation {
  page_no?: number | null
  chapter?: string | null
  snippet?: string | null
}

export interface ContextDocument {
  content?: string
  page_no?: number | null
  chapter?: string | null
  score?: number
}

export interface NotificationResp {
  id: number
  title: string
  content: string
  type: number
  bizId?: number | null
  readFlag: number
  createdAt?: string | null
}

export interface DashboardResp {
  projectCount: number
  documentCount: number
  taskCount: number
  issueCount: number
  userCount: number
  severityDistribution: Record<string, number>
  trend: { day: string; count: number }[]
  topRules: RuleCount[]
}

export interface RuleConfigResp {
  id: number
  ruleCode: string
  ruleName: string
  ruleType: number
  configJson?: string | null
  severity: number
  enabled: number
}

export interface KnowledgeDocResp {
  id: number
  title: string
  docType: number
  chunkCount: number
  status: number
  createdAt?: string | null
}

export interface UserResp {
  id: number
  username: string
  nickname?: string | null
  email?: string | null
  status: number
  roles: string[]
  createdAt?: string | null
}

export interface AuditLogResp {
  id: number
  userId?: number | null
  username?: string | null
  module?: string | null
  action?: string | null
  method?: string | null
  uri?: string | null
  ip?: string | null
  costMs?: number | null
  success: number
  errorMsg?: string | null
  createdAt?: string | null
}

export interface LoginLogResp {
  id: number
  userId?: number | null
  username?: string | null
  ip?: string | null
  userAgent?: string | null
  success: number
  message?: string | null
  createdAt?: string | null
}

export interface OnlineUserResp {
  userId: number
  username: string
  lastActiveAt: number
}
