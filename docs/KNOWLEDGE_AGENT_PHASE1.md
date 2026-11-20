# 知识任务 Agent 第一阶段：工具调用与报告

我在现有组织知识库和个人助手基础上增加了知识任务模式，让模型根据目标选择工具、补充证据并生成可下载报告。本文件说明这部分基础能力；后续的确认入库、任务取消和预算控制见[第二阶段](KNOWLEDGE_AGENT_PHASE2.md)。

## 使用方式

1. 使用普通业务用户进入“个人助手”。
2. 选择已授权、启用且测试通过的模型，模型需要支持工具调用（Function Calling）。
3. 切换为“知识任务 Agent”，选择拥有读取权限的知识库。
4. 输入明确的分析目标，例如：

> 对比知识库中的两份实施方案，分析业务目标、实施阶段和风险。资料不足的维度请明确说明，并生成带证据引用的分析报告。

执行过程中，消息区展示实际工具名称、状态、结果摘要和耗时。完成后可下载 Markdown 或 Word；工具记录和报告入口随助手消息保存，切换页面或刷新后可以重新查看。

如果知识库只有一份相关材料，Agent 应说明缺失对象或请求补充，而不是假装完成两份方案比较。

## 工具与任务流程

当前采用单个 ReactAgent 调用多种工具，未实现多 Agent 协作。工具顺序由模型根据任务和观察结果选择，不是后端按固定顺序拼接报告。

| 工具 | 职责 | 返回范围 |
| --- | --- | --- |
| `list_documents` | 按关键词查找当前组的已就绪文档 | 每次最多30份，支持分页 |
| `search_knowledge` | 围绕不同问题补充知识证据 | 复用现有检索，单次最多6条，片段长度有上限 |
| `read_document_section` | 阅读指定文档的连续片段 | 每次1至4段，仅当前组 READY 文档 |
| `create_report_draft` | 根据已读取的证据生成私人报告 | 每轮最多一份，正文和标题长度有限制 |

典型任务为“查找对象 → 阅读各文档 → 对缺失维度补充检索 → 组织分析 → 生成报告”。模型可选择不同顺序和调用次数。相同工具及参数的成功结果在本轮复用；服务端用户、会话和组上下文不会由模型输入覆盖。

## 证据与报告

工具返回的资料包含文档ID、片段ID、片段位置、文件名和证据文本。证据按片段累计并去重，本轮保留数量有上限。

报告引用使用 `[E片段ID]`，例如片段ID为123时写作 `[E123]`。生成前由服务端检查：

- 至少有一处符合格式的引用。
- 引用编号来自本轮实际读取的证据。
- 引用来源仍属于当前组、文档处于 READY 且未删除。

报告正文与证据保存在 PostgreSQL。下载 Markdown 时返回保存的正文；下载 Word 时生成基础段落格式，复杂 Markdown 表格保留为文本。

编号校验能拒绝伪造来源，不能自动证明每条结论都由引用充分支持。报告始终作为分析草稿，由用户核对后使用。

## 执行记录与前端

SSE 的 `tool` 事件提供步骤开始、完成或失败状态。前端只显示工具行为和结果摘要，不显示模型内部思维链。

完成消息的 `structuredPayload` 保存 `citations`、`steps` 和 `reports`；第二阶段还会关联持久化任务状态。重复请求通过原有请求编号机制返回已保存结果，避免再次执行已完成轮次。

报告归创建者所有，下载时校验当前账号、会话和知识库读取权限。离开知识库后不能继续通过私人报告入口绕过权限读取。

## 与现有模式的关系

| 模式 | 适用任务 |
| --- | --- |
| `CHAT` | 普通多轮对话 |
| `KB_SEARCH` | 对当前知识库做一次检索后回答 |
| `AGENT` | 多步阅读、跨文档分析、补充证据与报告生成 |

AGENT 保留本轮完整的助手/工具消息对，使后续模型调用能使用前几步观察结果；不能在每一步只保留最后一次工具返回。

## 代码入口

路径均相对于项目根目录：

- `src/main/java/com/dong/jokerrag/assistant/agent/AssistantReactAgentFactory.java`：按模式注册工具。
- `src/main/java/com/dong/jokerrag/assistant/agent/AssistantAgentFacade.java`：模型、Agent 和回复处理。
- `src/main/java/com/dong/jokerrag/assistant/agent/KnowledgeTaskContext.java`：本轮身份、证据和步骤。
- `src/main/java/com/dong/jokerrag/assistant/agent/KnowledgeTaskTools.java`：四个知识工具。
- `src/main/java/com/dong/jokerrag/assistant/service/KnowledgeReportService.java`：报告存储和下载。
- `frontend/src/components/assistant/AgentExecutionPanel.vue`：执行记录和报告入口。

## 迁移与验证

V19 的 `V19__add_knowledge_agent_reports.sql` 扩展 AGENT 消息模式，并增加 `assistant_reports`。现有文档和会话无需重建；当前仓库的完整迁移范围已到 V20。

验证入口为 `src/test/java/com/dong/jokerrag/assistant/KnowledgeTaskIntegrationTest.java`，测试条件见 [Harness README](../harness/README.md)。可控模型测试覆盖真实 ReactAgent 工具回路、补充检索、重复调用复用、引用校验、导出和权限隔离。真实模型任务另行验证，不用模拟测试替代生成质量评估。

2026年11月18日完成第一阶段时的验证记录：448项后端测试中447项通过、1项跳过；前端构建和7种窗口尺寸验证通过。一次真实模型任务自主执行5步工具调用，报告下载、消息保存和请求重放通过。这是当时的功能验收样例，不是当前重新运行的结果，也不是任务成功率或性能基准。

## 当前范围

第一阶段负责生成草稿，不自动写入知识库。当前代码已在[第二阶段](KNOWLEDGE_AGENT_PHASE2.md)增加预览确认入库、显式取消、任务总时限和调用预算。

正在执行任务的检查点自动恢复、服务重启后续跑以及分布式任务调度尚未实现。完整文档入口见[文档索引](README.md)。
