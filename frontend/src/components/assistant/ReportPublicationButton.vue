<script setup lang="ts">
import { onMounted, ref, onBeforeUnmount } from 'vue'
import type { AgentReport, ReportApproval, ReportPublication } from '../../types/assistant'
import { fetchReportPublication, prepareReportApproval, publishAgentReport, rejectReportApproval } from '../../api/assistant'
import { extractApiError } from '../../api/http'
import MarkdownContent from '../MarkdownContent.vue'
import { documentRecordLocation } from '../../utils/document-link'
const props = defineProps<{ report: AgentReport }>()
const publication = ref<ReportPublication | null>(null)
const approval = ref<ReportApproval | null>(null)
const dialog = ref<HTMLDialogElement | null>(null)
const busy = ref(false)
const error = ref('')
let oldOverflow: string | null = null
let disposed = false
function restoreScroll() { if (oldOverflow !== null) { document.body.style.overflow = oldOverflow; oldOverflow = null } }
async function refresh() {
  try { const value = await fetchReportPublication(props.report.reportId); if (!disposed) publication.value = value }
  catch { /* Preparing the action will surface the current permission error. */ }
}
onMounted(refresh)
onBeforeUnmount(() => { disposed = true; dialog.value?.close(); restoreScroll() })
async function preview() {
  if (busy.value) return
  busy.value = true; error.value = ''
  try {
    const value = await prepareReportApproval(props.report.reportId)
    if (disposed) return
    approval.value = value
    oldOverflow = document.body.style.overflow; document.body.style.overflow = 'hidden'
    dialog.value?.showModal()
  } catch (e) { error.value = extractApiError(e, '无法准备入库，请检查知识库写权限') }
  finally { busy.value = false }
}
async function cancel() {
  if (busy.value) return
  if (approval.value) {
    busy.value = true
    try { await rejectReportApproval(approval.value) }
    catch { /* Closing never grants approval; any unused preview expires. */ }
    finally { busy.value = false }
  }
  dialog.value?.close(); restoreScroll(); approval.value = null
}
async function confirm() {
  if (!approval.value || busy.value) return
  busy.value = true; error.value = ''
  try {
    const state = await publishAgentReport(approval.value)
    if (disposed) return
    publication.value = state
    dialog.value?.close(); restoreScroll(); approval.value = null
  } catch (e) { error.value = extractApiError(e, '入库结果尚未确认，请重试或刷新状态；重试不会重复创建文档') }
  finally { busy.value = false }
}
</script>

<template>
  <span class="report-publish">
    <RouterLink v-if="publication?.documentId" class="report-publish__link" :to="documentRecordLocation(publication.groupId, publication.documentId)!">
      {{ publication.documentStatus === 'DELETED' ? '已入库文档已删除' : '查看入库文档 ↗' }}
    </RouterLink>
    <button v-else type="button" :disabled="busy || publication?.canPublish === false" :title="publication?.reason" @click="preview">
      {{ busy ? '正在准备…' : publication?.canPublish === false ? '需知识库所有者入库' : '保存到知识库' }}
    </button>
    <p v-if="error && !approval" class="report-publish__error" role="alert">{{ error }}</p>
    <Teleport to="body">
      <dialog ref="dialog" class="report-approval" aria-labelledby="report-approval-title" @cancel.prevent="cancel" @close="restoreScroll">
        <template v-if="approval">
          <header><div><p>报告入库确认</p><h2 id="report-approval-title">确认保存到知识库</h2></div><button type="button" :disabled="busy" aria-label="关闭入库确认" @click="cancel">×</button></header>
          <dl><div><dt>目标知识库</dt><dd>{{ approval.groupName }}</dd></div><div><dt>文件名称</dt><dd>{{ approval.fileName }}</dd></div></dl>
          <p class="report-approval__hint">将保存以下内容并开始解析。当前确认绑定此版本，10 分钟内有效。</p>
          <div class="report-approval__preview" role="region" aria-label="待入库报告内容" tabindex="0"><MarkdownContent :content="approval.markdown" mode="markdown" /></div>
          <p v-if="error" class="report-publish__error" role="alert">{{ error }}</p>
          <footer><button type="button" :disabled="busy" @click="cancel">暂不入库</button><button type="button" class="report-approval__confirm" :disabled="busy" @click="confirm">{{ busy ? '正在保存…' : '确认入库' }}</button></footer>
        </template>
      </dialog>
    </Teleport>
  </span>
</template>

<style scoped>
.report-publish { display: inline-flex; align-items: center; flex-wrap: wrap; gap: 0.4rem; min-width: 0; }
.report-publish button,.report-approval button { min-height: 2rem; padding: 0.35rem 0.65rem; border: 1px solid #ccdde9; border-radius: 0.5rem; color: #365c76; background: white; font-size: 0.75rem; }
.report-publish__link { color: #315a78; font-size: 0.78rem; text-decoration: underline; text-underline-offset: 3px; }
.report-publish__error { margin: 0.4rem 0; color: #98433e; font-size: 0.8rem; line-height: 1.6; overflow-wrap: anywhere; }
.report-approval { width: min(48rem,calc(100% - 2rem)); max-height: calc(100dvh - 2rem); padding: 1.25rem; margin: auto; border: 1px solid #dce6ee; border-radius: 0.9rem; color: #17354b; background: white; box-shadow: 0 24px 64px #10263e33; overflow-y: auto; }
.report-approval::backdrop { background: #10203366; backdrop-filter: blur(3px); }
.report-approval header { display: flex; justify-content: space-between; gap: 1rem; align-items: flex-start; }
.report-approval header p { color: #74899e; font-size: 0.72rem; margin: 0 0 0.3rem; }
.report-approval h2 { font-size: 1.15rem; margin: 0; }
.report-approval dl { display: grid; gap: 0.65rem; padding: 0.85rem; border-radius: 0.65rem; background: #f2f7fb; font-size: 0.8rem; }
.report-approval dl div { display: grid; grid-template-columns: 6rem minmax(0,1fr); gap: 0.5rem; }
.report-approval dt { color: #74899e; }.report-approval dd { margin: 0; overflow-wrap: anywhere; }
.report-approval__hint { font-size: 0.78rem; color: #6c8193; line-height: 1.6; }
.report-approval__preview { padding: 1rem; max-height: 42dvh; overflow: auto; border: 1px solid #dfe8ef; border-radius: 0.65rem; font-size: 0.85rem; }
.report-approval footer { display: flex; justify-content: flex-end; gap: 0.5rem; padding-top: 1rem; }
.report-approval footer button { min-height: 2.5rem; padding-inline: 1rem; }
.report-approval .report-approval__confirm { background: #315a78; color: white; border-color: #315a78; }
.report-approval :disabled,.report-publish :disabled { cursor: not-allowed; opacity: 0.65; }
.report-approval button:focus-visible,.report-publish button:focus-visible { outline: 2px solid #477d9d; outline-offset: 3px; }
</style>
