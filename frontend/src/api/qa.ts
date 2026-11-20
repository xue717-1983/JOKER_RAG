import axios from 'axios'
import { QA_REQUEST_TIMEOUT_MS } from '../constants/qa'
import http, { type ApiResponse } from './http'

export interface CitationItem {
  documentId: number | null
  chunkId: number | null
  chunkIndex: number | null
  fileName: string
  score: number
  snippet: string | null
}

export interface AskQuestionPayload {
  groupId: number
  question: string
}

export interface AskQuestionResponse {
  answered: boolean
  answer: string | null
  reasonCode: string | null
  reasonMessage: string | null
  citations: CitationItem[]
  historyId?: number | null
}

export async function askQuestion(payload: AskQuestionPayload): Promise<AskQuestionResponse> {
  const { data } = await http.post<AskQuestionResponse>('/qa/ask', payload, {
    timeout: QA_REQUEST_TIMEOUT_MS,
  }).catch((error: unknown) => {
    if (axios.isAxiosError(error)) {
      if (error.code === 'ECONNABORTED' || error.code === 'ETIMEDOUT') {
        throw new Error('等待回答超时，后台可能仍在处理。请稍后查看历史记录，避免立即重复提交。')
      }
      if (error.code === 'ERR_NETWORK' || error.response?.status === 502 || error.response?.status === 504) {
        throw new Error('与问答服务的连接中断，后台可能仍在处理。请检查网络，并稍后查看历史记录。')
      }
    }
    throw error
  })

  return {
    answered: data.answered,
    answer: data.answer ?? null,
    reasonCode: data.reasonCode ?? null,
    reasonMessage: data.reasonMessage ?? null,
    citations: data.citations ?? [],
    historyId: data.historyId ?? null,
  }
}

export interface QaHistoryItem {
  historyId: number
  groupId: number
  question: string
  answered: boolean
  createdAt: string
}

export interface QaHistoryPage {
  items: QaHistoryItem[]
  hasMore: boolean
}

export interface QaHistoryDetail extends Omit<QaHistoryItem, 'answered'> {
  result: AskQuestionResponse
}

function unwrapHistory<T>(payload: ApiResponse<T>): T {
  if (!payload.success || payload.data == null) throw new Error(payload.message ?? '读取问答历史失败')
  return payload.data
}

export async function fetchQaHistory(groupId: number, beforeId?: number): Promise<QaHistoryPage> {
  const { data } = await http.get<ApiResponse<QaHistoryPage>>('/qa/history', { params: { groupId, beforeId } })
  return unwrapHistory(data)
}

export async function fetchQaHistoryDetail(historyId: number): Promise<QaHistoryDetail> {
  const { data } = await http.get<ApiResponse<QaHistoryDetail>>(`/qa/history/${historyId}`)
  return unwrapHistory(data)
}

export async function deleteQaHistory(historyId: number): Promise<void> {
  const { data } = await http.delete<ApiResponse<null>>(`/qa/history/${historyId}`)
  if (!data.success) throw new Error(data.message ?? '删除问答历史失败')
}
