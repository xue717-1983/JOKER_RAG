<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { askQuestion, fetchQaHistory, fetchQaHistoryDetail, deleteQaHistory, type AskQuestionResponse, type QaHistoryItem } from '../../api/qa'
import { fetchGroups } from '../../api/group'
import { extractApiError } from '../../api/http'
import { humanizeModelErrorMessage } from '../../utils/model-error-message'
import PageTitleBar from '../../components/layout/PageTitleBar.vue'
import WorkbenchShell from '../../components/layout/WorkbenchShell.vue'
import WorkbenchSidebar from '../../components/layout/WorkbenchSidebar.vue'
import { useAppStore } from '../../stores/app'
import { useAuthStore } from '../../stores/auth'
import '../../assets/page-shell.css'
import '../../assets/qa-page.css'
import QaConversationPanel from './components/QaConversationPanel.vue'
import QaPromptPanel from './components/QaPromptPanel.vue'
import QaHistoryPanel from './components/QaHistoryPanel.vue'

const appStore = useAppStore()
const authStore = useAuthStore()
const question = ref('')
const submittedQuestion = ref('')
const result = ref<AskQuestionResponse | null>(null)
const askError = ref('')
const groupError = ref('')
const isSubmitting = ref(false)
const isGroupsRefreshing = ref(false)
const historyItems = ref<QaHistoryItem[]>([])
const historyError = ref('')
const hasMoreHistory = ref(false)
const isHistoryLoading = ref(false)
const isRestoringHistory = ref(false)
const activeHistoryId = ref<number | null>(null)
const deletingHistoryId = ref<number | null>(null)
const isHistoryOpen = ref(window.matchMedia('(min-width: 1101px)').matches)
let historyRequestId = 0
let detailRequestId = 0
let pageActive = true
let qaContextVersion = 0
let latestAskRequestId = 0

const currentGroupId = computed(() => appStore.currentGroupId)
const hasGroups = computed(() => appStore.visibleGroups.length > 0)
const currentGroup = computed(() => appStore.currentGroup)
const ownedGroups = computed(() => appStore.ownedGroups)
const joinedGroups = computed(() => appStore.joinedGroups)
const canSubmit = computed(
  () => currentGroupId.value !== null && hasGroups.value && !appStore.isGroupsLoading,
)
const questionLength = computed(() => question.value.trim().length)
const currentRoleLabel = computed(() => currentGroup.value === null ? '未选择' : currentGroup.value.relation === 'OWNER' ? '所有者' : '成员')
const availableGroupCount = computed(() => ownedGroups.value.length + joinedGroups.value.length)
const currentContextKey = computed(() => `${authStore.currentUser?.userId ?? 'anonymous'}:${currentGroupId.value ?? 'none'}`)
const pageHeroDescription = computed(() =>
  currentGroup.value === null
    ? '单轮知识问答：选组 → 提问 → 查看回答与证据。'
    : `当前知识库：${currentGroup.value.groupName}。回答严格限定在该组检索结果内。`,
)

watch(
  () => authStore.currentUser?.userId,
  () => {
    void refreshGroups()
  },
  { immediate: true },
)

watch(
  [() => authStore.currentUser?.userId, currentGroupId, () => appStore.isGroupsLoading],
  () => {
    qaContextVersion += 1
    latestAskRequestId += 1
    historyRequestId += 1
    detailRequestId += 1
    result.value = null
    question.value = ''
    submittedQuestion.value = ''
    askError.value = ''
    isSubmitting.value = false
    historyItems.value = []
    activeHistoryId.value = null
    hasMoreHistory.value = false
    historyError.value = ''
    isHistoryLoading.value = false
    isRestoringHistory.value = false
    deletingHistoryId.value = null
    if (authStore.currentUser && currentGroupId.value !== null && !appStore.isGroupsLoading) {
      void loadHistory(true)
    }
  },
  { immediate: true },
)

onBeforeUnmount(() => {
  pageActive = false
  qaContextVersion += 1
  historyRequestId += 1
  detailRequestId += 1
})

function isCurrentContext(version: number, groupId: number) {
  return pageActive && version === qaContextVersion && groupId === currentGroupId.value
}

async function loadHistory(restoreLatest = false, append = false) {
  const groupId = currentGroupId.value
  if (groupId === null || !authStore.currentUser || appStore.isGroupsLoading) return
  const version = qaContextVersion
  const requestId = ++historyRequestId
  isHistoryLoading.value = true
  historyError.value = ''
  try {
    const beforeId = append ? historyItems.value.at(-1)?.historyId : undefined
    const page = await fetchQaHistory(groupId, beforeId)
    if (!isCurrentContext(version, groupId) || requestId !== historyRequestId) return
    historyItems.value = append ? [...historyItems.value, ...page.items] : page.items
    hasMoreHistory.value = page.hasMore
    if (restoreLatest && page.items[0] && activeHistoryId.value === null && !isSubmitting.value && !question.value.trim()) {
      await restoreHistory(page.items[0].historyId)
    }
  } catch (error) {
    if (!isCurrentContext(version, groupId) || requestId !== historyRequestId) return
    historyError.value = extractApiError(error, '加载问答历史失败')
  } finally {
    if (isCurrentContext(version, groupId) && requestId === historyRequestId) isHistoryLoading.value = false
  }
}

async function restoreHistory(historyId: number) {
  const groupId = currentGroupId.value
  if (groupId === null || isSubmitting.value) return
  const version = qaContextVersion
  const requestId = ++detailRequestId
  isRestoringHistory.value = true
  historyError.value = ''
  try {
    const record = await fetchQaHistoryDetail(historyId)
    if (!isCurrentContext(version, groupId) || requestId !== detailRequestId || record.groupId !== groupId) return
    result.value = { ...record.result, historyId: record.historyId }
    question.value = record.question
    submittedQuestion.value = record.question
    activeHistoryId.value = record.historyId
    askError.value = ''
    // Avoid a long list pushing the restored answer below the fold on mobile.
    if (window.matchMedia('(max-width: 1100px)').matches) isHistoryOpen.value = false
  } catch (error) {
    if (isCurrentContext(version, groupId) && requestId === detailRequestId) historyError.value = extractApiError(error, '恢复问答记录失败')
  } finally {
    if (isCurrentContext(version, groupId) && requestId === detailRequestId) isRestoringHistory.value = false
  }
}

function startNewQuestion() {
  if (isSubmitting.value) return
  historyRequestId += 1
  detailRequestId += 1
  isHistoryLoading.value = false
  isRestoringHistory.value = false
  activeHistoryId.value = null
  question.value = ''
  submittedQuestion.value = ''
  result.value = null
  askError.value = ''
}

async function removeHistory(historyId: number) {
  if (isSubmitting.value || deletingHistoryId.value !== null || !window.confirm('删除这条问答历史？删除后无法恢复。')) return
  const groupId = currentGroupId.value
  if (groupId === null) return
  const version = qaContextVersion
  deletingHistoryId.value = historyId
  historyError.value = ''
  try {
    await deleteQaHistory(historyId)
    if (!isCurrentContext(version, groupId)) return
    const wasSelected = activeHistoryId.value === historyId
    if (wasSelected) startNewQuestion()
    historyItems.value = historyItems.value.filter((item) => item.historyId !== historyId)
    await loadHistory(wasSelected)
  } catch (error) {
    if (isCurrentContext(version, groupId)) historyError.value = extractApiError(error, '删除问答历史失败')
  } finally {
    if (isCurrentContext(version, groupId)) deletingHistoryId.value = null
  }
}

async function handleAsk() {
  const trimmedQuestion = question.value.trim()
  if (!canSubmit.value || currentGroupId.value === null) {
    askError.value = '请先选择群组后再提问。'
    return
  }
  if (trimmedQuestion.length === 0) {
    askError.value = '请输入问题。'
    return
  }
  const contextVersion = qaContextVersion
  const contextKey = currentContextKey.value
  const requestId = ++latestAskRequestId
  historyRequestId += 1
  detailRequestId += 1
  isHistoryLoading.value = false
  isRestoringHistory.value = false
  activeHistoryId.value = null
  submittedQuestion.value = trimmedQuestion
  isSubmitting.value = true
  askError.value = ''
  try {
    const nextResult = await askQuestion({
      groupId: currentGroupId.value,
      question: trimmedQuestion,
    })
    if (!isActiveAskRequest(contextVersion, contextKey, requestId)) return
    result.value = nextResult
    activeHistoryId.value = nextResult.historyId ?? null
    void loadHistory()
  } catch (error) {
    if (!isActiveAskRequest(contextVersion, contextKey, requestId)) return
    result.value = null
    askError.value = humanizeModelErrorMessage(
      extractApiError(error, '问答请求失败'),
      '问答请求失败',
    )
  } finally {
    if (isActiveAskRequest(contextVersion, contextKey, requestId)) {
      isSubmitting.value = false
    }
  }
}

async function refreshGroups() {
  isGroupsRefreshing.value = true
  groupError.value = ''
  try {
    const groupQueryResult = await fetchGroups()
    appStore.applyGroupQueryResult(groupQueryResult)
  } catch (error) {
    appStore.resetGroupContext(false)
    groupError.value = extractApiError(error, '获取问答空间失败')
  } finally {
    isGroupsRefreshing.value = false
  }
}

function checkCompletedHistory() {
  isHistoryOpen.value = true
  void loadHistory()
}

function selectGroup(groupId: number) {
  if (groupId === appStore.currentGroupId) {
    return
  }
  appStore.setCurrentGroupId(groupId)
}

function isActiveAskRequest(contextVersion: number, contextKey: string, requestId: number) {
  return (
    pageActive && contextVersion === qaContextVersion &&
    contextKey === currentContextKey.value &&
    requestId === latestAskRequestId &&
    !appStore.isGroupsLoading
  )
}
</script>

<template>
  <WorkbenchShell class="page-shell--qa" compact>
    <template #sidebar>
      <WorkbenchSidebar />
    </template>

    <template #main>
      <main class="qa-page">
        <PageTitleBar title="知识问答" :description="pageHeroDescription">
          <template #actions>
            <button class="ghost-button" type="button" :aria-expanded="isHistoryOpen" aria-controls="qa-history-panel" @click="isHistoryOpen = !isHistoryOpen">{{ isHistoryOpen ? '收起历史' : '历史记录' }}</button>
            <div class="page-title-meta">
              <div class="page-title-meta__item">
                <span>角色</span>
                <strong>{{ currentRoleLabel }}</strong>
              </div>
              <div class="page-title-meta__item">
                <span>可见组</span>
                <strong>{{ availableGroupCount }}</strong>
              </div>
            </div>
          </template>
        </PageTitleBar>

        <section class="qa-page__workspace" :class="{ 'qa-page__workspace--with-history': isHistoryOpen }">
          <QaHistoryPanel
            v-show="isHistoryOpen"
            :items="historyItems"
            :group-name="currentGroup?.groupName ?? '未选择知识库'"
            :selected-id="activeHistoryId"
            :loading="isHistoryLoading"
            :has-more="hasMoreHistory"
            :disabled="isSubmitting || isRestoringHistory"
            :deleting-id="deletingHistoryId"
            :error="historyError"
            @select="restoreHistory"
            @remove="removeHistory"
            @create="startNewQuestion"
            @refresh="loadHistory()"
            @load-more="loadHistory(false, true)"
          />
          <section class="qa-page__layout">
            <p v-if="historyError && !isHistoryOpen" class="feedback feedback--error" role="alert">{{ historyError }}</p>
            <QaPromptPanel
              :current-group="currentGroup"
              :owned-groups="ownedGroups"
              :joined-groups="joinedGroups"
              :current-group-id="currentGroupId"
              :question="question"
              :question-length="questionLength"
              :has-groups="hasGroups"
              :is-submitting="isSubmitting"
              :can-submit="canSubmit && !isRestoringHistory"
              :is-groups-refreshing="isGroupsRefreshing"
              :group-error="groupError"
              @update:question="question = $event"
              @refresh-groups="refreshGroups"
              @select-group="selectGroup"
              @submit="handleAsk"
            />

            <QaConversationPanel
              :current-group-name="currentGroup?.groupName ?? '未选择知识库'"
              :current-question="submittedQuestion"
              :result="result"
              :ask-error="askError"
              :is-groups-loading="appStore.isGroupsLoading || isRestoringHistory"
              :current-group-id="currentGroupId"
              :is-submitting="isSubmitting"
              @check-history="checkCompletedHistory"
            />
          </section>
        </section>
      </main>
    </template>
  </WorkbenchShell>
</template>
