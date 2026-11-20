<script setup lang="ts">
import type { WorkspaceNodeType } from '../groupWorkspaceView'

defineProps<{
  ownedCount: number
  joinedCount: number
  invitationCount: number
  activeSection: WorkspaceNodeType | ''
}>()

const emit = defineEmits<{
  focus: [section: WorkspaceNodeType]
  create: []
}>()

function handleFocus(section: WorkspaceNodeType) {
  emit('focus', section)
}
</script>

<template>
  <section class="groups-summary" aria-labelledby="groups-summary-title">
    <div class="groups-summary__heading">
      <div>
        <h2 id="groups-summary-title">组一览</h2>
      </div>
      <button class="primary-button groups-summary__create" type="button" @click="emit('create')">
        创建组
      </button>
    </div>

    <div class="groups-summary__grid">
      <button
        class="groups-summary__card"
        :class="{ 'is-active': activeSection === 'ownedGroup' }"
        type="button"
        @click="handleFocus('ownedGroup')"
      >
        <span class="groups-summary__label">我拥有的</span>
        <strong>{{ ownedCount }}</strong>
        <small>进入你管理的知识库</small>
      </button>

      <button
        class="groups-summary__card"
        :class="{ 'is-active': activeSection === 'joinedGroup' }"
        type="button"
        @click="handleFocus('joinedGroup')"
      >
        <span class="groups-summary__label">我加入的</span>
        <strong>{{ joinedCount }}</strong>
        <small>进入你参与的知识库</small>
      </button>

      <button
        class="groups-summary__card groups-summary__card--pending"
        :class="{ 'is-active': activeSection === 'invitation' }"
        type="button"
        @click="handleFocus('invitation')"
      >
        <span class="groups-summary__label">
          待处理邀请
          <span v-if="invitationCount > 0" class="groups-summary__badge">待办</span>
        </span>
        <strong>{{ invitationCount }}</strong>
        <small>优先处理邀请</small>
      </button>
    </div>
  </section>
</template>

<style scoped>
.groups-summary {
  display: grid;
  gap: 0.9rem;
  min-width: 0;
  padding: 1rem 1.1rem;
  border: 1px solid rgba(98, 128, 158, 0.14);
  border-radius: 0.8rem;
  background: rgba(255, 255, 255, 0.95);
  box-shadow: 0 12px 28px rgba(13, 40, 58, 0.06);
}

.groups-summary__heading {
  display: flex;
  justify-content: space-between;
  gap: 1rem;
  align-items: center;
}

.groups-summary__eyebrow {
  margin: 0 0 0.3rem;
  font-size: 0.72rem;
  font-weight: 700;
  letter-spacing: 0.04em;
  line-height: 1.35;
  text-transform: none;
  color: #195a76;
}

.groups-summary__heading h2 {
  font-size: 1.15rem;
  margin: 0;
  color: #102a3b;
}

.groups-summary__intro {
  margin: 0.55rem 0 0;
  color: #4f6472;
  line-height: 1.65;
  max-width: 42rem;
}

.groups-summary__create {
  flex-shrink: 0;
}

.groups-summary__grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 0.9rem;
}

.groups-summary__card {
  display: grid;
  gap: 0.4rem;
  min-width: 0;
  padding: 0.8rem 1rem;
  grid-template-columns: minmax(0, 1fr) auto;
  align-items: center;
  border-radius: 0.7rem;
  border: 1px solid rgba(16, 42, 59, 0.08);
  background: rgba(255, 255, 255, 0.9);
  color: #102a3b;
  text-align: left;
  overflow: visible;
  transition:
    transform 0.18s ease,
    border-color 0.18s ease,
    box-shadow 0.18s ease;
}

.groups-summary__card:hover {
  transform: translateY(-1px);
  border-color: rgba(25, 90, 118, 0.24);
  box-shadow: 0 16px 30px rgba(16, 42, 59, 0.08);
}

.groups-summary__card strong {
  font-size: 1.65rem;
  line-height: 1.15;
}

.groups-summary__label {
  display: inline-flex;
  align-items: center;
  gap: 0.45rem;
  font-size: 0.84rem;
  font-weight: 600;
  color: #335567;
}

.groups-summary__badge {
  padding: 0.14rem 0.42rem;
  border-radius: 0.4rem;
  background: rgba(226, 111, 60, 0.14);
  color: #9b3f1b;
  font-size: 0.72rem;
}

.groups-summary__card small {
  grid-column: 1 / -1;
  color: #607684;
  line-height: 1.5;
}

.groups-summary__card.is-active {
  border-color: rgba(25, 90, 118, 0.3);
  background: linear-gradient(150deg, rgba(244, 251, 255, 0.98), rgba(226, 240, 247, 0.92));
  box-shadow: 0 20px 44px rgba(16, 42, 59, 0.12);
}

.groups-summary__card--pending {
  background: linear-gradient(150deg, rgba(255, 251, 246, 0.96), rgba(255, 242, 233, 0.9));
}

@media (max-width: 900px) {
  .groups-summary__grid {
    gap: 0.5rem;
  }


}

@media (max-width: 600px) {
  .groups-summary { padding: 0.85rem; gap: 0.75rem; }
  .groups-summary__intro { font-size: 0.82rem; }
  .groups-summary__card { padding: 0.7rem; grid-template-columns: 1fr; gap: 0.35rem; }
  .groups-summary__card small { display: none; }
  .groups-summary__label { font-size: 0.75rem; flex-wrap: wrap; }
}
</style>
