<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { extractApiError } from '../../api/http'
import '../../assets/signin-page.css'
import { useAuthStore } from '../../stores/auth'

const authStore = useAuthStore()
const router = useRouter()
const route = useRoute()

const form = reactive({
  loginId: '',
  password: '',
})

const showPassword = ref(false)
const pageError = ref('')
const pageNotice = ref('')
const isBootstrapping = ref(false)

onMounted(() => {
  pageNotice.value = route.query.registered === '1' ? '注册成功，请使用新账号登录。' : ''
  void redirectAuthenticatedUser()
})

async function redirectAuthenticatedUser() {
  isBootstrapping.value = true
  try {
    const currentUser = await authStore.bootstrap()
    if (currentUser !== null) {
      await router.replace(authStore.resolveLandingPath(readRedirectQuery()))
    }
  } finally {
    isBootstrapping.value = false
  }
}

async function handleSubmit() {
  if (authStore.isAuthenticating || isBootstrapping.value) return

  pageError.value = ''

  if (form.loginId.trim().length === 0 || form.password.length === 0) {
    pageError.value = '请输入账号和密码'
    return
  }

  try {
    await authStore.login({
      loginId: form.loginId,
      password: form.password,
    })
    await router.replace(authStore.resolveLandingPath(readRedirectQuery()))
  } catch (error) {
    pageError.value = extractApiError(error, '登录失败，请检查账号或密码')
  }
}

function readRedirectQuery(): string | null {
  const redirect = route.query.redirect
  return Array.isArray(redirect) ? (redirect[0] ?? null) : (redirect ?? null)
}
</script>

<template>
  <main class="signin-page">
    <div class="signin-page__backdrop" aria-hidden="true"></div>
    <div class="signin-page__content">
      <div class="signin-scene" aria-hidden="true">
        <span class="signin-geometry signin-geometry--outline"></span>
        <span class="signin-geometry signin-geometry--primary"></span>
        <span class="signin-geometry signin-geometry--secondary"></span>
        <span class="signin-scene__axis signin-scene__axis--top"></span>
        <span class="signin-scene__axis signin-scene__axis--bottom"></span>
      </div>
      <div class="signin-brand" aria-label="JOKER RAG 知识协作平台">
        <span class="signin-brand__mark" aria-hidden="true">
          <svg viewBox="0 0 24 24" fill="none">
            <path d="M4 5.5c3.3-.9 5.9-.4 8 1.3 2.1-1.7 4.7-2.2 8-1.3v13c-3.3-.9-5.9-.4-8 1.3-2.1-1.7-4.7-2.2-8-1.3v-13Z" />
            <path d="M12 6.8v13M7 9.5c.8 0 1.4.2 2 .5M15 10c.6-.3 1.2-.5 2-.5" />
          </svg>
        </span>
        <span class="signin-brand__name">JOKER RAG</span>
        <span class="signin-brand__divider" aria-hidden="true"></span>
        <span class="signin-brand__caption">知识协作平台</span>
      </div>

      <section class="signin-card" aria-labelledby="login-title">
        <header class="signin-card__header">
          <h1 id="login-title">登录你的账号</h1>
          <p>欢迎回来，继续你的知识工作。</p>
        </header>

        <p v-if="pageNotice" class="signin-message signin-message--success" role="status">
          {{ pageNotice }}
        </p>

        <form class="signin-form" :aria-busy="authStore.isAuthenticating || isBootstrapping" @submit.prevent="handleSubmit">
          <div class="signin-field">
            <label for="login-account">账号</label>
            <div class="signin-input">
              <svg viewBox="0 0 24 24" fill="none" aria-hidden="true">
                <circle cx="12" cy="8" r="3.5" />
                <path d="M5 20v-2a7 7 0 0 1 14 0v2" />
              </svg>
              <input
                id="login-account"
                v-model="form.loginId"
                name="username"
                type="text"
                autocomplete="username"
                autocapitalize="none"
                :spellcheck="false"
                maxlength="100"
                placeholder="用户名或邮箱"
                :disabled="authStore.isAuthenticating || isBootstrapping"
              />
            </div>
          </div>

          <div class="signin-field">
            <label for="login-password">密码</label>
            <div class="signin-input">
              <svg viewBox="0 0 24 24" fill="none" aria-hidden="true">
                <rect x="5" y="10" width="14" height="11" rx="2" />
                <path d="M8 10V7a4 4 0 0 1 8 0v3M12 14v3" />
              </svg>
              <input
                id="login-password"
                v-model="form.password"
                name="password"
                :type="showPassword ? 'text' : 'password'"
                autocomplete="current-password"
                maxlength="128"
                placeholder="请输入密码"
                :disabled="authStore.isAuthenticating || isBootstrapping"
              />
              <button
                class="signin-password-toggle"
                type="button"
                :aria-label="showPassword ? '隐藏密码' : '显示密码'"
                :aria-pressed="showPassword"
                aria-controls="login-password"
                :disabled="authStore.isAuthenticating || isBootstrapping"
                @click="showPassword = !showPassword"
              >
                <svg viewBox="0 0 24 24" fill="none" aria-hidden="true">
                  <path d="M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7-10-7-10-7Z" />
                  <circle cx="12" cy="12" r="3" />
                  <path v-if="showPassword" d="m3 3 18 18" />
                </svg>
              </button>
            </div>
          </div>

          <p v-if="pageError" class="signin-message signin-message--error" role="alert">
            {{ pageError }}
          </p>

          <button
            class="signin-submit"
            type="submit"
            :disabled="authStore.isAuthenticating || isBootstrapping"
          >
            <span v-if="authStore.isAuthenticating || isBootstrapping" class="signin-submit__spinner" aria-hidden="true"></span>
            <span>{{ authStore.isAuthenticating ? '登录中…' : isBootstrapping ? '正在检查登录状态…' : '登录' }}</span>
            <svg v-if="!authStore.isAuthenticating && !isBootstrapping" viewBox="0 0 24 24" fill="none" aria-hidden="true">
              <path d="M5 12h14m-6-6 6 6-6 6" />
            </svg>
          </button>
        </form>

        <footer class="signin-card__footer">
          <span>还没有账号？</span>
          <RouterLink to="/register">创建账号</RouterLink>
        </footer>
      </section>
      <p class="signin-page__caption">连接知识，专注协作</p>
    </div>
  </main>
</template>
