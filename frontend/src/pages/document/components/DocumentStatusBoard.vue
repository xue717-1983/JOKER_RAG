<script setup lang="ts">
import type { DocumentFailureItem, DocumentStatusSummaryItem } from '../documentPageView'

defineProps<{
  summaryItems: DocumentStatusSummaryItem[]
  recentFailures: DocumentFailureItem[]
  resultsSummary: string
  matchedCount: number
}>()
</script>

<template>
  <section class="document-status-board">
    <div class="document-status-board__summary">
      <article
        v-for="item in summaryItems"
        :key="item.key"
        class="document-status-board__card"
        :data-tone="item.tone"
      >
        <span>{{ item.label }}</span>
        <strong>{{ item.value }}</strong>
        <p>{{ item.description }}</p>
      </article>
    </div>

    <div class="document-status-board__footer">
      <p class="document-status-board__summary-text">{{ resultsSummary }}</p>
      <span class="panel__pill">当前命中 {{ matchedCount }}</span>
    </div>
    <details v-if="recentFailures.length > 0" class="document-status-board__failures">
      <summary>最近失败 · {{ recentFailures.length }} 个文件 <span>展开查看原因</span></summary>
      <ul class="document-status-board__failure-list">
        <li v-for="item in recentFailures" :key="item.documentId">
          <strong>{{ item.fileName }}</strong>
          <span>{{ item.reason }}</span>
          <small>{{ item.uploadedAt }}</small>
        </li>
      </ul>
    </details>
  </section>
</template>
