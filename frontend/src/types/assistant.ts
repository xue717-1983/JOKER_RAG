export type AssistantToolMode = 'CHAT' | 'KB_SEARCH' | 'AGENT'

export type AssistantMessageRole = 'USER' | 'ASSISTANT' | 'TOOL'

export interface AssistantCitationItem {
  documentId: number | null
  chunkId: number | null
  chunkIndex: number | null
  fileName: string
  score: number
  snippet: string | null
}

export interface AssistantSessionListItem {
  sessionId: number
  title: string
  lastMessageAt: string | null
  currentModelConnectionId: number | null
  currentModelId: number | null
  currentInstructionProfileId: number | null
}

export interface AssistantSessionDetail {
  sessionId: number
  title: string
  status: string
  lastMessageAt: string | null
  createdAt: string
  currentModelConnectionId: number | null
  currentModelId: number | null
  currentInstructionProfileId: number | null
}

export interface AssistantAvailableModel {
  connectionId: number
  modelId: number
  providerType: string
  connectionName: string
  modelName: string
  ownerType: 'PLATFORM' | 'USER'
}

export interface AssistantMessageItem {
  messageId: number
  sessionId: number
  role: AssistantMessageRole
  toolMode: AssistantToolMode | null
  groupId: number | null
  content: string
  structuredPayload: string | null
  createdAt: string
}

export interface AssistantConversationContext {
  recentMessages: AssistantMessageItem[]
}

export interface AssistantChatPayload {
  sessionId: number | null
  message: string
  toolMode: AssistantToolMode
  groupId?: number | null
  requestId: string
  modelConnectionId?: number | null
  modelId?: number | null
  instructionProfileId?: number | null
}

export interface AgentReport {
  reportId: string
  title: string
  groupId: number
  createdAt: string
}
export interface AgentToolStep {
  index: number
  toolName: string
  label: string
  status: 'RUNNING' | 'COMPLETED' | 'FAILED'
  summary: string
  durationMs: number
  report?: AgentReport | null
}

export interface AssistantChatResult {
  sessionId: number
  messageId: number
  reply: string
  toolMode: AssistantToolMode
  groupId: number | null
  citations: AssistantCitationItem[]
  structuredPayload?: string | null
}

export interface AssistantChatStreamEvent {
  event: 'start' | 'delta' | 'done' | 'error' | 'tool'
  sessionId: number
  toolMode: AssistantToolMode
  groupId: number | null
  delta: string | null
  messageId: number | null
  reply: string | null
  citations: AssistantCitationItem[]
  error: string | null
  step?: AgentToolStep | null
  structuredPayload?: string | null
}

export interface AgentTaskRun {
  taskId: string
  requestId: string
  status: 'RUNNING' | 'COMPLETED' | 'CANCELLED' | 'TIMED_OUT' | 'BUDGET_EXCEEDED' | 'FAILED'
  errorCode: string | null
  modelCalls: number
  toolCalls: number
  estimatedTokens: number
  maxModelCalls: number
  maxToolCalls: number
  maxEstimatedTokens: number
  deadlineAt: string
  steps: AgentToolStep[]
  reports: AgentReport[]
}
export interface ReportPublication {
  reportId: string
  groupId: number
  groupName: string
  fileName: string
  documentId: number | null
  documentStatus: string | null
  canPublish: boolean
  reason: string
}
export interface ReportApproval {
  approvalId: string
  reportId: string
  contentHash: string
  title: string
  markdown: string
  groupId: number
  groupName: string
  fileName: string
  expiresAt: string
}
