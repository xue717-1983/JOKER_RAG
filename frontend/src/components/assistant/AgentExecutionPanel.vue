<script setup lang="ts">
import { computed, ref } from 'vue'
import type { AgentReport, AgentToolStep } from '../../types/assistant'
import ReportPublicationButton from './ReportPublicationButton.vue'
import { downloadAgentReport } from '../../api/assistant'

const props = defineProps<{ payload?: string | null; steps?: AgentToolStep[]; live?: boolean }>()
const error = ref('')
const downloading = ref<string | null>(null)
const persisted = computed(() => {
  try { return JSON.parse(props.payload ?? '{}') as { steps?: AgentToolStep[]; reports?: AgentReport[] } }
  catch { return {} }
})
const resolvedSteps = computed(() => props.steps?.length ? props.steps : persisted.value.steps ?? [])
const reports = computed(() => {
  const items = [...(persisted.value.reports ?? []), ...resolvedSteps.value.flatMap((step) => step.report ? [step.report] : [])]
  return [...new Map(items.map((item) => [item.reportId, item])).values()]
})
async function download(report: AgentReport, format: 'md' | 'docx') {
  if (downloading.value) return
  error.value = ''
  downloading.value = `${report.reportId}-${format}`
  try {
    const blob = await downloadAgentReport(report.reportId, format)
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = `${report.title.replace(/[\\/:*?"<>|]/g, '_')}.${format}`
    document.body.appendChild(link)
    link.click()
    link.remove()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  } catch {
    error.value = '下载失败，请确认你仍有该知识库权限后重试。'
  } finally { downloading.value = null }
}
</script>

<template>
  <section v-if="resolvedSteps.length || reports.length" class="agent-execution" aria-label="任务执行记录">
    <details :open="live || undefined">
      <summary>工具执行记录 <span>{{ resolvedSteps.length }} 步{{ live ? ' · 执行中' : '' }}</span></summary>
      <ol class="agent-execution__steps">
        <li v-for="step in resolvedSteps" :key="step.index" :data-status="step.status">
          <span class="agent-execution__dot" aria-hidden="true">{{ step.status === 'RUNNING' ? '…' : step.status === 'FAILED' ? '!' : '✓' }}</span>
          <div><strong>{{ step.label }}</strong><p>{{ step.summary }}</p></div>
          <small>{{ step.status === 'RUNNING' ? '执行中' : step.status === 'FAILED' ? '未完成' : `${step.durationMs}ms` }}</small>
        </li>
      </ol>
    </details>
    <article v-for="report in reports" :key="report.reportId" class="agent-report">
      <div><span>分析报告 · 草稿</span><strong>{{ report.title }}</strong><small>含来源证据 · 入库需确认</small></div>
      <div class="agent-report__actions">
        <button type="button" :disabled="downloading !== null" @click="download(report, 'md')">{{ downloading === `${report.reportId}-md` ? '下载中…' : '下载 Markdown' }}</button>
        <button type="button" :disabled="downloading !== null" @click="download(report, 'docx')">{{ downloading === `${report.reportId}-docx` ? '下载中…' : '下载 Word' }}</button>
        <ReportPublicationButton :report="report" />
      </div>
    </article>
    <p v-if="error" class="agent-execution__error" role="alert">{{ error }}</p>
  </section>
</template>

<style scoped>
.agent-execution { display: grid; gap: 0.65rem; margin: 0.25rem 0 0.8rem; min-width: 0; }
.agent-execution details { border: 1px solid #dfe8ef; border-radius: 0.65rem; background: #f5f9fc; }
.agent-execution summary { padding: 0.7rem 0.8rem; color: #365c76; font-size: 0.8rem; cursor: pointer; }
.agent-execution summary span { margin-left: 0.4rem; color: #74899e; font-size: 0.73rem; }
.agent-execution__steps { display: grid; gap: 0.75rem; list-style: none; padding: 0 0.8rem 0.8rem; margin: 0; }
.agent-execution__steps li { display: flex; align-items: flex-start; gap: 0.5rem; min-width: 0; }
.agent-execution__dot { display: grid; place-items: center; flex: 0 0 1.1rem; height: 1.1rem; border-radius: 50%; background: #e1efe9; color: #417460; font-size: 0.7rem; }
li[data-status='RUNNING'] .agent-execution__dot { background: #dceaf5; color: #315a78; }
li[data-status='FAILED'] .agent-execution__dot { background: #fff0e5; color: #986538; }
.agent-execution__steps li > div { flex: 1; min-width: 0; }
.agent-execution__steps strong { color: #36566c; font-size: 0.78rem; font-weight: 600; }
.agent-execution__steps p { margin: 0.2rem 0 0; color: #74899e; font-size: 0.74rem; line-height: 1.6; overflow-wrap: anywhere; }
.agent-execution__steps small { flex-shrink: 0; color: #7a8fa0; font-size: 0.7rem; }
.agent-report { display: grid; gap: 0.65rem; padding: 0.8rem; border: 1px solid #d9e7f0; border-radius: 0.7rem; background: #f2f7fb; }
.agent-report > div:first-child { display: grid; gap: 0.3rem; min-width: 0; }
.agent-report span, .agent-report small { color: #74899e; font-size: 0.72rem; }
.agent-report strong { color: #315a78; font-size: 0.85rem; overflow-wrap: anywhere; }
.agent-report__actions { display: flex; flex-wrap: wrap; gap: 0.4rem; }
.agent-report button { min-height: 2rem; padding: 0.35rem 0.65rem; border: 1px solid #ccdde9; border-radius: 0.5rem; color: #365c76; background: white; font-size: 0.75rem; }
.agent-report button:disabled { opacity: 0.6; }
.agent-execution__error { margin: 0; font-size: 0.75rem; color: #98433e; }
</style>
