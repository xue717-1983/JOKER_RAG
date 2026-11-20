# JOKER RAG

JOKER RAG 是我独立开发的组织知识库与知识任务 Agent 项目。我围绕“上传资料、检索证据、分析问题、生成报告、确认入库”的使用流程，实现了前后端页面、后端服务、权限校验、模型接入和单机容器化部署。RAG 提供知识检索与证据基础，个人助手中的 Agent 根据任务调用工具完成多步分析。

当前实现以 V6.1 模型平台为基础，已加入知识任务 Agent 和执行控制。模型连接、授权和场景路由由管理员或用户在应用内配置；Agent 支持跨文档分析、报告下载、人工确认入库，以及取消、超时和调用预算控制。

## 在线体验

本地启动后访问 `http://localhost:5173/login`。公开演示地址由部署者另行提供。

## 项目能力

- 组织知识库：`ADMIN / USER` 系统角色与 `OWNER / MEMBER` 组内角色分离；管理员可在用户管理中添加管理员，私人会话和模型连接按用户隔离。
- 文档全生命周期：上传、解析、清洗、切片、异步入库、状态追踪、失败重试、原文件下载与删除。
- 混合检索问答：PgVector 语义召回、Elasticsearch 关键词召回、RRF 融合和证据约束回答，保留个人问答历史并支持跳转引用文件记录。
- Assistant：多轮会话、流式响应、短期记忆摘要与 `KB_SEARCH` 工具调用。
- 知识任务 Agent：多步文档查找、证据检索、片段读取和带引用报告生成，提供工具执行记录与 Markdown / Word 下载。用法见 [第一阶段说明](docs/KNOWLEDGE_AGENT_PHASE1.md)。
- Agent 执行控制：报告预览确认后入库、写权限复核、幂等保存、显式取消、总时限和调用预算，见 [第二阶段说明](docs/KNOWLEDGE_AGENT_PHASE2.md)。
- 模型平台：平台共享模型、用户 BYOK、模型发现/测试、场景路由、个人指令和调用账本。
- 调用治理：会话互斥、全局/用户/连接并发限制、超时、取消与失败状态记录。

## 技术栈

| 层级 | 技术 |
| --- | --- |
| 后端 | Java 21、Spring Boot、Spring AI、Spring AI Alibaba、MyBatis-Plus、Flyway |
| 前端 | Vue 3、TypeScript、Vite、Pinia |
| 数据与检索 | PostgreSQL + pgvector、Elasticsearch + IK、MinIO |
| 本地模型能力 | Ollama（默认用于 Embedding） |
| 部署 | Docker Compose（单机） |

## 架构概览

```text
Vue 3 Frontend
      |
      v
Spring Boot API
  ├─ Auth / User / Admin
  ├─ GroupMembership
  ├─ Document / Ingestion
  ├─ QA: PgVector + Elasticsearch + RRF
  ├─ Assistant: Session + Memory + ReactAgent
  │    ├─ CHAT / KB_SEARCH / AGENT
  │    ├─ 文档查找、证据检索、片段读取、报告草稿
  │    └─ 任务状态、预算、取消、报告确认入库
  └─ Model Platform
       ├─ 连接、模型、授权、场景路由
       ├─ Provider 适配：DashScope / OpenAI / Gemini / Anthropic
       └─ 调用账本、并发、超时与取消
      |
      ├─ PostgreSQL + pgvector
      ├─ Elasticsearch
      ├─ MinIO
      └─ Ollama
```

## 核心链路

### 文档入库

```text
上传文档
-> 校验组权限
-> MinIO 保存原文
-> 解析、清洗与切片
-> PostgreSQL 保存文档与 chunk
-> PgVector 写入向量
-> Elasticsearch 写入关键词索引
-> 文档进入 READY 状态
```

### RAG 问答

```text
用户问题 + groupId
-> 校验组可读权限
-> 查询规划
-> PgVector 语义召回 + Elasticsearch 关键词召回
-> RRF 融合与证据组织
-> 基于证据回答，或在证据不足时拒答
-> 返回答案与引用文件
```

### Assistant 与模型调用

```text
用户消息
-> 会话与短期记忆上下文
-> 解析会话模型 / 用户指令 / 场景路由
-> 授权与并发许可
-> Provider ChatModel 调用
-> 按当前模式执行对话、单轮知识检索或知识任务工具调用
-> 流式返回、消息持久化与调用账本
```

### 知识任务 Agent 与报告入库

在个人助手中选择“知识任务 Agent”和可读取的知识库，发起任务，例如：

> 对比两份实施方案的业务目标、建设重点和风险差异，说明资料缺失的部分，并生成带引用的分析报告。

```text
用户目标 + 当前知识库
-> 校验用户、会话、组权限及模型授权
-> ReactAgent 按需选择工具，保留本轮工具调用与返回结果
-> list_documents / search_knowledge / read_document_section
-> create_report_draft 生成带证据引用的私人报告
-> 页面展示工具执行记录，支持 Markdown / Word 下载
-> 用户预览目标知识库、文件名和报告内容
-> 确认后复核 OWNER 权限与内容版本
-> 幂等创建文档，进入已有解析与检索入库流程
```

报告引用使用 `[E片段ID]`，后端检查编号是否来自本轮读取的证据，以及来源文档是否仍可用。确认凭据有效期为 10 分钟，绑定用户、报告、目标知识库、文件名和内容摘要。同一报告重复确认或并发提交返回同一文档，失败上传会尝试清理该次对象。

任务状态、用量和执行步骤保存到数据库，可在刷新后查看。默认限制如下，均可通过环境变量调整：

| 限制 | 默认值 | 环境变量 |
| --- | --- | --- |
| 模型调用 | 10 次 / 轮 | `JOKER_RAG_AGENT_MAX_MODEL_CALLS` |
| 工具调用 | 12 次 / 轮 | `JOKER_RAG_AGENT_MAX_TOOL_CALLS` |
| 估算用量 | 80,000 / 轮 | `JOKER_RAG_AGENT_MAX_ESTIMATED_TOKENS` |
| 任务总时限 | 180 秒 | `JOKER_RAG_AGENT_TIMEOUT_SECONDS` |

估算用量按模型输入、输出字符数保守累计，用于执行预算控制，不等于供应商计费 Token；供应商返回的用量由模型调用账本记录。

## 模型配置

应用启动时**不需要**配置 Chat Provider API Key，也不会从 YAML 读取默认 Chat 模型。

启动后按实际使用方式配置：

1. 平台管理员访问 `/admin/model-governance`，创建平台模型连接、测试模型、授予用户权限并配置场景路由。 管理员也可在 `/admin/users` 点击“添加管理员”，填写账号资料和初始密码；新账号默认在首次登录时修改密码，创建操作仅对管理员开放。
2. 普通用户访问 `/ai-settings`，可管理自己的 BYOK 连接、个人 Assistant 指令和用量记录。
3. 在 Assistant 会话中选择被授权且已测试的模型后再发起对话。知识任务 Agent 需要模型支持工具调用（Function Calling）。
4. 生成报告后，创建者可下载自己的报告；仅当创建者也是目标知识库 OWNER 时，才可预览确认并入库。

> 模型连接密钥使用 AES-256-GCM 加密后保存在数据库中，查询接口只返回掩码。请使用受控数据库、限制访问权限，且不要将真实密钥写入 Git、日志或 README。

## 单机 Docker Compose 部署

我使用单机 Docker Compose 部署和验证项目。根目录 `docker-compose.yml` 会在同一台机器启动 PostgreSQL、Elasticsearch、MinIO、Ollama、后端、前端和 Elasticvue。

### 前置条件

- Docker Desktop 或 Docker Engine
- Docker Compose v2
- 可访问 Docker Hub 与 Ollama 模型下载源

首次启动会拉取或构建容器镜像，并下载 `qllama/bge-small-zh-v1.5` Embedding 模型，耗时取决于网络与磁盘情况。

### 启动

在 PowerShell 中进入包含 `docker-compose.yml` 的项目根目录后，先生成本机配置：

```powershell
.\scripts\setup-local.ps1
```

脚本生成独立随机凭据并写入被忽略的 `.env`，不会输出密钥，也不会覆盖已有文件。首次启动如需创建管理员，将 `.env` 中 `JOKER_RAG_DEV_ADMIN_ENABLED` 设为 `true`，启动后可改回 `false`。初始密码在本机 `.env` 中查看；新管理员首次登录需修改密码。已有用户不会被初始化器重置。

然后启动：

```powershell
docker compose up -d --build
docker compose ps
```

本机的 `docker-compose.override.yml` 会被 Compose 自动合并，用于复用已准备的 MinIO 源码构建目录和离线 Elasticsearch 资源，依赖 `.tools/` 中的本机文件。新环境只使用基础编排时，可执行 `docker compose -f docker-compose.yml up -d --build`；镜像和构建依赖仍需提前可获取。本机源码构建、离线资源及启动方法见 [Windows 启动说明](docs/LOCAL_STARTUP_WINDOWS.md)。

不需要设置 `DASHSCOPE_API_KEY`。模型 API Key 仅在管理员或用户通过应用页面创建模型连接时提供。

查看后端启动、Flyway 迁移和健康检查日志：

```powershell
docker compose logs -f backend
```

### 访问地址

| 服务 | 地址 |
| --- | --- |
| 前端（请从这里访问应用） | http://localhost:5173 |
| 后端健康检查（调试用） | http://localhost:18080/actuator/health |
| PostgreSQL | `localhost:5433` |
| MinIO Console | http://localhost:9001 |
| Elasticvue | http://localhost:8088 |
| Ollama | http://localhost:11434 |

日常使用请打开 **前端** `http://localhost:5173`。浏览器内的 API 请求走同源路径 `/api/*`，由 Vite 开发服务器代理到后端容器，**不要**在浏览器里直连 `http://localhost:18080` 做页面联调。

### 前后端联调与 CORS（重要）

Compose 默认约定：

| 项 | 值 | 说明 |
| --- | --- | --- |
| 浏览器 Origin | `http://localhost:5173` | 只访问前端 |
| 前端 `baseURL` | `/api`（默认，不设 `VITE_API_BASE_URL`） | 同源，避免跨域 |
| Vite 代理目标 | `VITE_DEV_PROXY_TARGET=http://backend:8080` | **容器内**用服务名 `backend`，不能写 `localhost` |
| 后端映射端口 | 主机 `18080` → 容器 `8080` | 仅健康检查 / 直接调 API 时用 |

错误示例（会触发浏览器 CORS）：

```yaml
# 错误：让浏览器直连主机上的后端端口
VITE_API_BASE_URL: http://localhost:18080
```

这样会出现类似：

```text
Access to XMLHttpRequest at 'http://localhost:18080/auth/login'
from origin 'http://localhost:5173' has been blocked by CORS policy
```

原因：

1. 前端页在 `5173`，API 打到 `18080`，属于跨域；当前后端**未配置** CORS 响应头，预检失败。
2. 正确登录路径是 `/api/auth/login`。若 `baseURL` 写成裸主机地址且前端再拼 `/auth/login`，还会少一层 `/api`。
3. 前端容器里的 Vite 代理必须指向 Compose 服务名 `http://backend:8080`。写 `http://localhost:8080` 会指向前端容器自身，代理 502。

正确示例（与当前 `docker-compose.yml` 一致）：

```yaml
frontend:
  environment:
    VITE_DEV_PROXY_TARGET: http://backend:8080
    # 不要设置 VITE_API_BASE_URL=http://localhost:18080
```

请求路径：

```text
浏览器  →  http://localhost:5173/api/auth/login   （同源）
Vite    →  http://backend:8080/api/auth/login     （容器网络）
```

修改 frontend 环境变量后需重建前端容器：

```powershell
docker compose up -d --force-recreate frontend
```

然后在浏览器对 `http://localhost:5173` 做一次硬刷新（Ctrl+F5）。

### 数据库迁移与数据持久化

后端启动时由 Flyway 自动执行 `V1` 至 `V20` 迁移。V15/V16 创建并扩展模型平台表，V17 支持模型密钥加密，V18 保存问答历史，V19 增加知识任务报告，V20 增加任务执行记录、取消意图和报告确认入库记录。

停止服务但保留 PostgreSQL、Elasticsearch、MinIO 和 Ollama 数据卷：

```powershell
docker compose down
```

> 不要随意执行 `docker compose down -v`。该命令会删除数据卷，导致数据库、文档对象、检索索引和已下载模型丢失。

## 项目结构

```text
JOKER_RAG
├─ frontend                         # Vue 3 前端
├─ src/main/java/com/dong/jokerrag
│  ├─ auth / user / identity        # 登录、用户与身份上下文
│  ├─ groupmembership               # 组、成员与权限
│  ├─ document / ingestion          # 文档与入库任务
│  ├─ retrieval / qa                # 检索与问答
│  ├─ assistant                     # 会话、记忆与 Agent
│  ├─ modelplatform                 # 模型连接、授权、运行时治理
│  └─ storage                       # MinIO 存储
├─ src/main/resources
│  ├─ db/migration                  # Flyway 迁移
│  ├─ mapper                        # MyBatis XML
│  └─ prompts                       # Prompt 模板
├─ src/test/java                    # 单元、集成与 Harness 测试
├─ harness                          # 业务规则与可执行质量门禁说明
├─ docker                           # Elasticsearch IK、MinIO 构建文件
├─ scripts                          # 本机启动与 MinIO 源码准备脚本
├─ docker-compose.yml               # 单机部署编排
├─ docker-compose.override.yml      # 本机离线依赖覆盖配置
└─ docs                             # 项目阅读、启动与 Agent 实现说明
```

## 阅读路线

- `docs/PROJECT_READING_GUIDE.md`：项目代码阅读路线。
- [Harness](harness/README.md)：核心业务闭环的约束、快速门禁与集成测试入口。
- [前端说明](frontend/README.md)：功能页面、开发命令与 API 代理配置。
- [知识任务 Agent](docs/KNOWLEDGE_AGENT_PHASE1.md)：工具调用、报告与执行记录。
- [Agent 执行控制](docs/KNOWLEDGE_AGENT_PHASE2.md)：确认入库、幂等、取消、超时和预算。

## 测试与验证

我将业务规则测试和依赖基础设施的集成测试分开维护。使用 Java 21 和 Maven，在项目根目录执行快速业务门禁：

```powershell
mvn "-Dtest=AssistantRuntimeMemoryHarnessTest,IdentityAccessHarnessTest,GroupPermissionHarnessTest,DocumentLifecycleHarnessTest,QaRetrievalHarnessTest" test
```

知识任务与数据库迁移集成测试需要本机 `localhost:5433` 的 PostgreSQL，并使用独立临时数据库：

```powershell
mvn "-Dtest=KnowledgeTaskIntegrationTest,FlywayMigrationTest" test
```

集成测试覆盖多步工具调用、报告引用、用户隔离、并发确认、权限变化、失败重试、预算与取消。模型和存储等外部依赖按测试配置模拟；测试环境和范围见 [Harness README](harness/README.md)。前端执行 `npm run build` 检查 TypeScript 并生成构建产物。

## 当前实现边界

- 以单个知识任务 Agent 调用多种工具完成分析，未实现多 Agent 协作调度。
- 已保存任务记录和报告；服务重启后将未完成任务标记为中断，不会从检查点自动续跑。
- 报告引用编号校验不等于自动验证每条结论均被证据充分支持，报告仍需人工审阅。
- Word 导出采用基础段落格式，复杂 Markdown 表格保留为文本。
- 当前部署按单实例运行，尚未实现分布式调度、跨实例锁和高可用。

公开前的配置和文件检查说明见 [GitHub 发布检查](docs/GITHUB_PUBLICATION.md)。`.env`、本机覆盖配置、数据库备份和验证日志不得提交。

## 开发与安全提醒

- Assistant 的 `KB_SEARCH` 模式通过 `knowledgeBaseSearch` 工具获取证据；`AGENT` 模式注册多种知识任务工具。
- Assistant 采用短期记忆与会话摘要；不使用自动长期记忆主链。
- 普通业务接口必须同时满足系统角色与组内权限边界。
- 模型密钥、数据库密码和 JWT 密钥不得提交到 Git。
- Docker 本地联调优先使用 Vite 同源代理（`/api` → `backend:8080`），不要把 `VITE_API_BASE_URL` 设成跨域的 `http://localhost:18080`。
- 当前 Compose 以单机自托管和验证为目标；如需生产级高可用、密钥托管或多实例部署，应另行设计。

## 社区支持

https://linux.do/
