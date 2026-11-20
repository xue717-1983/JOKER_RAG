<script setup lang="ts">
import type { JoinRequestItem } from '../../../api/group'

defineProps<{
  myJoinRequests: JoinRequestItem[]
  isMyRequestsLoading: boolean
  joinGroupCode: string
  isSubmittingJoinRequest: boolean
}>()

const emit = defineEmits<{
  submitJoinRequest: []
  'update:joinGroupCode': [value: string]
}>()

function handleJoinGroupCodeInput(event: Event) {
  emit('update:joinGroupCode', (event.target as HTMLInputElement).value)
}

function requestStatus(status: string) {
  return { PENDING: '待审批', APPROVED: '已通过', REJECTED: '已拒绝', CANCELED: '已取消' }[status] ?? status
}
</script>

<template>
  <section class="group-home-overview" aria-label="加入与申请">
    <article class="group-home-overview__card">
      <div class="group-home-overview__header">
        <h3>加入知识库</h3>
      </div>
      <p class="group-home-overview__copy">使用对方提供的组织 ID 申请加入。</p>
      <label class="groups-form-field">
        <span>组织 ID</span>
        <input
          :value="joinGroupCode"
          type="text"
          maxlength="80"
          placeholder="例如：engineering-team"
          @input="handleJoinGroupCodeInput"
          @keydown.enter.prevent="!isSubmittingJoinRequest && emit('submitJoinRequest')"
        />
      </label>
      <button class="primary-button" :disabled="isSubmittingJoinRequest" type="button" @click="emit('submitJoinRequest')">
        {{ isSubmittingJoinRequest ? '提交中…' : '提交加入申请' }}
      </button>
    </article>

    <article class="group-home-overview__card">
      <div class="group-home-overview__header">
        <h3>我的申请</h3>
        <span class="panel__pill panel__pill--soft">{{ myJoinRequests.length }}</span>
      </div>
      <p v-if="isMyRequestsLoading" class="placeholder-text">正在加载申请…</p>
      <p v-else-if="myJoinRequests.length === 0" class="placeholder-text">暂无跟进中的申请。</p>
      <ul v-else class="group-home-overview__list">
        <li v-for="request in myJoinRequests" :key="request.requestId">
          <div class="group-home-overview__request-title">
            <strong>{{ request.groupName }}</strong>
            <span class="panel__pill panel__pill--soft">{{ requestStatus(request.status) }}</span>
          </div>
          <span class="group-home-overview__code">{{ request.groupCode }}</span>
        </li>
      </ul>
    </article>
  </section>
</template>

<style scoped>
.group-home-overview { display: grid; gap: 0.9rem; min-width: 0; }
.group-home-overview__card { display: grid; gap: 0.8rem; min-width: 0; padding: 1rem; border-radius: 0.8rem; border: 1px solid rgba(16, 42, 59, 0.08); background: rgba(255, 255, 255, 0.94); }
.group-home-overview__header,
.group-home-overview__request-title { display: flex; align-items: center; justify-content: space-between; gap: 0.6rem; min-width: 0; }
.group-home-overview__header h3 { margin: 0; color: #102a3b; font-size: 0.95rem; }
.group-home-overview__copy { margin: 0; color: #607684; font-size: 0.82rem; line-height: 1.6; }
.group-home-overview__list { display: grid; gap: 0.6rem; margin: 0; padding: 0; list-style: none; }
.group-home-overview__list li { display: grid; gap: 0.4rem; min-width: 0; padding: 0.7rem; background: #f5f9fc; border-radius: 0.6rem; }
.group-home-overview__list strong { min-width: 0; overflow-wrap: anywhere; font-size: 0.85rem; }
.group-home-overview__code { color: #607684; overflow-wrap: anywhere; font-size: 0.75rem; line-height: 1.5; }
.group-home-overview .placeholder-text { margin: 0; padding: 0.75rem; font-size: 0.82rem; }
</style>
