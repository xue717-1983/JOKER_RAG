<script setup lang="ts">
import type { QaHistoryItem } from '../../../api/qa'
import { formatChinaDateTime } from '../../../utils/date-time'

defineProps<{
  items: QaHistoryItem[]
  groupName: string
  selectedId: number | null
  loading: boolean
  hasMore: boolean
  disabled: boolean
  deletingId: number | null
  error: string
}>()
const emit = defineEmits<{ select: [id: number]; remove: [id: number]; loadMore: []; refresh: []; create: [] }>()
</script>

<template>
  <aside id="qa-history-panel" class="qa-history" aria-label="知识问答历史">
    <header class="qa-history__header">
      <h2>历史记录</h2>
      <button class="ghost-button" type="button" :disabled="disabled" @click="emit('create')">新问题</button>
    </header>
    <p class="qa-history__scope" :title="groupName">{{ groupName }} · 仅自己可见</p>
    <p v-if="error" class="qa-history__error" role="alert">{{ error }}<button class="ghost-button" type="button" :disabled="loading || disabled" @click="emit('refresh')">重试</button></p>
    <p v-if="loading && items.length === 0" class="qa-history__empty" role="status">正在加载历史…</p>
    <p v-else-if="items.length === 0 && !error" class="qa-history__empty">还没有问答记录，提交问题后会自动保存。</p>
    <div v-if="items.length > 0" class="qa-history__scroll" role="region" aria-label="历史问题列表，可滚动" tabindex="0">
      <ul class="qa-history__list">
        <li v-for="item in items" :key="item.historyId" :class="{ 'is-active': item.historyId === selectedId }">
          <button class="qa-history__select" type="button" :disabled="disabled" :aria-current="item.historyId === selectedId ? 'true' : undefined" @click="emit('select', item.historyId)">
            <strong :title="item.question">{{ item.question }}</strong>
            <time :datetime="item.createdAt">{{ formatChinaDateTime(item.createdAt) }}</time>
            <span>{{ item.answered ? '已回答' : '未能回答' }}</span>
          </button>
          <button class="qa-history__delete" type="button" :aria-label="`删除历史：${item.question}`" :disabled="disabled || deletingId !== null" @click="emit('remove', item.historyId)">{{ deletingId === item.historyId ? '删除中' : '删除' }}</button>
        </li>
      </ul>
      <button v-if="hasMore" class="ghost-button qa-history__more" type="button" :disabled="loading || disabled" @click="emit('loadMore')">{{ loading ? '正在加载…' : '加载更早记录' }}</button>
    </div>
  </aside>
</template>
