# JOKER RAG 项目阅读指南

这份文档是我为项目维护的源码地图。JOKER RAG 围绕组织知识库实现检索问答和多步知识任务：RAG 提供证据，Agent 选择工具完成分析、生成报告，并在用户确认后将报告入库。

以下路径均对应当前仓库。未加 `src/main/java/com/dong/jokerrag/` 前缀的 Java 模块路径，均相对于该后端主包；文档链接相对于本文件。

## 1. 先读哪几份文档

1. [根 README](../README.md)：先了解项目能力、架构与使用方式。
2. 本文：建立前后端模块地图。
3. [Windows 启动说明](LOCAL_STARTUP_WINDOWS.md)：准备单机环境。
4. [工具与报告实现](KNOWLEDGE_AGENT_PHASE1.md)：了解知识任务 Agent。
5. [确认入库与执行控制](KNOWLEDGE_AGENT_PHASE2.md)：了解权限、状态和幂等。
6. [Harness README](../harness/README.md)：了解测试边界与运行条件。

## 2. 当前项目整体理解

我将系统划分为认证与身份、组权限、文档入库、检索问答、个人助手与知识任务、模型治理、单机部署七个部分。

主要使用流程：

```text
用户注册 / 登录
-> 业务用户创建组、接受邀请或申请加入
-> OWNER 上传文档，原文保存到 MinIO
-> 事务提交后异步解析、清洗、切片、向量化和关键词索引
-> READY 文档可用于知识问答或 Agent 工具读取
-> Agent 按需查找文档、补充证据、生成报告
-> 报告创建者预览并确认，后端复核其 OWNER 权限
-> 创建文档并进入同一条异步入库流程
```

`ADMIN / USER` 是系统角色，`OWNER / MEMBER` 是组内角色。管理员治理账号、平台模型和授权，不自动进入普通业务区。普通用户的会话、报告和私人模型连接按用户隔离；平台模型只有授权后才能使用。

## 3. 前端页面地图

先读 `frontend/src/main.ts`、`frontend/src/App.vue` 和 `frontend/src/router/index.ts`，再看页面与 API。

| 路由 | 功能 |
| --- | --- |
| `/login`、`/register` | 登录和业务账号注册 |
| `/account/security` | 密码更新及首次改密 |
| `/groups` | 组、成员、邀请与加入申请 |
| `/documents` | 上传、预览、下载、重试及引用定位 |
| `/qa` | 知识问答、证据及个人历史 |
| `/assistant` | 会话、模型选择及知识任务 Agent |
| `/ai-settings` | 私人模型、个人指令和用量 |
| `/admin/overview` | 管理员概览 |
| `/admin/users`、`/admin/users/:userId` | 用户管理、添加管理员和账号详情 |
| `/admin/model-governance` | 平台模型、授权、路由和用量 |

共享布局在 `frontend/src/components/layout/`，主要是 `WorkbenchShell.vue`、`WorkbenchSidebar.vue`、`PageTitleBar.vue`。认证页面另有 `frontend/src/components/auth/AuthSplitShell.vue`；登录页使用独立的产品登录布局。

状态与网络入口：

- `frontend/src/stores/auth.ts`：内存访问令牌、当前用户与角色跳转。
- `frontend/src/stores/app.ts`：业务组上下文。
- `frontend/src/api/http.ts`：Axios 基础客户端。
- `frontend/src/api/assistant.ts`：会话、SSE、任务取消、报告下载和确认接口。
- `frontend/src/types/assistant.ts`：工具步骤、任务状态及报告类型。

助手 UI 重点看 `frontend/src/pages/assistant/AssistantPage.vue`，以及 `frontend/src/components/assistant/` 下的 `AssistantChatPanel.vue`、`AssistantComposer.vue`、`AgentExecutionPanel.vue`、`AgentTaskStatus.vue`、`ReportPublicationButton.vue`。

阅读顺序建议为路由 → store/API → page → 组件 → 样式。前端权限用于交互和路由提示，真实权限校验仍在后端。

## 4. 后端模块地图

### 项目命名与代码入口

| 用途 | 名称或入口 |
| --- | --- |
| 产品名称 / 检出目录建议 | `JOKER RAG` / `JOKER_RAG` |
| Java 包前缀 / Maven groupId | `com.dong.jokerrag` |
| Spring Boot 启动类 | `src/main/java/com/dong/jokerrag/JokerRagApplication.java` |
| Maven artifactId / 构建产物 | `JOKER_RAG` / `JOKER_RAG-1.0-SNAPSHOT.jar` |
| Spring 应用名 | `joker-rag` |

数据库、存储桶、索引和配置前缀见 [配置与安全约定](CONFIGURATION_AND_SECURITY.md)。检出目录可以自行选择，不影响 Java 包名与应用品牌。

### 模块职责

```text
src/main/java/com/dong/jokerrag/
├─ common             # 返回体、异常与枚举
├─ auth               # 注册、登录、JWT、刷新凭据与可选首次管理员初始化
├─ identity           # 当前账号及系统角色检查
├─ user               # 账号安全和管理员用户操作
├─ groupmembership    # 组、成员、邀请和审批
├─ document           # 文档上传、读取和异步入库事件
├─ ingestion          # 解析、清洗、切片与向量写入
├─ retrieval          # Elasticsearch / pgvector 适配
├─ qa                 # 查询规划、混合检索、证据回答与历史
├─ assistant          # 会话、记忆、工具、报告、任务与确认
├─ modelplatform      # 模型连接、授权、路由与调用治理
└─ storage            # 原文对象存储
```

## 5. 按业务流程阅读代码

### 第一步：启动与配置

先读 `pom.xml`、`src/main/resources/application.yml`、`src/main/resources/application-dev.yml`、`JokerRagApplication.java` 和根目录 `docker-compose.yml`。

聊天模型由应用内的连接和授权决定，启动不要求提供 Chat Provider API Key。Ollama 默认用于 Embedding。部署参数与凭据维护见 [配置与安全约定](CONFIGURATION_AND_SECURITY.md)。

### 第二步：认证和当前用户

按 `auth/controller/AuthController.java` → `auth/service/AuthService.java` → `auth/security/JwtAuthenticationFilter.java` → `identity/service/CurrentUserService.java` 阅读。

- 前端访问令牌放在内存；刷新凭据使用 HttpOnly Cookie，后端保存其记录。
- 普通业务使用 `requireBusinessUser(...)`，后台使用 `requireSystemAdmin(...)`。
- 同一账号再次登录会撤销其旧刷新凭据，不会撤销其他用户凭据。
- 开发管理员须显式启用并提供初始密码，用户名已存在时不会重置其密码或角色。普通注册固定创建 USER；添加管理员走 `user/controller/AdminUserController.java`，由后端检查管理员身份。

### 第三步：组和权限

从 `groupmembership/service/GroupMembershipService.java` 理解组读取和 OWNER 校验，再查看该模块下的组管理、邀请与加入申请服务及控制器。

OWNER 管理成员、上传和写入文档；MEMBER 可读取组内知识。Agent 不能通过模型参数指定另一个用户身份，工具上下文来自服务端。

### 第四步：文档入库

关键入口：

- `document/controller/DocumentController.java`
- `document/service/DocumentService.java`
- `document/service/DocumentUploadService.java`
- `document/service/DocumentIngestionAsyncListener.java`
- `document/service/DocumentIngestionAsyncService.java`
- `ingestion/service/EtlDocumentIngestionProcessor.java`
- `retrieval/elasticsearch/ElasticsearchChunkIndexService.java`

```text
保存原文对象与文档元数据
-> 发布入库事件
-> 事务提交后异步处理
-> 读取原文、解析、清洗、切片
-> 写入 document_chunks、pgvector 和 Elasticsearch
-> 更新 READY 或 FAILED 状态
```

入库是异步流程，上传成功不表示解析完成。失败后可重试；原文下载独立于预览和解析状态，并检查当前组权限。

### 第五步：QA 检索问答

从 `qa/service/QaService.java` 看业务入口，再读 `qa/service/QueryPlanningService.java`、`qa/rag/HybridEvidenceRetriever.java`、`qa/service/QaChatService.java` 和 `qa/service/QaHistoryService.java`。

RAG 链路包含查询规划、向量与关键词召回、融合和证据组织。问答结果携带引用，历史按用户与组读取。证据不足时应明确说明；不能将引用编号存在当作结论必然正确。

### 第六步：个人助手和知识任务

建议顺序：

1. `assistant/controller/AssistantChatController.java`：普通及 SSE 请求、连接结束和总超时。
2. `assistant/service/AssistantService.java`：会话消息、记忆与执行协调。
3. `assistant/service/AssistantTurnRequestService.java`：请求编号和已完成结果重放。
4. `assistant/agent/AssistantAgentFacade.java`：模型、指令、ReactAgent 与执行结果。
5. `assistant/agent/AssistantReactAgentFactory.java`：按模式注册工具。
6. `assistant/agent/KnowledgeTaskContext.java`、`KnowledgeTaskTools.java`：服务端身份、证据、工具调用及结果复用。
7. `assistant/memory/AssistantShortTermMemoryHook.java`：会话记忆及本轮工具上下文。

三个模式分别为 `CHAT`、`KB_SEARCH`、`AGENT`。简单知识库模式仍保留单次检索规则；知识任务允许按需多步调用。当前工具为 `list_documents`、`search_knowledge`、`read_document_section`、`create_report_draft`。

### 第七步：报告与执行控制

- `assistant/service/KnowledgeTaskAccess.java`：用户、会话、当前组权限校验。
- `assistant/service/KnowledgeReportService.java`：报告与引用保存、私人下载。
- `assistant/service/KnowledgeTaskRuntime.java`：模型/工具/用量预算、超时、取消和持久化任务状态。
- `assistant/service/ReportPublicationService.java`：版本绑定确认、写权限复核、并发幂等和上传补偿。
- 相应控制器位于 `assistant/controller/`。

报告确认独立于模型执行。预览不写入文档；确认时再次校验 OWNER 权限。事务中的行锁防止重复创建文档，上传尝试使用隔离对象路径，避免失败补偿删除成功重试的文件。

### 第八步：模型平台与管理员

从 `modelplatform/service/ModelConnectionService.java`、`ModelAuthorizationService.java`、`ModelScenarioRouteService.java` 进入，再看 `modelplatform/runtime/ModelRuntimeService.java`、`GovernedChatModel.java`、`ModelInvocationExecutor.java`。

私人连接仅本人使用；平台连接按授权使用。模型测试、场景路由、并发准入、超时、取消及调用账本共同约束实际模型请求。密钥通过 `modelplatform/security/ApiKeyCipher.java` 加密存储，前端不获取明文。

## 6. 数据库和 Mapper

数据库迁移位于 `src/main/resources/db/migration/`，当前为 V1 至 V20；Mapper 接口和 XML 分别位于 Java 模块及 `src/main/resources/mapper/`。

| 数据范围 | 主要表 |
| --- | --- |
| 身份与组 | `users`、`user_refresh_tokens`、`groups`、`group_memberships` |
| 文档与检索 | `documents`、`document_chunks`、`vector_store` |
| 问答 | `qa_history` |
| 助手 | `assistant_sessions`、`assistant_messages`、`assistant_session_contexts` |
| 模型平台 | `model_connections`、`model_connection_models`、`model_connection_grants`、`model_call_ledger` |
| 知识任务 | `assistant_reports`、`assistant_task_runs`、`assistant_task_cancellations`、`assistant_report_approvals` |

V18 增加问答历史，V19 增加报告和 AGENT 模式，V20 增加执行控制及报告确认。升级已有环境前备份数据，不应删除数据卷来代替迁移，也不应随意改写已执行的历史迁移。

## 7. Docker 与部署

当前使用单机 Docker Compose：

- `docker-compose.yml`：全部服务、端口和数据卷。
- `docker-compose.override.example.yml`：可选 MinIO 源码构建模板。
- `docker-compose.override.yml`：不随源码提交的本机覆盖配置，默认命令会自动合并。
- `docker/elasticsearch/`：IK 镜像构建。
- `docker/minio/Dockerfile.source`：MinIO 源码构建。
- `scripts/`：源码准备和本机启动脚本。

新环境使用基础编排；已有本机资源时才合并本机覆盖配置。详见[启动说明](LOCAL_STARTUP_WINDOWS.md)。

## 8. 按问题导向阅读

| 想解决的问题 | 优先入口 |
| --- | --- |
| 当前请求是谁，是否管理员 | `CurrentUserService`、`JwtAuthenticationFilter` |
| 能否读取文档 | `GroupMembershipService`、`DocumentService` |
| 为什么找不到证据 | `QueryPlanningService`、`HybridEvidenceRetriever`、检索适配层 |
| Agent 为什么再次调用工具 | `AssistantReactAgentFactory`、`KnowledgeTaskTools`、`AssistantShortTermMemoryHook` |
| 报告是否真的生成 | `KnowledgeReportService` 与 `assistant_reports` |
| 取消和预算是否生效 | `KnowledgeTaskRuntime` 与 `assistant_task_runs` |
| 重复确认是否创建多份文档 | `ReportPublicationService`、报告行锁和 `published_document_id` |
| 页面刷新后执行记录在哪里 | 消息 `structured_payload` 和任务列表接口 |

## 9. 测试入口

快速业务门禁位于 `src/test/java/com/dong/jokerrag/harness/`。知识任务集成测试为 `src/test/java/com/dong/jokerrag/assistant/KnowledgeTaskIntegrationTest.java`；数据库迁移测试为 `src/test/java/com/dong/jokerrag/flyway/FlywayMigrationTest.java`。

命令、临时数据库与依赖条件见 [Harness README](../harness/README.md)。集成测试使用可控模型验证工具回路；真实模型任务效果需要另外验证，不能将模拟测试结果当作生成质量指标。

## 10. 当前边界

- 当前为单 Agent、多工具，未实现多 Agent 协作。
- 已保存状态、步骤和报告；检查点自动续跑尚未实现。
- 重启时将未完成任务标记为中断，不自动批准写入。
- 估算用量不是计费 Token；已有请求可能在取消后仍由供应商计费。
- 引用编号、访问权限校验与结论语义正确性是不同的验证范围。

## 11. 修改功能时的阅读顺序

先找控制器和 DTO，再读业务服务、权限、状态和 Mapper，最后查看页面与样式。涉及外部写入时，检查事务提交、幂等键、补偿路径和并发重试；涉及 Agent 时，检查真实模型调用、工具上下文和取消传播。

同步更新对应 `SPEC.md`、测试和使用说明，避免只有 UI 提示变化而后端行为未变。

## 12. 相关文档

完整阅读入口见 [文档索引](README.md)，环境变量、密钥和持久化资源维护见 [配置与安全约定](CONFIGURATION_AND_SECURITY.md)。
