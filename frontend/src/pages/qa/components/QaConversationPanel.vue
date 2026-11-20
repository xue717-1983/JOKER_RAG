<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import type { AskQuestionResponse } from '../../../api/qa'
import CitationList from '../../../components/CitationList.vue'
import MarkdownContent from '../../../components/MarkdownContent.vue'
import { humanizeQaRefusalMessage } from '../../../utils/model-error-message'

const props = defineProps<{
  currentGroupId: number | null
  currentGroupName: string
  currentQuestion: string
  result: AskQuestionResponse | null
  askError: string
  isGroupsLoading: boolean
  isSubmitting: boolean
}>()

const emit = defineEmits<{ 'check-history': [] }>()
const elapsedSeconds = ref(0)
let waitTimer: ReturnType<typeof setInterval> | null = null
function stopWaitTimer() {
  if (waitTimer !== null) clearInterval(waitTimer)
  waitTimer = null
}
watch(() => props.isSubmitting, (submitting) => {
  stopWaitTimer()
  elapsedSeconds.value = 0
  if (!submitting) return
  const startedAt = Date.now()
  waitTimer = setInterval(() => { elapsedSeconds.value = Math.floor((Date.now() - startedAt) / 1000) }, 1000)
}, { immediate: true })
onBeforeUnmount(stopWaitTimer)
const elapsedLabel = computed(() => elapsedSeconds.value < 60
  ? `${elapsedSeconds.value} 秒`
  : `${Math.floor(elapsedSeconds.value / 60)} 分 ${elapsedSeconds.value % 60} 秒`)

const refusalMessage = computed(() =>
  humanizeQaRefusalMessage(props.result?.reasonCode, props.result?.reasonMessage),
)

const refusalTitle = computed(() => {
  const code = props.result?.reasonCode
  if (code === 'INSUFFICIENT_EVIDENCE') return '证据不足'
  if (code === 'ANSWER_FORMAT_ERROR') return '模型输出异常'
  if (code && code.startsWith('MODEL_')) return '模型暂不可用'
  if (code === 'PROVIDER_ERROR' || code === 'PROVIDER_RATE_LIMITED') return '模型服务异常'
  return '本次未能回答'
})
</script>

<template>
  <article class="panel qa-conversation-panel" aria-labelledby="qa-result-heading" :aria-busy="isSubmitting">
    <header class="panel__header">
      <h2 id="qa-result-heading">回答与证据</h2>
      <span v-if="result && !isSubmitting && !askError" class="panel__pill">{{ result.answered ? '已回答' : '证据不足或暂未回答' }}</span>
    </header>

    <section v-if="currentQuestion" class="qa-conversation-panel__question-card">
      <div class="qa-conversation-panel__question-meta">
        <span>本次问题</span>
        <strong>{{ currentGroupName }}</strong>
      </div>
      <p>{{ currentQuestion }}</p>
    </section>

    <div v-if="askError" class="qa-result-state qa-result-state--error" role="alert">
      <strong>本次请求未完成</strong>
      <p>{{ askError }}</p>
      <span>已完成的问答会保存到历史中，可先检查记录，再决定是否重试。</span>
      <button class="ghost-button" type="button" @click="emit('check-history')">查看已完成记录</button>
    </div>
    <div v-else-if="isGroupsLoading" class="qa-result-state" role="status">
      <strong>正在同步知识库</strong>
      <p>准备好可用范围后，就可以开始提问。</p>
    </div>
    <div v-else-if="isSubmitting" class="qa-result-state qa-result-state--loading" role="status">
      <span class="qa-result-state__icon" aria-hidden="true">⌕</span>
      <strong>正在检索证据并生成回答…</strong>
      <p>{{ elapsedSeconds >= 15 ? '本次生成耗时较长，正在等待服务端返回。完成后会自动显示，请勿重复提交。' : '系统正在核对当前知识库中的相关文档。' }}</p>
      <span class="qa-result-state__elapsed" aria-hidden="true">已等待 {{ elapsedLabel }}</span>
    </div>
    <div v-else-if="result === null" class="qa-result-state">
      <span class="qa-result-state__icon" aria-hidden="true">“</span>
      <strong>{{ currentGroupId === null ? '先选择一个知识库' : '从一个具体问题开始' }}</strong>
      <p>{{ currentGroupId === null ? '创建或加入知识库后，即可在这里提问。' : '在上方输入问题，回答和引用证据会在这里展示。' }}</p>
      <div class="qa-result-state__steps" aria-label="问答步骤">
        <span>1 选择知识库</span><span>2 提出问题</span><span>3 核对证据</span>
      </div>
    </div>

    <div v-else class="qa-result-grid">
      <section v-if="result.answered" class="qa-answer-card">
        <div class="qa-answer-card__header">
          <h3>回答正文</h3>
          <span class="qa-answer-card__badge">基于证据</span>
        </div>
        <MarkdownContent class="qa-answer-card__body" :content="result.answer ?? ''" mode="markdown" show-copy />
        <p class="qa-answer-card__source">回答基于当前知识库检索结果，请结合引用内容核对。</p>
      </section>
      <section v-else class="qa-refusal-card">
        <div class="qa-refusal-card__head">
          <strong>{{ refusalTitle }}</strong>
          <span v-if="result.reasonCode">{{ result.reasonCode }}</span>
        </div>
        <p>{{ refusalMessage }}</p>
      </section>

      <aside class="qa-evidence-panel" aria-label="引用证据">
        <CitationList
          :citations="result.citations"
          :group-id="currentGroupId"
          title="引用证据"
          summary="对照引用文件与原文片段核对回答，相关性分数仅供参考。"
          :empty-text="result.answered ? '已生成回答，但暂无可用证据片段。' : '本次暂无可用证据。可补充相关文档或调整问题后重试。'"
        />
      </aside>
    </div>
  </article>
</template>
