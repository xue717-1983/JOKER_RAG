<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import AccountPasswordForm from '../../components/AccountPasswordForm.vue'
import AuthSplitShell from '../../components/auth/AuthSplitShell.vue'
import SessionLogoutButton from '../../components/SessionLogoutButton.vue'
import { useAuthStore } from '../../stores/auth'
import '../../assets/page-shell.css'
import '../../assets/account-security-page.css'

const authStore = useAuthStore()
const router = useRouter()
const currentUser = computed(() => authStore.currentUser)
const mustChangePassword = computed(() => currentUser.value?.mustChangePassword === true)
const returnPath = computed(() => authStore.resolveLandingPath())

onMounted(async () => {
  if (await authStore.bootstrap() === null) await router.replace('/login?redirect=/account/security')
})

async function handlePasswordChanged(payload: { wasMandatory: boolean }) {
  if (payload.wasMandatory) await router.replace(authStore.resolveLandingPath())
}
</script>

<template>
  <AuthSplitShell
    class="account-security-page"
    eyebrow="账号安全"
    :title="mustChangePassword ? '完成首次密码设置' : '更新登录密码'"
    :description="mustChangePassword
      ? '首次登录需要先设置新密码。完成后，系统会按你的账号角色进入对应工作区。'
      : '定期更新密码，并避免复用与当前密码相近的口令。'"
  >
    <template #brand>
      <div class="security-brand-stack">
        <article class="security-brand-point">
          <strong>首次登录保护</strong>
          <span>首次登录仍需完成密码设置，避免默认口令直接进入工作区。</span>
        </article>
        <article class="security-brand-point">
          <strong>账号权限保持不变</strong>
          <span>密码更新只影响登录凭据，不会更改当前账号角色和权限。</span>
        </article>
        <div v-if="currentUser" class="security-brand-summary">
          <span>当前账号</span>
          <strong>{{ currentUser.displayName }}</strong>
          <small>{{ currentUser.userCode }} · {{ currentUser.systemRole }}</small>
        </div>
      </div>
    </template>

    <template #actions>
      <div class="security-shell-actions">
        <RouterLink v-if="!mustChangePassword" class="security-shell-back" :to="returnPath">返回工作台</RouterLink>
        <SessionLogoutButton class="security-shell-logout" />
      </div>
    </template>

    <AccountPasswordForm show-user-summary @completed="handlePasswordChanged" />
  </AuthSplitShell>
</template>
