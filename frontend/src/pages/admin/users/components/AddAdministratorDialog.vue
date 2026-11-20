<script setup lang="ts">
import { onBeforeUnmount, reactive, ref } from 'vue'
import { createAdministrator, type AdminUserItem } from '../../../../api/admin-user'
import { extractApiError } from '../../../../api/http'

const emit = defineEmits<{ created: [user: AdminUserItem] }>()
const dialog = ref<HTMLDialogElement | null>(null)
const isSubmitting = ref(false)
const errorMessage = ref('')
const form = reactive(emptyForm())
let previousOverflow: string | null = null

function emptyForm() {
  return { username: '', email: '', displayName: '', initialPassword: '', confirmPassword: '', mustChangePassword: true }
}

function restoreScroll() {
  if (previousOverflow !== null) {
    document.body.style.overflow = previousOverflow
    previousOverflow = null
  }
}

function show() {
  if (!dialog.value || dialog.value.open) return
  Object.assign(form, emptyForm())
  errorMessage.value = ''
  previousOverflow = document.body.style.overflow
  document.body.style.overflow = 'hidden'
  dialog.value.showModal()
}

function close() {
  if (isSubmitting.value) return
  dialog.value?.close()
}

function handleClosed() {
  Object.assign(form, emptyForm())
  errorMessage.value = ''
  restoreScroll()
}

function handleCancel(event: Event) {
  if (isSubmitting.value) event.preventDefault()
}

async function submit() {
  if (isSubmitting.value) return
  errorMessage.value = ''
  if (!form.username.trim() || !form.email.trim() || !form.displayName.trim() || !form.initialPassword) {
    errorMessage.value = '请填写完整的管理员信息'
    return
  }
  if (form.initialPassword.length < 8 || !/\p{L}/u.test(form.initialPassword) || !/\p{Nd}/u.test(form.initialPassword)) {
    errorMessage.value = '初始密码至少 8 位，且同时包含字母和数字'
    return
  }
  if (new TextEncoder().encode(form.initialPassword).length > 72) {
    errorMessage.value = '初始密码不能超过 72 字节，请缩短密码'
    return
  }
  if (form.initialPassword !== form.confirmPassword) {
    errorMessage.value = '两次输入的密码不一致'
    return
  }
  isSubmitting.value = true
  try {
    const user = await createAdministrator({
      username: form.username.trim(), email: form.email.trim(), displayName: form.displayName.trim(),
      initialPassword: form.initialPassword, mustChangePassword: form.mustChangePassword,
    })
    dialog.value?.close()
    emit('created', user)
  } catch (error) {
    errorMessage.value = extractApiError(error, '添加管理员失败，请稍后重试')
  } finally {
    isSubmitting.value = false
  }
}

onBeforeUnmount(() => {
  dialog.value?.close()
  restoreScroll()
})
defineExpose({ show })
</script>

<template>
  <dialog ref="dialog" class="add-admin-dialog" aria-labelledby="add-admin-title" aria-describedby="add-admin-description" @cancel="handleCancel" @close="handleClosed">
    <header class="add-admin-dialog__header">
      <div>
        <p class="add-admin-dialog__eyebrow">账号管理</p>
        <h2 id="add-admin-title">添加管理员</h2>
        <p id="add-admin-description">创建拥有用户管理和模型治理权限的管理员账号。</p>
      </div>
      <button class="add-admin-dialog__close" type="button" aria-label="关闭添加管理员窗口" :disabled="isSubmitting" @click="close">
        <svg viewBox="0 0 24 24" fill="none" aria-hidden="true"><path d="m6 6 12 12M18 6 6 18" /></svg>
      </button>
    </header>

    <form class="add-admin-form" :aria-busy="isSubmitting" @submit.prevent="submit">
      <fieldset :disabled="isSubmitting">
        <div class="add-admin-form__grid">
          <label>
            <span>用户名</span>
            <input v-model="form.username" name="admin-username" type="text" autocomplete="off" autocapitalize="none" :spellcheck="false" maxlength="64" placeholder="例如：admin2" required autofocus />
          </label>
          <label>
            <span>显示名称</span>
            <input v-model="form.displayName" name="admin-display-name" type="text" autocomplete="off" maxlength="128" placeholder="例如：运营管理员" required />
          </label>
          <label class="add-admin-form__wide">
            <span>邮箱</span>
            <input v-model="form.email" name="admin-email" type="email" autocomplete="off" maxlength="128" placeholder="admin2@example.com" required />
          </label>
          <label>
            <span>初始密码</span>
            <input v-model="form.initialPassword" name="admin-password" type="password" autocomplete="new-password" maxlength="128" placeholder="至少 8 位，包含字母和数字" required aria-describedby="add-admin-password-help" />
          </label>
          <label>
            <span>确认密码</span>
            <input v-model="form.confirmPassword" name="admin-password-confirm" type="password" autocomplete="new-password" maxlength="128" placeholder="再次输入初始密码" required />
          </label>
        </div>
        <p id="add-admin-password-help" class="add-admin-form__hint">用户名和邮箱需唯一；请将初始密码告知新管理员。</p>
        <div class="add-admin-form__role"><span>系统角色</span><strong>管理员 · ADMIN</strong></div>
        <label class="add-admin-form__checkbox">
          <input v-model="form.mustChangePassword" name="must-change-password" type="checkbox" />
          <span>首次登录时要求修改密码</span>
        </label>
      </fieldset>
      <p v-if="errorMessage" class="add-admin-form__error" role="alert">{{ errorMessage }}</p>
      <footer class="add-admin-form__footer">
        <button class="add-admin-button add-admin-button--cancel" type="button" :disabled="isSubmitting" @click="close">取消</button>
        <button class="add-admin-button add-admin-button--submit" type="submit" :disabled="isSubmitting">{{ isSubmitting ? '正在添加…' : '确认添加' }}</button>
      </footer>
    </form>
  </dialog>
</template>

<style scoped>
.add-admin-dialog {
  width: min(36rem, calc(100% - 2rem));
  max-height: calc(100dvh - 2rem);
  margin: auto;
  padding: 1.35rem;
  overflow-y: auto;
  overscroll-behavior: contain;
  color: #17354b;
  border: 1px solid #dce6ee;
  border-radius: 0.9rem;
  background: #fff;
  box-shadow: 0 24px 64px rgba(16, 38, 62, 0.2);
}
.add-admin-dialog::backdrop { background: rgba(16, 32, 51, 0.35); backdrop-filter: blur(3px); }
.add-admin-dialog__header { display: flex; justify-content: space-between; align-items: flex-start; gap: 1rem; margin-bottom: 1.3rem; }
.add-admin-dialog__header > div { min-width: 0; }
.add-admin-dialog__eyebrow { margin: 0 0 0.3rem; color: #74899e; font-size: 0.72rem; }
.add-admin-dialog__header h2 { margin: 0; font-size: 1.2rem; font-weight: 600; line-height: 1.5; }
.add-admin-dialog__header #add-admin-description { margin: 0.4rem 0 0; color: #6c8193; font-size: 0.82rem; line-height: 1.6; }
.add-admin-dialog__close { display: grid; place-items: center; flex: 0 0 2rem; height: 2rem; padding: 0; border: 0; border-radius: 0.5rem; color: #6c8193; background: #f3f7fa; }
.add-admin-dialog__close svg { width: 1rem; height: 1rem; stroke: currentColor; stroke-width: 1.6; stroke-linecap: round; }
.add-admin-form { display: grid; gap: 1rem; }
.add-admin-form fieldset { display: grid; min-width: 0; gap: 0.85rem; padding: 0; margin: 0; border: 0; }
.add-admin-form__grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 0.9rem; }
.add-admin-form__grid label { display: grid; min-width: 0; gap: 0.4rem; }
.add-admin-form__grid label > span { color: #36566c; font-size: 0.8rem; font-weight: 600; }
.add-admin-form__wide { grid-column: 1 / -1; }
.add-admin-form__grid input { width: 100%; min-width: 0; min-height: 2.7rem; padding: 0.6rem 0.75rem; border: 1px solid #d8e2eb; border-radius: 0.65rem; color: #17354b; background: #fbfcfd; font-size: 0.85rem; }
.add-admin-form__grid input::placeholder { color: #95a5b3; font-size: 0.8rem; }
.add-admin-form__grid input:focus { outline: none; border-color: #7799ad; box-shadow: 0 0 0 3px rgba(67, 116, 145, 0.12); }
.add-admin-form__hint { margin: 0; color: #74899e; font-size: 0.75rem; line-height: 1.6; }
.add-admin-form__role { display: flex; flex-wrap: wrap; gap: 0.5rem; align-items: center; justify-content: space-between; padding: 0.65rem 0.8rem; border: 1px solid #e4edf4; border-radius: 0.65rem; background: #f3f7fa; font-size: 0.8rem; }
.add-admin-form__role > span { color: #6c8193; }
.add-admin-form__role strong { color: #315a78; font-size: 0.78rem; font-weight: 600; }
.add-admin-form__checkbox { display: flex; align-items: center; gap: 0.5rem; min-height: 1.75rem; color: #46657a; font-size: 0.82rem; cursor: pointer; }
.add-admin-form__checkbox input { width: 1rem; height: 1rem; margin: 0; flex-shrink: 0; accent-color: #315a78; }
.add-admin-form__error { margin: 0; padding: 0.65rem 0.75rem; border-radius: 0.65rem; color: #98433e; background: #fff0ed; font-size: 0.82rem; line-height: 1.6; overflow-wrap: anywhere; }
.add-admin-form__footer { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: 0.5rem; padding-top: 1rem; border-top: 1px solid #e7edf3; }
.add-admin-button { min-height: 2.5rem; padding: 0.5rem 1rem; border: 1px solid #d8e2eb; border-radius: 0.65rem; font-size: 0.82rem; font-weight: 600; }
.add-admin-button--cancel { color: #46657a; background: #fff; }
.add-admin-button--submit { border-color: transparent; color: #fff; background: linear-gradient(135deg, #315a78, #477d9d); }
.add-admin-dialog button:hover:not(:disabled) { filter: brightness(0.97); }
.add-admin-dialog button:focus-visible, .add-admin-form__checkbox input:focus-visible { outline: 2px solid #477d9d; outline-offset: 3px; }
.add-admin-dialog :disabled { cursor: not-allowed; opacity: 0.65; }
@media (max-width: 520px) {
  .add-admin-dialog { padding: 1rem; }
  .add-admin-form__grid { grid-template-columns: minmax(0, 1fr); gap: 0.75rem; }
  .add-admin-form__footer > button { flex: 1; }
}
</style>
