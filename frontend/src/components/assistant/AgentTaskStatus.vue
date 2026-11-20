<script setup lang="ts">
import { ref, watch, onBeforeUnmount } from 'vue'
import type { AgentTaskRun } from '../../types/assistant'
import { fetchAgentTasks, cancelAgentTask } from '../../api/assistant'
import AgentExecutionPanel from './AgentExecutionPanel.vue'
const props = defineProps<{ sessionId: number; sending: boolean }>()
const tasks = ref<AgentTaskRun[]>([])
const error = ref('')
let timer: ReturnType<typeof setTimeout> | null = null
let generation = 0
let stopped = false
const labels: Record<string,string> = { RUNNING: '执行中', COMPLETED: '已完成', CANCELLED: '已取消', TIMED_OUT: '已超时', BUDGET_EXCEEDED: '预算已耗尽', FAILED: '执行失败' }
async function load() {
  const version = ++generation
  try {
    const value = await fetchAgentTasks(props.sessionId)
    if (version !== generation || stopped) return
    tasks.value = value
  } catch { /* Keep the conversation usable when task metadata is temporarily unavailable. */ }
  if (!stopped && version === generation && (props.sending || tasks.value.some(t => t.status === 'RUNNING'))) timer = setTimeout(load, 2000)
}
watch(() => [props.sessionId, props.sending], () => {
  if (timer) clearTimeout(timer)
  void load()
}, { immediate: true })
onBeforeUnmount(() => { stopped = true; generation++; if (timer) clearTimeout(timer) })
async function cancel(task: AgentTaskRun) {
  error.value = ''
  try { await cancelAgentTask(task.requestId); await load() }
  catch { error.value = '停止任务未确认，请稍后重试。' }
}
</script>
<template>
  <details v-if="tasks.length" class="agent-task-status" :open="tasks[0]?.status !== 'COMPLETED' || undefined">
    <summary>任务状态与用量 <span>{{ labels[tasks[0]!.status] }}</span></summary>
    <article v-for="task in tasks.slice(0,5)" :key="task.taskId">
      <header><strong>{{ labels[task.status] }}</strong><button v-if="task.status === 'RUNNING'" type="button" @click="cancel(task)">停止任务</button></header>
      <p>模型 {{ task.modelCalls }}/{{ task.maxModelCalls }} 次 · 工具 {{ task.toolCalls }}/{{ task.maxToolCalls }} 次</p>
      <small>估算用量 {{ task.estimatedTokens }}/{{ task.maxEstimatedTokens }}，用于预算控制，非计费 Token</small>
      <p v-if="task.errorCode" class="agent-task-status__reason">{{ ({ TASK_TIMEOUT:'达到任务总时限', TASK_MODEL_BUDGET:'达到模型调用上限', TASK_TOOL_BUDGET:'达到工具调用上限', TASK_TOKEN_BUDGET:'达到估算用量上限', CALL_CANCELLED:'用户已停止任务', SERVER_RESTARTED:'服务重启，任务已中断' } as Record<string,string>)[task.errorCode] ?? '本轮未完成，可检查执行记录后重试' }}</p>
      <AgentExecutionPanel v-if="task.status !== 'COMPLETED' && task.status !== 'RUNNING'" :payload="JSON.stringify({ steps: task.steps, reports: task.reports })" />
    </article>
    <p v-if="error" role="alert">{{ error }}</p>
  </details>
</template>
<style scoped>
.agent-task-status { margin: 0.75rem; padding: 0.7rem; border: 1px solid #dfe8ef; border-radius: 0.65rem; background: #f5f9fc; color: #46677e; font-size: 0.78rem; }
.agent-task-status summary { cursor: pointer; }.agent-task-status summary span { margin-left: 0.5rem; color: #74899e; }
.agent-task-status article { padding-top: 0.7rem; margin-top: 0.6rem; border-top: 1px solid #e1e9f0; }
.agent-task-status header { display: flex; justify-content: space-between; align-items: center; gap: 0.5rem; }
.agent-task-status p { margin: 0.4rem 0; line-height: 1.6; }.agent-task-status small { color: #74899e; font-size: 0.72rem; }
.agent-task-status__reason { color: #966336; }.agent-task-status button { border: 1px solid #ccdde9; border-radius: 0.45rem; padding: 0.3rem 0.6rem; color: #365c76; background: white; font-size: 0.75rem; }
</style>
