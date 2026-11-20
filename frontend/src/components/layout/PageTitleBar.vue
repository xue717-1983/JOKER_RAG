<script setup lang="ts">
withDefaults(defineProps<{ title: string; description?: string }>(), { description: '' })
</script>

<template>
  <header class="page-title-bar">
    <div class="page-title-bar__copy">
      <h1>{{ title }}</h1>
      <p v-if="description" :title="description">{{ description }}</p>
    </div>
    <div v-if="$slots.actions" class="page-title-bar__actions">
      <slot name="actions" />
    </div>
  </header>
</template>

<style scoped>
.page-title-bar { display: flex; align-items: center; justify-content: space-between; min-width: 0; min-height: 2rem; gap: 0.75rem; padding: 0.2rem; }
.page-title-bar__copy { display: flex; align-items: baseline; min-width: 0; gap: 0.85rem; }
.page-title-bar h1 { flex: none; margin: 0; color: var(--wb-color-text); font-size: 1.35rem; line-height: 1.5; font-weight: 600; white-space: nowrap; }
.page-title-bar p { min-width: 0; margin: 0; color: #6b8196; font-size: 0.8rem; line-height: 1.5; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.page-title-bar__actions { display: flex; align-items: center; flex: none; gap: 0.5rem; }
.page-title-bar__actions :deep(button) { min-height: 2rem; padding: 0.35rem 0.75rem; font-size: 0.8rem; }
.page-title-bar__actions :deep(.page-title-meta) { display: flex; gap: 0.85rem; flex-wrap: wrap; align-items: center; }
.page-title-bar__actions :deep(.page-title-meta__item) { display: flex; align-items: baseline; gap: 0.4rem; font-size: 0.75rem; color: #6b8196; }
.page-title-bar__actions :deep(.page-title-meta__item strong) { color: #31546a; font-weight: 600; max-width: 10rem; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
@media (max-width: 700px) {
  .page-title-bar { padding: 0.1rem; gap: 0.5rem; flex-wrap: wrap; }
  .page-title-bar h1 { font-size: 1.15rem; }
  .page-title-bar p { display: none; }
  .page-title-bar__actions :deep(.page-title-meta) { gap: 0.4rem 0.7rem; }
  .page-title-bar__actions :deep(.page-title-meta__item) { font-size: 0.7rem; }
}
@media (max-height: 700px) { .page-title-bar { padding-block: 0; } }
</style>
