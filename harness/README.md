# Harness

我用 Harness 记录核心业务规则及其可执行质量门禁，作为独立开发过程中修改业务代码后的回归检查入口。这里的文档说明测试范围和执行条件，实际断言保留在 `src/test/java`，统一使用 Maven 和 JUnit 运行。

## Core Rule

`GATE.md` 和 `SPEC.md` 本身不是测试。一个业务范围只有同时满足以下条件，才能作为已启用的门禁：

- 有对应的 `SPEC.md` 和 `GATE.md`。
- `src/test/java` 下存在可执行的 `*HarnessTest.java`。
- 测试包含正常路径、异常路径和必要的副作用断言。
- 文档中的执行命令已经验证，且运行环境明确。

只有 Markdown 说明的范围仍按草案处理。某个模块有集成测试，也不意味着该模块的全部规则已由快速 Harness 门禁覆盖。

## Development Flow

```text
修改业务代码
-> 对照相关 GATE.md 确定受影响的业务范围
-> 运行匹配的 Harness 测试
-> 涉及数据库、Agent执行或报告入库时，追加对应集成测试
-> PASS：继续检查、构建和提交
-> FAIL：定位并修复问题；需求变化时同步修改业务规则和断言
```

需求确实改变业务规则时，我会同步更新 `SPEC.md`、测试断言和相关文档，说明行为变化。不会仅为使测试通过而放松权限、状态或副作用约束。

## Layout

```text
harness/
  modules/
    identity-access/
    group-permission/
    document-lifecycle/
    qa-retrieval/
    assistant/
  global/
    database-migration/
```

- `modules/`：面向用户的核心业务流程。
- `global/`：业务流程依赖的公共基础设施规则。
- `SPEC.md`：业务规则、正常与异常路径、必须保持的副作用约束。
- `GATE.md`：触发范围、执行命令、预期检查及失败处理。
- `src/test/java/com/dong/jokerrag/harness/`：快速业务门禁的实现。
- `src/test/java/com/dong/jokerrag/assistant/KnowledgeTaskIntegrationTest.java`：知识任务 Agent 与确认入库的 PostgreSQL 集成测试。

## Gate Status

`active` 表示已有可执行且验证过的 Harness 门禁；`draft` 表示尚未具备完整的门禁条件。

| 业务范围 | 状态 | 可执行入口 |
| --- | --- | --- |
| Assistant 运行时记忆 | active，仅覆盖运行时记忆规则 | `AssistantRuntimeMemoryHarnessTest` |
| 身份与访问控制 | active | `IdentityAccessHarnessTest` |
| 组权限 | active | `GroupPermissionHarnessTest` |
| 文档生命周期 | active | `DocumentLifecycleHarnessTest` |
| 检索问答 | active | `QaRetrievalHarnessTest` |
| 数据库迁移 | draft，保留原有门禁状态 | `FlywayMigrationTest`，需 PostgreSQL 环境 |
| 知识任务 Agent 与报告入库 | 集成回归，尚未定义独立快速 Harness 门禁 | `KnowledgeTaskIntegrationTest` |

在项目根目录使用 **Java 21、Maven 3.9** 运行全部已启用的快速门禁：

```powershell
mvn "-Dtest=AssistantRuntimeMemoryHarnessTest,IdentityAccessHarnessTest,GroupPermissionHarnessTest,DocumentLifecycleHarnessTest,QaRetrievalHarnessTest" test
```

只修改部分业务时，可运行匹配范围的门禁；跨模块修改时，将所有受影响测试合并到同一条 Maven 命令。快速门禁使用模拟依赖，不要求启动前端或调用真实模型。`src/test/resources/application-dev.properties` 仅向测试提供合成的签名和加密配置；生产启动仍要求独立环境变量。

## Integration Regression

知识任务 Agent 的测试复用真实 ReactAgent 框架及临时 PostgreSQL 数据库，使用可控模型返回验证工具调用流程，模拟检索、对象存储和异步解析等外部依赖。它与真实供应商模型效果评测是不同的验证范围。

`KnowledgeTaskIntegrationTest` 覆盖：

- 跨文档读取、不同问题的补充检索、重复调用复用和引用累计。
- Markdown / Word 报告生成、伪造引用拒绝和跨用户访问限制。
- 报告预览与确认、内容版本绑定、凭据过期或取消、写权限变化。
- 并发确认只创建一份文档，失败上传的补偿与重试对象隔离。
- 模型、工具与估算用量预算，任务总超时及提前取消。
- 空闲模型流取消、部分步骤和报告保留、未登录请求拒绝。

运行前需满足：

- 本机可以访问 `localhost:5433` 的 PostgreSQL，安装 `vector` 扩展所需组件；根目录 Compose 使用 `pgvector/pgvector:pg16`。
- 当前测试代码使用 `root / 123456` 连接 `postgres` 管理库，账号必须能够创建、连接和删除临时数据库，执行迁移所需扩展操作。
- 测试创建唯一命名的临时数据库，正常结束后关闭连接并删除。请在开发环境运行。
- Maven 依赖已准备或可以下载，不需要真实模型 API Key。

从宿主机项目根目录执行：

```powershell
docker compose up -d postgres
mvn "-Dtest=KnowledgeTaskIntegrationTest,FlywayMigrationTest" test
```

以上地址是宿主机地址。直接在后端容器中执行时，`localhost:5433` 不会指向 PostgreSQL 容器，需要为测试单独配置连接环境。`FlywayMigrationTest` 的环境说明也不自动改变其 [GATE.md](global/database-migration/GATE.md) 中的 `draft` 状态。

需要更广泛的单元及 Assistant 回归时，可执行：

```powershell
mvn "-Dtest=Assistant*Test,KnowledgeTaskIntegrationTest,FlywayMigrationTest" test
```

`mvn test` 会运行更多依赖 Spring 上下文及基础设施的测试，应先核对各测试的数据库和模型配置。前端构建、浏览器交互以及真实模型任务验证单独执行，不作为快速 Harness 测试的一部分。项目整体启动和能力说明见 [根 README](../README.md)，Agent 的实现范围见 [第一阶段](../docs/KNOWLEDGE_AGENT_PHASE1.md) 和 [第二阶段](../docs/KNOWLEDGE_AGENT_PHASE2.md)。

## Harness Test Shape

我将快速门禁保持为聚焦业务行为的后端测试：

- 不启动前端，不依赖截图判断结果。
- 除非门禁明确说明环境，不依赖真实数据库、Docker 或外部模型服务。
- 对仓储、模型调用和外部服务使用模拟依赖。
- 从核心服务或业务用例入口验证返回值和必要副作用。
- 正常路径确认状态落库、调用顺序或结果；异常路径确认操作被拒绝，且没有越权写入、重复文档或错误状态更新。
