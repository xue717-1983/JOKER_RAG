<script setup lang="ts">
import { computed } from 'vue'
import type { GroupItem } from '../../../api/group'

const props = defineProps<{
  currentGroup: GroupItem | null
  currentGroupId: number | null
  ownedGroups: GroupItem[]
  joinedGroups: GroupItem[]
  question: string
  questionLength: number
  hasGroups: boolean
  canSubmit: boolean
  isGroupsRefreshing: boolean
  isSubmitting: boolean
  groupError: string
}>()

const emit = defineEmits<{
  'update:question': [value: string]
  'refresh-groups': []
  'select-group': [groupId: number]
  submit: []
}>()

const selectableGroups = computed(() => props.ownedGroups.length + props.joinedGroups.length)

function handleGroupChange(event: Event) {
  const value = Number((event.target as HTMLSelectElement).value)
  if (Number.isInteger(value) && value > 0) {
    emit('select-group', value)
  }
}
</script>

<template>
  <article class="panel qa-prompt-panel" aria-labelledby="qa-prompt-heading">
    <header class="panel__header">
      <h2 id="qa-prompt-heading">提出问题</h2>
      <button class="ghost-button" type="button" :disabled="isGroupsRefreshing" @click="emit('refresh-groups')">
        {{ isGroupsRefreshing ? '同步中…' : '刷新知识库' }}
      </button>
    </header>

    <div class="qa-prompt-panel__fields">
      <section class="qa-prompt-panel__scope">
        <label class="qa-prompt-panel__scope-field">
          <span>知识库空间</span>
          <select class="qa-prompt-panel__scope-select" :value="currentGroupId ?? ''" :disabled="!hasGroups || isGroupsRefreshing" @change="handleGroupChange">
            <option value="" disabled>{{ hasGroups ? '请选择问答范围' : '当前没有可用知识库' }}</option>
            <optgroup v-if="ownedGroups.length > 0" label="我拥有的知识库">
              <option v-for="group in ownedGroups" :key="`qa-owned-${group.groupId}`" :value="group.groupId">
                {{ group.groupName }} · 所有者
              </option>
            </optgroup>
            <optgroup v-if="joinedGroups.length > 0" label="我加入的知识库">
              <option v-for="group in joinedGroups" :key="`qa-joined-${group.groupId}`" :value="group.groupId">
                {{ group.groupName }} · 成员
              </option>
            </optgroup>
          </select>
        </label>
        <p class="qa-prompt-panel__scope-hint">
          {{ currentGroup ? '仅检索所选知识库中的文档，不会跨组回答。' : `共有 ${selectableGroups} 个可选知识库，请先选择范围。` }}
        </p>
        <RouterLink v-if="!hasGroups && !isGroupsRefreshing" class="qa-prompt-panel__group-link" to="/groups">创建或加入知识库 →</RouterLink>
      </section>

      <div class="qa-prompt-panel__question">
        <label class="qa-prompt-panel__composer">
          <span>你的问题</span>
          <textarea
            :value="question"
            class="qa-question-box"
            rows="3"
            maxlength="2000"
            placeholder="例如：文档中有哪些部署步骤？分别出自哪些文件？"
            @input="emit('update:question', ($event.target as HTMLTextAreaElement).value)"
          />
        </label>
        <div class="qa-prompt-panel__footer">
          <p><span>{{ questionLength }}/2000</span> · 问题越具体，越容易找到相关证据</p>
          <button class="primary-button" type="button" :disabled="isSubmitting || !canSubmit" @click="emit('submit')">
            {{ isSubmitting ? '检索中…' : '提问' }}
          </button>
        </div>
      </div>
    </div>
    <p v-if="groupError" class="feedback feedback--error" role="alert">{{ groupError }}</p>
  </article>
</template>
