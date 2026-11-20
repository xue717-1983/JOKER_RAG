<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import {
  createPlatformConnection,
  deletePlatformConnection,
  fetchAdminModelUsage,
  fetchPlatformConnectionModels,
  fetchPlatformConnections,
  fetchPlatformGrants,
  fetchScenarioRoute,
  bindScenarioRoute,
  mergePlatformManualModels,
  refreshPlatformConnectionModels,
  replacePlatformGrants,
  setPlatformModelEnabled,
  testPlatformConnection,
  testPlatformModel,
  updatePlatformConnection,
  updatePlatformConnectionStatus,
  type AdminUsageFilter,
} from '../../api/admin-model-governance'
import { extractApiError } from '../../api/http'
import type { ModelCatalogItem, ModelConnection, ModelConnectionCommand, ModelProviderType, ModelUsageReport } from '../../types/model-platform'

interface ConnectionForm {
  providerType: ModelProviderType
  name: string
  baseUrl: string
  apiKey: string
  optionsText: string
  maxConcurrency: string
}

type GovernanceTab = 'connections' | 'access' | 'usage'
const activeTab = ref<GovernanceTab>('connections')
const governanceTabs: Array<{ key: GovernanceTab; label: string }> = [
  { key: 'connections', label: '连接与模型' },
  { key: 'access', label: '授权与路由' },
  { key: 'usage', label: '调用用量' },
]
const isConnectionComposerOpen = ref(false)
const isAdvancedOpen = ref(false)
const hasLoadedConnections = ref(false)
const connectionComposer = ref<HTMLFormElement | null>(null)

function navigateTab(event: KeyboardEvent, index: number) {
  const nextIndex = event.key === 'ArrowRight' ? (index + 1) % governanceTabs.length
    : event.key === 'ArrowLeft' ? (index + governanceTabs.length - 1) % governanceTabs.length
      : event.key === 'Home' ? 0 : event.key === 'End' ? governanceTabs.length - 1 : null
  if (nextIndex === null) return
  event.preventDefault()
  const target = governanceTabs[nextIndex]
  if (!target) return
  activeTab.value = target.key
  void nextTick(() => document.getElementById(`governance-tab-${target.key}`)?.focus())
}

async function openConnectionComposer() {
  resetConnectionForm()
  isConnectionComposerOpen.value = true
  activeTab.value = 'connections'
  await nextTick()
  connectionComposer.value?.querySelector('select')?.focus()
}

const scenarios = ['ASSISTANT_CHAT', 'QA_ANSWER', 'QUERY_PLANNING', 'SESSION_SUMMARY', 'RUNTIME_MEMORY_EXTRACTION']
const connections = ref<ModelConnection[]>([])
const modelsByConnectionId = ref<Record<number, ModelCatalogItem[]>>({})
const expandedModels = ref<Record<number, boolean>>({})
const manualModels = ref<Record<number, string>>({})
const activeModelActionKey = ref('')
const isLoadingConnections = ref(false)
const isSavingConnection = ref(false)
const activeConnectionId = ref<number | null>(null)
const editingConnectionId = ref<number | null>(null)
const pageError = ref('')
const pageFeedback = ref('')
const form = reactive<ConnectionForm>(emptyConnectionForm())

const grantConnectionId = ref<number | null>(null)
const grantAllBusinessUsers = ref(true)
const grantUserIdsText = ref('')
const isSavingGrants = ref(false)
const isLoadingGrants = ref(false)
const routeScenario = ref(scenarios[0])
const routeConnectionId = ref<number | null>(null)
const routeModelId = ref<number | null>(null)
const routeSummary = ref('')
const isLoadingRoute = ref(false)
const isSavingRoute = ref(false)
const usageFilter = reactive({
  userId: '', providerType: '', modelName: '', scenario: '', logicalStatus: '', transportStatus: '', startedAt: '', endedAt: '',
})
const usageReport = ref<ModelUsageReport | null>(null)
const isLoadingUsage = ref(false)
const isEditing = computed(() => editingConnectionId.value !== null)
const selectedGrantConnection = computed(() => connections.value.find((item) => item.id === grantConnectionId.value) ?? null)
const routeCandidates = computed(() => connections.value.flatMap((connection) =>
  (modelsByConnectionId.value[connection.id] ?? [])
    .filter((model) => model.testStatus === 'PASSED' && model.enabled)
    .map((model) => ({ connection, model })),
))
const selectedRouteModels = computed(() => routeConnectionId.value === null
  ? []
  : routeCandidates.value.filter((candidate) => candidate.connection.id === routeConnectionId.value))

onMounted(() => { void loadConnections() })
watch(grantConnectionId, () => { void loadGrants() })

function emptyConnectionForm(): ConnectionForm {
  return { providerType: 'DASHSCOPE', name: '', baseUrl: '', apiKey: '', optionsText: '{}', maxConcurrency: '' }
}

function resetConnectionForm() {
  Object.assign(form, emptyConnectionForm())
  editingConnectionId.value = null
  isConnectionComposerOpen.value = false
  isAdvancedOpen.value = false
}

function beginEdit(connection: ModelConnection) {
  activeTab.value = 'connections'
  isConnectionComposerOpen.value = true
  isAdvancedOpen.value = Object.keys(connection.options ?? {}).length > 0
  editingConnectionId.value = connection.id
  Object.assign(form, {
    providerType: connection.providerType,
    name: connection.name,
    baseUrl: connection.baseUrl ?? '',
    apiKey: '',
    optionsText: JSON.stringify(connection.options ?? {}, null, 2),
    maxConcurrency: connection.maxConcurrency?.toString() ?? '',
  })
  pageError.value = ''
  pageFeedback.value = ''
  void nextTick(() => connectionComposer.value?.querySelector('input')?.focus())
}

function buildConnectionCommand(): ModelConnectionCommand | null {
  let options: Record<string, unknown>
  try {
    const parsed: unknown = JSON.parse(form.optionsText || '{}')
    if (parsed === null || Array.isArray(parsed) || typeof parsed !== 'object') throw new Error()
    options = parsed as Record<string, unknown>
  } catch {
    isAdvancedOpen.value = true
    pageError.value = '扩展选项必须是 JSON 对象。'
    return null
  }
  const maxConcurrency = form.maxConcurrency.trim() === '' ? null : Number(form.maxConcurrency)
  if (maxConcurrency !== null && (!Number.isInteger(maxConcurrency) || maxConcurrency <= 0)) {
    pageError.value = '连接并发上限必须是正整数。'
    return null
  }
  return { providerType: form.providerType, name: form.name.trim(), baseUrl: form.baseUrl.trim() || null, apiKey: form.apiKey || null, options, maxConcurrency }
}

async function loadConnections() {
  isLoadingConnections.value = true
  pageError.value = ''
  try {
    const loadedConnections = await fetchPlatformConnections()
    const catalogs = await Promise.all(loadedConnections.map(async (connection) => [
      connection.id,
      await fetchPlatformConnectionModels(connection.id),
    ] as const))
    if (!hasLoadedConnections.value && loadedConnections.length === 0) isConnectionComposerOpen.value = true
    hasLoadedConnections.value = true
    connections.value = loadedConnections
    modelsByConnectionId.value = Object.fromEntries(catalogs)
  } catch (error) {
    pageError.value = extractApiError(error, '加载平台模型连接失败')
  } finally {
    isLoadingConnections.value = false
  }
}

async function saveConnection() {
  const command = buildConnectionCommand()
  if (command === null) return
  isSavingConnection.value = true
  pageError.value = ''
  pageFeedback.value = ''
  try {
    await (editingConnectionId.value === null
      ? createPlatformConnection(command)
      : updatePlatformConnection(editingConnectionId.value, command))
    form.apiKey = ''
    resetConnectionForm()
    pageFeedback.value = '平台连接已保存；修改关键配置后需要重新测试。'
    await loadConnections()
  } catch (error) {
    pageError.value = extractApiError(error, '保存平台模型连接失败')
  } finally {
    isSavingConnection.value = false
  }
}

async function runConnectionAction(connection: ModelConnection, action: () => Promise<void>, fallbackMessage: string) {
  activeConnectionId.value = connection.id
  pageError.value = ''
  pageFeedback.value = ''
  try {
    await action()
    await loadConnections()
  } catch (error) {
    pageError.value = extractApiError(error, fallbackMessage)
  } finally {
    activeConnectionId.value = null
  }
}

async function changeConnectionStatus(connection: ModelConnection) {
  const target = connection.status === 'DISABLED' ? 'UNVERIFIED' : 'DISABLED'
  const label = target === 'DISABLED' ? '停用' : '重新启用'
  if (!window.confirm(`确认${label}平台连接「${connection.name}」吗？`)) return
  await runConnectionAction(connection, async () => {
    await updatePlatformConnectionStatus(connection.id, target)
    pageFeedback.value = target === 'DISABLED' ? '连接已停用。' : '连接已重新启用，需要再次测试后才能投入使用。'
  }, `${label}平台连接失败`)
}

async function testConnection(connection: ModelConnection) {
  await runConnectionAction(connection, async () => {
    const result = await testPlatformConnection(connection.id)
    pageFeedback.value = result.errorCode
      ? `连接测试状态：${result.status}（${result.errorCode}）`
      : `连接测试状态：${result.status}。若服务商支持发现，会写入模型目录。`
    expandedModels.value[connection.id] = true
  }, '测试平台连接失败')
}

async function refreshModels(connection: ModelConnection) {
  await runConnectionAction(connection, async () => {
    const result = await refreshPlatformConnectionModels(connection.id)
    expandedModels.value[connection.id] = true
    if (result.success) {
      pageFeedback.value = `已获取当前 API Key 可用的 ${result.discoveredCount} 个模型。`
    } else {
      pageError.value = result.errorCode ? `刷新模型失败：${result.errorCode}` : '刷新模型失败。'
    }
  }, '刷新平台模型列表失败')
}

async function addManualModels(connection: ModelConnection) {
  const values = (manualModels.value[connection.id] ?? '')
    .split(/[\n,]/)
    .map((value) => value.trim())
    .filter(Boolean)
  if (values.length === 0) {
    pageError.value = '请至少输入一个模型名称。'
    return
  }
  await runConnectionAction(connection, async () => {
    modelsByConnectionId.value[connection.id] = await mergePlatformManualModels(connection.id, values)
    expandedModels.value[connection.id] = true
    manualModels.value[connection.id] = ''
    pageFeedback.value = '模型目录已合并。新模型仍需测试通过后才能启用。'
  }, '合并平台模型目录失败')
}

async function runModelTest(connection: ModelConnection, model: ModelCatalogItem) {
  activeModelActionKey.value = `model-${model.id}`
  pageError.value = ''
  pageFeedback.value = ''
  try {
    const result = await testPlatformModel(connection.id, model.id)
    expandedModels.value[connection.id] = true
    pageFeedback.value = result.status === 'PASSED'
      ? `「${model.modelName}」测试通过，可以启用。`
      : (result.errorCode ? `模型测试：${result.status}（${result.errorCode}）` : `模型测试：${result.status}`)
    await loadConnections()
  } catch (error) {
    pageError.value = extractApiError(error, '测试平台模型失败')
  } finally {
    activeModelActionKey.value = ''
  }
}

async function toggleModelEnabled(connection: ModelConnection, model: ModelCatalogItem) {
  activeModelActionKey.value = `enable-${model.id}`
  pageError.value = ''
  pageFeedback.value = ''
  try {
    await setPlatformModelEnabled(connection.id, model.id, !model.enabled)
    pageFeedback.value = !model.enabled ? `已启用模型「${model.modelName}」。` : `已停用模型「${model.modelName}」。`
    await loadConnections()
  } catch (error) {
    pageError.value = extractApiError(error, '更新模型启用状态失败')
  } finally {
    activeModelActionKey.value = ''
  }
}

function toggleModelPanel(connectionId: number) {
  expandedModels.value[connectionId] = !expandedModels.value[connectionId]
}

async function removeConnection(connection: ModelConnection) {
  if (!window.confirm(`确认删除平台连接「${connection.name}」吗？此操作会使该连接无法继续使用。`)) return
  await runConnectionAction(connection, async () => {
    await deletePlatformConnection(connection.id)
    if (editingConnectionId.value === connection.id) resetConnectionForm()
    pageFeedback.value = '平台连接已删除。'
  }, '删除平台连接失败')
}

function readGrantUserIds(): number[] | null {
  const values = grantUserIdsText.value.split(/[\s,]+/).filter(Boolean).map(Number)
  if (values.some((item) => !Number.isInteger(item) || item <= 0)) {
    pageError.value = '授权用户 ID 必须是正整数，使用逗号或空格分隔。'
    return null
  }
  return [...new Set(values)]
}

async function saveGrants() {
  if (grantConnectionId.value === null) {
    pageError.value = '请选择要替换授权范围的平台连接。'
    return
  }
  const userIds = readGrantUserIds()
  if (userIds === null) return
  if (!grantAllBusinessUsers.value && userIds.length === 0) {
    pageError.value = '关闭全体业务用户授权后，至少需要指定一个用户 ID。'
    return
  }
  if (!window.confirm('确认替换该平台连接的授权范围吗？该操作会覆盖已有授权。')) return
  isSavingGrants.value = true
  pageError.value = ''
  pageFeedback.value = ''
  try {
    const grant = await replacePlatformGrants(grantConnectionId.value, { allBusinessUsers: grantAllBusinessUsers.value, userIds })
    pageFeedback.value = grant.allBusinessUsers ? '授权已替换为全部业务用户。' : `授权已替换为 ${grant.userIds.length} 个指定用户。`
  } catch (error) {
    pageError.value = extractApiError(error, '替换平台连接授权失败')
  } finally {
    isSavingGrants.value = false
  }
}

async function loadGrants() {
  if (grantConnectionId.value === null) {
    grantAllBusinessUsers.value = true
    grantUserIdsText.value = ''
    return
  }
  isLoadingGrants.value = true
  pageError.value = ''
  try {
    const grant = await fetchPlatformGrants(grantConnectionId.value)
    grantAllBusinessUsers.value = grant.allBusinessUsers
    grantUserIdsText.value = grant.userIds.join(', ')
  } catch (error) {
    pageError.value = extractApiError(error, '加载平台连接授权失败')
  } finally {
    isLoadingGrants.value = false
  }
}

async function loadRoute() {
  isLoadingRoute.value = true
  routeSummary.value = ''
  pageError.value = ''
  try {
    const route = await fetchScenarioRoute(routeScenario.value)
    routeSummary.value = `当前路由：连接 #${route.connectionId}，模型 #${route.modelId}，${route.enabled ? '已启用' : '未启用'}。`
    routeConnectionId.value = route.connectionId
    routeModelId.value = routeCandidates.value.some((candidate) => candidate.model.id === route.modelId)
      ? route.modelId
      : null
  } catch (error) {
    routeSummary.value = extractApiError(error, '该场景尚未配置路由')
  } finally {
    isLoadingRoute.value = false
  }
}

function selectRouteConnection() {
  routeModelId.value = null
}

async function saveRoute() {
  if (routeConnectionId.value === null || routeModelId.value === null) {
    pageError.value = '请选择已通过测试且已启用的模型。'
    return
  }
  isSavingRoute.value = true
  pageError.value = ''
  pageFeedback.value = ''
  try {
    const route = await bindScenarioRoute(routeScenario.value, routeConnectionId.value, routeModelId.value)
    routeSummary.value = `当前路由：连接 #${route.connectionId}，模型 #${route.modelId}，${route.enabled ? '已启用' : '未启用'}。`
    pageFeedback.value = '场景路由已保存。'
  } catch (error) {
    pageError.value = extractApiError(error, '绑定场景路由失败')
  } finally {
    isSavingRoute.value = false
  }
}

function buildUsageFilter(): AdminUsageFilter | null {
  const userId = usageFilter.userId.trim() === '' ? undefined : Number(usageFilter.userId)
  if (userId !== undefined && (!Number.isInteger(userId) || userId <= 0)) {
    pageError.value = '用户 ID 必须是正整数。'
    return null
  }
  return Object.fromEntries(Object.entries({
    userId, providerType: usageFilter.providerType, modelName: usageFilter.modelName, scenario: usageFilter.scenario,
    logicalStatus: usageFilter.logicalStatus, transportStatus: usageFilter.transportStatus,
    startedAt: usageFilter.startedAt, endedAt: usageFilter.endedAt,
  }).filter(([, value]) => value !== '' && value !== undefined)) as AdminUsageFilter
}

async function loadUsage() {
  const filter = buildUsageFilter()
  if (filter === null) return
  isLoadingUsage.value = true
  pageError.value = ''
  try {
    usageReport.value = await fetchAdminModelUsage(filter)
  } catch (error) {
    pageError.value = extractApiError(error, '加载全局模型用量失败')
  } finally {
    isLoadingUsage.value = false
  }
}

function modelSourceLabel(value: string) {
  return { DISCOVERED: '已发现', MANUAL: '手工添加' }[value] ?? value
}

function modelTestLabel(value: string) {
  return { PASSED: '测试通过', FAILED: '测试失败', UNKNOWN: '未测试', UNVERIFIED: '未验证', NOT_TESTED: '未测试', PENDING: '待测试' }[value] ?? value
}

</script>

<template>
  <section class="admin-page-section admin-model-governance-page">
    <div class="governance-toolbar">
      <div class="governance-tabs" role="tablist" aria-label="模型治理功能">
        <button
          v-for="(tab, index) in governanceTabs" :id="`governance-tab-${tab.key}`" :key="tab.key"
          type="button" role="tab" :aria-selected="activeTab === tab.key"
          :aria-controls="`governance-panel-${tab.key}`" :tabindex="activeTab === tab.key ? 0 : -1"
          @click="activeTab = tab.key" @keydown="navigateTab($event, index)"
        >
          {{ tab.label }}<span v-if="tab.key === 'connections'" class="governance-tab-count">{{ connections.length }}</span>
        </button>
      </div>
      <div class="admin-actions">
        <button class="ghost-button" type="button" :disabled="isLoadingConnections" @click="void loadConnections()">{{ isLoadingConnections ? '刷新中…' : '刷新连接' }}</button>
        <button v-if="activeTab === 'connections'" class="primary-button" type="button" :disabled="isSavingConnection" @click="openConnectionComposer">新增连接</button>
      </div>
    </div>

    <p v-if="pageFeedback" class="feedback feedback--success" role="status">{{ pageFeedback }}</p>
    <p v-if="pageError" class="feedback feedback--error" role="alert">{{ pageError }}</p>

    <section v-show="activeTab === 'connections'" id="governance-panel-connections" role="tabpanel" aria-labelledby="governance-tab-connections" class="governance-tab-panel">
      <form v-if="isConnectionComposerOpen" ref="connectionComposer" class="admin-panel admin-form governance-connection-form" @submit.prevent="saveConnection">
        <header class="admin-panel__header">
          <div><h2>{{ isEditing ? '编辑平台连接' : '新增平台连接' }}</h2><p class="admin-panel__description">填写连接信息，保存后测试连接并获取可用模型。</p></div>
          <button class="ghost-button" type="button" :disabled="isSavingConnection" @click="resetConnectionForm">取消</button>
        </header>
        <div class="governance-connection-fields">
          <label><span>服务商</span><select v-model="form.providerType"><option value="DASHSCOPE">DASHSCOPE</option><option value="OPENAI">OPENAI</option><option value="GEMINI">GEMINI</option><option value="ANTHROPIC">ANTHROPIC</option></select></label>
          <label><span>连接名称</span><input v-model="form.name" required maxlength="100" autocomplete="off" placeholder="例如：生产主连接" /></label>
          <label><span>连接并发上限</span><input v-model="form.maxConcurrency" inputmode="numeric" placeholder="使用平台默认值" /></label>
          <label class="governance-field--half"><span>Base URL</span><input v-model="form.baseUrl" type="url" autocomplete="off" placeholder="使用服务商默认地址可留空" /></label>
          <label class="governance-field--half"><span>API Key</span><input v-model="form.apiKey" type="password" :required="!isEditing" autocomplete="new-password" placeholder="编辑时留空表示保留原密钥" /></label>
        </div>
        <details class="governance-advanced" :open="isAdvancedOpen" @toggle="isAdvancedOpen = ($event.target as HTMLDetailsElement).open">
          <summary>扩展选项 <span>可选 JSON 参数</span></summary>
          <label><span class="visually-hidden">扩展选项（JSON）</span><textarea v-model="form.optionsText" rows="3" spellcheck="false" /></label>
        </details>
        <footer class="governance-form-footer">
          <small class="admin-form__hint">API Key 只用于提交，编辑时不会回显完整密钥。</small>
          <button class="primary-button" type="submit" :disabled="isSavingConnection">{{ isSavingConnection ? '正在保存' : isEditing ? '保存修改' : '创建连接' }}</button>
        </footer>
      </form>

      <article class="admin-panel governance-connections">
        <header class="admin-panel__header">
          <div><h2>平台连接</h2><p class="admin-panel__description">{{ connections.length }} 个连接 · {{ routeCandidates.length }} 个模型已通过测试并启用</p></div>
          <details class="governance-guide"><summary>配置流程</summary><p>创建连接 → 测试连接 / 获取模型 → 测试并启用模型 → 配置授权与场景路由。</p></details>
        </header>
        <p v-if="isLoadingConnections" class="placeholder-text">正在加载平台连接…</p>
        <div v-else-if="connections.length === 0" class="governance-empty">
          <strong>还没有平台连接</strong>
          <p>先填写连接信息，再添加模型、设置业务用户权限与场景路由。</p>
          <button v-if="!isConnectionComposerOpen" class="ghost-button" type="button" @click="openConnectionComposer">创建第一个连接</button>
        </div>
        <div v-else class="admin-connection-list">
          <article v-for="connection in connections" :key="connection.id" class="admin-connection-card">
            <header class="admin-connection-card__header">
              <div class="admin-user-cell"><strong>{{ connection.name }}</strong><span>{{ connection.providerType }} · {{ connection.maskedApiKey ?? '未返回掩码' }}</span></div>
              <span class="panel__pill">{{ connection.status === 'DISABLED' ? '已停用' : '使用中' }}</span>
            </header>
            <dl class="governance-connection-meta">
              <div><dt>服务地址</dt><dd :title="connection.baseUrl ?? '服务商默认地址'">{{ connection.baseUrl ?? '服务商默认地址' }}</dd></div>
              <div><dt>连接测试</dt><dd>{{ modelTestLabel(connection.connectionTestStatus) }}</dd></div>
              <div><dt>模型目录</dt><dd>{{ (modelsByConnectionId[connection.id] ?? []).length }} 个模型</dd></div>
            </dl>
            <div class="governance-connection-actions">
              <div class="admin-actions">
                <button class="ghost-button" type="button" :disabled="activeConnectionId === connection.id" @click="beginEdit(connection)">编辑</button>
                <button class="ghost-button" type="button" :disabled="activeConnectionId === connection.id" @click="void testConnection(connection)">{{ activeConnectionId === connection.id ? '处理中' : '测试连接' }}</button>
                <button class="ghost-button" type="button" :disabled="activeConnectionId === connection.id" @click="void refreshModels(connection)">获取模型列表</button>
                <button class="ghost-button" type="button" :aria-expanded="expandedModels[connection.id] ?? false" :aria-controls="`admin-model-catalog-${connection.id}`" @click="toggleModelPanel(connection.id)">{{ expandedModels[connection.id] ? '收起模型' : '展开模型' }}</button>
              </div>
              <div class="admin-actions">
                <button class="ghost-button" type="button" :disabled="activeConnectionId === connection.id" @click="void changeConnectionStatus(connection)">{{ connection.status === 'DISABLED' ? '重新启用' : '停用连接' }}</button>
                <button class="ghost-button ghost-button--danger" type="button" :disabled="activeConnectionId === connection.id" @click="void removeConnection(connection)">删除</button>
              </div>
            </div>
            <section v-if="expandedModels[connection.id]" :id="`admin-model-catalog-${connection.id}`" class="admin-model-panel" :aria-label="`${connection.name} 的模型目录`">
              <div class="admin-model-panel__manual">
                <label><span class="visually-hidden">手工模型名称</span><input v-model="manualModels[connection.id]" type="text" placeholder="手工追加模型名，多个用逗号分隔" @keydown.enter.prevent="void addManualModels(connection)" /></label>
                <button class="ghost-button" type="button" :disabled="activeConnectionId === connection.id" @click="void addManualModels(connection)">添加模型</button>
              </div>
              <p v-if="(modelsByConnectionId[connection.id] ?? []).length === 0" class="placeholder-text">暂无模型。可获取模型列表，或手工添加后测试。</p>
              <div v-else class="admin-table-wrap admin-model-catalog" role="region" :aria-label="`${connection.name} 的模型列表，可滚动`" tabindex="0">
                <table><thead><tr><th>模型</th><th>来源</th><th>测试状态</th><th>启用</th><th>操作</th></tr></thead>
                  <tbody><tr v-for="model in modelsByConnectionId[connection.id]" :key="model.id">
                    <td>{{ model.modelName }} <small>#{{ model.id }}</small></td><td>{{ modelSourceLabel(model.sourceType) }}</td><td>{{ modelTestLabel(model.testStatus) }}</td><td>{{ model.enabled ? '已启用' : '未启用' }}</td>
                    <td><div class="admin-actions">
                      <button class="ghost-button" type="button" :disabled="activeModelActionKey === `model-${model.id}`" @click="void runModelTest(connection, model)">{{ activeModelActionKey === `model-${model.id}` ? '测试中' : '测试模型' }}</button>
                      <button class="ghost-button" type="button" :disabled="activeModelActionKey === `enable-${model.id}` || (model.testStatus !== 'PASSED' && !model.enabled)" @click="void toggleModelEnabled(connection, model)">{{ model.enabled ? '停用' : '启用' }}</button>
                    </div></td>
                  </tr></tbody>
                </table>
              </div>
            </section>
          </article>
        </div>
      </article>
    </section>

    <section v-show="activeTab === 'access'" id="governance-panel-access" role="tabpanel" aria-labelledby="governance-tab-access" class="governance-tab-panel">
      <p v-if="!isLoadingConnections && connections.length === 0" class="governance-tab-hint">请先在“连接与模型”中创建连接，再配置授权与路由。</p>
      <form class="admin-panel admin-form governance-grants" @submit.prevent="saveGrants">
        <header class="admin-panel__header"><div><h2>业务用户授权</h2><p class="admin-panel__description">选择连接并设置使用范围，保存会替换该连接的已有授权。</p></div></header>
        <div class="governance-grant-fields">
          <label><span>平台连接</span><select v-model.number="grantConnectionId"><option :value="null" disabled>请选择平台连接</option><option v-for="connection in connections" :key="connection.id" :value="connection.id">{{ connection.name }} · #{{ connection.id }}</option></select></label>
          <div class="governance-grant-scope"><span>使用范围</span><label class="admin-checkbox-field"><input v-model="grantAllBusinessUsers" type="checkbox" /><span>授权所有业务用户</span></label></div>
          <label v-if="!grantAllBusinessUsers" class="governance-field--full"><span>指定用户 ID</span><textarea v-model="grantUserIdsText" rows="2" placeholder="用逗号或空格分隔，例如：101, 102, 103" /></label>
        </div>
        <footer class="governance-form-footer"><small class="admin-form__hint">{{ isLoadingGrants ? '正在读取授权范围…' : selectedGrantConnection ? `当前连接：${selectedGrantConnection.name}` : '请选择一个平台连接' }}</small><button class="primary-button" type="submit" :disabled="grantConnectionId === null || isSavingGrants || isLoadingGrants">{{ isSavingGrants ? '正在保存' : '保存授权范围' }}</button></footer>
      </form>

      <article class="admin-panel admin-form governance-routing">
        <header class="admin-panel__header"><div><h2>场景路由</h2><p class="admin-panel__description">将调用场景绑定到已通过测试且启用的模型。</p></div></header>
        <div class="governance-route-fields">
          <label><span>场景</span><select v-model="routeScenario"><option v-for="scenario in scenarios" :key="scenario" :value="scenario">{{ scenario }}</option></select></label>
          <label><span>平台连接</span><select v-model.number="routeConnectionId" @change="selectRouteConnection"><option :value="null" disabled>请选择含可用模型的连接</option><option v-for="connection in connections.filter((item) => routeCandidates.some((candidate) => candidate.connection.id === item.id))" :key="connection.id" :value="connection.id">{{ connection.name }} · #{{ connection.id }}</option></select></label>
          <label><span>模型</span><select v-model.number="routeModelId" :disabled="routeConnectionId === null"><option :value="null" disabled>请选择模型</option><option v-for="candidate in selectedRouteModels" :key="candidate.model.id" :value="candidate.model.id">{{ candidate.model.modelName }}</option></select></label>
        </div>
        <footer class="governance-form-footer"><span class="admin-form__hint">{{ routeCandidates.length }} 个模型可用于场景路由</span><div class="admin-actions"><button class="ghost-button" type="button" :disabled="isLoadingRoute" @click="void loadRoute()">{{ isLoadingRoute ? '正在查询' : '查询路由' }}</button><button class="primary-button" type="button" :disabled="isSavingRoute || routeModelId === null" @click="void saveRoute()">{{ isSavingRoute ? '正在保存' : '保存路由' }}</button></div></footer>
        <p v-if="routeSummary" class="governance-route-summary" role="status">{{ routeSummary }}</p>
      </article>
    </section>

    <section v-show="activeTab === 'usage'" id="governance-panel-usage" role="tabpanel" aria-labelledby="governance-tab-usage" class="governance-tab-panel">
      <article class="admin-panel admin-model-usage">
        <header class="admin-panel__header"><div><h2>调用用量</h2><p class="admin-panel__description">按用户、模型和场景查询调用次数、Token 与耗时。</p></div><button class="primary-button" type="button" :disabled="isLoadingUsage" @click="void loadUsage()">{{ isLoadingUsage ? '正在汇总' : '查询用量' }}</button></header>
        <div class="admin-usage-filter-grid">
          <label><span>用户 ID</span><input v-model="usageFilter.userId" inputmode="numeric" /></label>
          <label><span>服务商</span><input v-model="usageFilter.providerType" placeholder="例如 OPENAI" /></label>
          <label><span>模型</span><input v-model="usageFilter.modelName" /></label>
          <label><span>场景</span><input v-model="usageFilter.scenario" placeholder="例如 QA_ANSWER" /></label>
        </div>
        <details class="governance-advanced">
          <summary>更多筛选 <span>调用状态与时间范围</span></summary>
          <div class="admin-usage-filter-grid">
            <label><span>逻辑状态</span><input v-model="usageFilter.logicalStatus" placeholder="例如 SUCCEEDED" /></label>
            <label><span>传输状态</span><input v-model="usageFilter.transportStatus" placeholder="例如 TERMINATED" /></label>
            <label><span>开始时间</span><input v-model="usageFilter.startedAt" type="datetime-local" /></label>
            <label><span>结束时间</span><input v-model="usageFilter.endedAt" type="datetime-local" /></label>
          </div>
        </details>
        <p v-if="isLoadingUsage" class="placeholder-text" role="status">正在汇总调用记录…</p>
        <p v-else-if="!usageReport" class="governance-tab-hint">选择筛选条件后点击“查询用量”，查看汇总结果。</p>
      <template v-if="usageReport"><div class="admin-stats"><article><span>调用次数</span><strong>{{ usageReport.invocationCount }}</strong></article><article><span>总 Token</span><strong>{{ usageReport.totalTokens }}</strong></article><article><span>累计耗时</span><strong>{{ usageReport.durationMs }}ms</strong></article></div><p v-if="usageReport.groups.length === 0" class="placeholder-text">当前筛选条件下没有调用记录。</p><div v-else class="admin-table-wrap" role="region" aria-label="模型调用账本，可横向滚动" tabindex="0"><table><thead><tr><th>服务商 / 模型</th><th>场景</th><th>状态</th><th>调用</th><th>Token</th><th>耗时</th></tr></thead><tbody><tr v-for="group in usageReport.groups" :key="[group.providerType, group.modelName, group.scenario, group.logicalStatus, group.transportStatus].join('-')"><td>{{ group.providerType }} / {{ group.modelName }}</td><td>{{ group.scenario }}</td><td>{{ group.logicalStatus }} / {{ group.transportStatus }}</td><td>{{ group.invocationCount }}</td><td>{{ group.totalTokens }}</td><td>{{ group.durationMs }}ms</td></tr></tbody></table></div></template>
      </article>
    </section>
  </section>
</template>

<style scoped>
.visually-hidden { position: absolute; width: 1px; height: 1px; padding: 0; margin: -1px; overflow: hidden; clip: rect(0,0,0,0); white-space: nowrap; border: 0; }
.admin-model-governance-page { display: grid; gap: 1rem; min-width: 0; }
.governance-toolbar { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 0.75rem; }
.governance-tabs { display: inline-flex; flex-wrap: wrap; gap: 0.25rem; padding: 0.3rem; border: 1px solid var(--admin-border); border-radius: 0.75rem; background: rgba(255,255,255,.65); }
.governance-tabs button { display: inline-flex; align-items: center; justify-content: center; gap: 0.5rem; min-height: 2.35rem; padding: 0.45rem 0.85rem; border: 1px solid transparent; border-radius: 0.55rem; color: #5c7289; background: transparent; font-size: 0.84rem; white-space: nowrap; }
.governance-tabs button[aria-selected='true'] { color: #244e6a; border-color: rgba(69,97,121,.18); background: #fff; box-shadow: 0 2px 8px rgba(16,32,51,.04); font-weight: 600; }
.governance-tab-count { min-width: 1.25rem; padding: 0.05rem 0.3rem; border-radius: 0.35rem; background: #eaf1f7; color: #456179; font-size: 0.7rem; }
.governance-tabs button:focus-visible { outline: 2px solid #7c9eb6; outline-offset: 2px; }
.governance-tab-panel { display: grid; gap: 1rem; min-width: 0; }
.governance-connection-fields { display: grid; grid-template-columns: repeat(6,minmax(0,1fr)); gap: 0.75rem 1rem; }
.governance-connection-fields > label { grid-column: span 2; }
.governance-connection-fields > .governance-field--half { grid-column: span 3; }
.governance-form-footer { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 0.75rem; padding-top: 0.25rem; }
.governance-form-footer > button { width: auto; justify-self: end; }
.governance-advanced { min-width: 0; border: 1px solid var(--admin-border); border-radius: 0.65rem; background: #f8fbfd; }
.governance-advanced summary { padding: 0.65rem 0.8rem; cursor: pointer; font-size: 0.8rem; color: #456179; }
.governance-advanced summary span { margin-left: 0.5rem; color: #7b8e9d; font-size: 0.73rem; }
.governance-advanced > label, .governance-advanced > .admin-usage-filter-grid { margin: 0 0.8rem 0.8rem; }
.governance-guide { max-width: 28rem; font-size: 0.78rem; color: #698194; }
.governance-guide summary { cursor: pointer; }
.governance-guide p { margin: 0.5rem 0 0; line-height: 1.7; }
.governance-empty { display: grid; gap: 0.5rem; justify-items: center; text-align: center; padding: 1.25rem; background: #f7fafd; border: 1px dashed var(--admin-border); border-radius: 0.7rem; }
.governance-empty strong { color: #456179; font-size: 0.9rem; }
.governance-empty p, .governance-tab-hint { margin: 0; font-size: 0.82rem; color: #71869b; line-height: 1.65; }
.governance-tab-hint { padding: 0.65rem 0.8rem; border-radius: 0.6rem; background: #f2f7fb; }
.admin-connection-list { display: grid; gap: 0.8rem; min-width: 0; }
.admin-connection-card { display: grid; gap: 0.85rem; min-width: 0; padding: 1rem; border: 1px solid var(--admin-border); border-radius: 0.75rem; background: #fcfefe; }
.admin-connection-card__header { display: flex; justify-content: space-between; align-items: center; gap: 1rem; }
.governance-connection-meta { display: grid; grid-template-columns: minmax(0,2fr) repeat(2,minmax(0,1fr)); gap: 0.6rem; margin: 0; }
.governance-connection-meta > div { min-width: 0; padding: 0.65rem 0.75rem; border-radius: 0.6rem; background: #f3f7fa; }
.governance-connection-meta dt { font-size: 0.72rem; color: #7b8e9d; }
.governance-connection-meta dd { min-width: 0; margin: 0.25rem 0 0; color: #456179; font-size: 0.82rem; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.governance-connection-actions { display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 0.65rem; }
.admin-model-panel { display: grid; gap: 0.75rem; min-width: 0; padding-top: 0.8rem; border-top: 1px solid var(--admin-border); }
.admin-model-panel__manual { display: flex; gap: 0.6rem; flex-wrap: wrap; }
.admin-model-panel__manual label { flex: 1 1 16rem; min-width: 0; }
.admin-model-panel__manual input { width: 100%; min-width: 0; min-height: 2.5rem; padding: 0.5rem 0.7rem; border: 1px solid var(--admin-border); border-radius: 0.65rem; background: #fff; font: inherit; font-size: 0.82rem; }
.admin-model-catalog { max-height: min(26rem,48dvh); overflow: auto; overscroll-behavior: contain; scrollbar-gutter: stable; }
.admin-model-catalog table { min-width: 42rem; table-layout: fixed; }
.admin-model-catalog th:first-child { width: 34%; }
.admin-model-catalog th:nth-child(2), .admin-model-catalog th:nth-child(3), .admin-model-catalog th:nth-child(4) { width: 14%; }
.admin-model-catalog th:last-child { width: 24%; }
.admin-model-catalog thead th { position: sticky; top: 0; z-index: 1; background: #f5f9fc; }
.admin-model-catalog td:not(:first-child):not(:last-child) { white-space: nowrap; }
.governance-grant-fields { display: grid; grid-template-columns: repeat(2,minmax(0,1fr)); align-items: end; gap: 1rem; }
.governance-grant-scope { display: grid; gap: 0.45rem; min-width: 0; }
.governance-grant-scope > span { color: #4d657b; font-size: 0.8rem; font-weight: 600; }
.admin-checkbox-field { display: flex !important; align-items: center; min-height: 2.6rem; gap: 0.6rem; padding: 0.6rem 0.75rem; border: 1px solid var(--admin-border); border-radius: 0.65rem; background: #f7fafc; }
.admin-checkbox-field input { width: 1rem; min-height: 0; height: 1rem; margin: 0; flex: none; }
.governance-field--full { grid-column: 1 / -1; }
.governance-route-fields { display: grid; grid-template-columns: repeat(3,minmax(0,1fr)); gap: 0.8rem; }
.governance-route-fields select { text-overflow: ellipsis; }
.governance-route-summary { margin: 0; padding: 0.65rem 0.8rem; background: #f2f7fb; border-radius: 0.6rem; font-size: 0.82rem; color: #456179; overflow-wrap: anywhere; }
.admin-usage-filter-grid { display: grid; grid-template-columns: repeat(4,minmax(0,1fr)); gap: 0.75rem; }
.admin-usage-filter-grid label { display: grid; gap: 0.4rem; min-width: 0; color: #4d657b; font-size: 0.8rem; }
.admin-usage-filter-grid input { width: 100%; min-width: 0; min-height: 2.6rem; padding: 0.5rem 0.7rem; border: 1px solid var(--admin-border); border-radius: 0.65rem; background: #fff; font: inherit; font-size: 0.85rem; color: var(--wb-color-text); }
@media (max-width: 900px) {
  .governance-connection-fields { grid-template-columns: repeat(2,minmax(0,1fr)); }
  .governance-connection-fields > label, .governance-connection-fields > .governance-field--half { grid-column: auto; }
  .governance-connection-fields > label:last-child { grid-column: 1 / -1; }
  .governance-route-fields { grid-template-columns: minmax(0,1fr); }
  .admin-usage-filter-grid { grid-template-columns: repeat(2,minmax(0,1fr)); }
}
@media (max-width: 600px) {
  .governance-toolbar { gap: 0.6rem; }
  .governance-tabs { display: grid; grid-template-columns: repeat(3,minmax(0,1fr)); width: 100%; }
  .governance-tabs button { padding: 0.4rem 0.3rem; gap: 0.3rem; font-size: 0.75rem; }
  .governance-toolbar > .admin-actions { margin-left: auto; }
  .governance-connection-fields, .governance-grant-fields { grid-template-columns: minmax(0,1fr); gap: 0.65rem; }
  .governance-connection-fields > label:last-child { grid-column: auto; }
  .admin-connection-card { padding: 0.75rem; }
  .governance-connection-meta { grid-template-columns: repeat(2,minmax(0,1fr)); }
  .governance-connection-meta > div:first-child { grid-column: 1 / -1; }
  .governance-form-footer { gap: 0.6rem; }
  .governance-advanced summary span { font-size: 0.7rem; }
  .admin-usage-filter-grid { grid-template-columns: minmax(0,1fr); }
}
</style>
