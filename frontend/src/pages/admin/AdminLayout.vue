<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink, RouterView, useRoute } from 'vue-router'
import PageTitleBar from '../../components/layout/PageTitleBar.vue'
import WorkbenchShell from '../../components/layout/WorkbenchShell.vue'
import WorkbenchSidebar from '../../components/layout/WorkbenchSidebar.vue'
import { useAuthStore } from '../../stores/auth'
import '../../assets/page-shell.css'
import '../../assets/admin-page.css'

const authStore = useAuthStore()
const route = useRoute()

const currentUserName = computed(() => authStore.currentUser?.displayName ?? '系统管理员')
const pageDescription = computed(() =>
  route.path === '/admin/overview'
    ? '账号概览 · 常用管理入口'
    : route.path === '/admin/model-governance'
      ? '平台模型 · 用户授权 · 场景路由'
      : route.path.startsWith('/admin/users/')
        ? '账号信息 · 状态与安全管理'
        : '系统账号 · 角色与状态管理',
)
const activeSectionLabel = computed(() =>
  route.path === '/admin/overview'
    ? '后台首页'
    : route.path === '/admin/model-governance'
      ? '模型治理'
    : route.path.startsWith('/admin/users/') && route.path !== '/admin/users'
      ? '用户详情'
      : '用户管理',
)
</script>

<template>
  <WorkbenchShell class="admin-workbench" compact>
    <template #sidebar>
      <WorkbenchSidebar />
    </template>

    <template #main>
      <main class="admin-layout">
        <PageTitleBar :title="activeSectionLabel" :description="pageDescription">
          <template #actions>
            <div class="page-title-meta admin-title-meta">
              <div class="page-title-meta__item"><span>管理员</span><strong>{{ currentUserName }}</strong></div>
            </div>
            <RouterLink class="admin-workbench__security ghost-button" to="/account/security">账号安全</RouterLink>
          </template>
        </PageTitleBar>

        <RouterView />
      </main>
    </template>
  </WorkbenchShell>
</template>
