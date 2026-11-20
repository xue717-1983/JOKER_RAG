# JOKER RAG Frontend

这是我为 JOKER RAG 独立开发的 Web 前端，使用 Vue 3、TypeScript、Vite 和 Pinia，实现知识库管理、文档问答、个人助手与管理员工作台。页面采用统一的蓝灰色主题，并针对桌面和窄屏调整布局。

项目功能、后端和单机部署入口见 [根 README](../README.md)。

## 功能页面

| 页面 | 路由 | 主要功能 |
| --- | --- | --- |
| 登录 / 注册 | `/login`、`/register` | 账号登录、业务用户注册、角色跳转 |
| 账号安全 | `/account/security` | 修改密码、首次登录改密 |
| 我的组 | `/groups` | 创建组、加入申请、邀请与成员管理 |
| 文档中心 | `/documents` | 文档上传、状态筛选、预览、失败重试、原文件下载及引用记录定位 |
| 知识问答 | `/qa` | 知识库问答、引用证据和个人历史记录 |
| 个人助手 | `/assistant` | 会话历史、流式回复、模型与个人指令选择、知识任务 Agent |
| AI 设置 | `/ai-settings` | 私人模型连接、模型目录、个人指令与用量 |
| 管理工作台 | `/admin/overview` | 账号概览和管理入口 |
| 用户管理 | `/admin/users` | 用户状态、密码重置、添加管理员 |
| 用户详情 | `/admin/users/:userId` | 账号资料、状态和安全信息 |
| 模型治理 | `/admin/model-governance` | 平台模型连接、授权、场景路由和调用记录 |

普通用户和管理员分别进入对应工作区。前端路由和按钮控制可见范围，实际身份、组权限和写操作权限仍由后端校验。

## 个人助手与知识任务 Agent

个人助手提供三个模式：

- **仅对话（CHAT）**：普通多轮对话，复用会话上下文与短期记忆。
- **知识库检索（KB_SEARCH）**：针对所选知识库获取证据后回答。
- **知识任务 Agent（AGENT）**：模型按任务需要查找文档、补充检索、读取片段并生成报告，需要模型支持工具调用。

知识任务执行时，通过 SSE 接收文本增量和 `tool` 事件，展示工具执行名称、状态、结果摘要与耗时。完成后的执行记录、引用和报告入口随会话保存；任务状态和用量通过独立接口读取。

报告支持 Markdown / Word 下载。创建者同时拥有所选知识库 OWNER 权限时，可以点击“保存到知识库”，预览目标、文件名和完整内容后确认入库。前端提交服务端生成的确认凭据与内容摘要，显示入库文档链接；暂不入库、过期或权限不足不会自动写入。

输入区和任务状态区均支持停止任务。取消、超时、预算耗尽或失败后，可查看已保存的步骤和报告。用量区展示的是预算估算，非供应商计费 Token。后端限制、幂等机制与当前边界见 [Agent 执行控制说明](../docs/KNOWLEDGE_AGENT_PHASE2.md)。

## 开发命令

本地开发使用 Node.js 22.12+ 和 npm。先启动后端及其依赖，再在 `frontend` 目录执行：

```powershell
npm install
$env:VITE_DEV_PROXY_TARGET = 'http://localhost:18080'
npm run dev -- --host 0.0.0.0 --port 5173
```

浏览器打开 `http://localhost:5173`。这里的 `18080` 对应根目录 Docker Compose 映射到宿主机的后端端口；如果后端直接在宿主机默认端口 `8080` 运行，可将代理目标改为 `http://localhost:8080`。

检查 TypeScript 并构建：

```powershell
npm run build
```

本地预览构建结果：

```powershell
npm run preview
```

`preview` 用于检查构建产物。需要登录、SSE 或文件下载等完整交互时，必须同时配置 `/api` 到后端的代理；开发服务器配置不等于生产静态资源部署配置。

也可以从项目根目录使用当前单机 Compose 环境：

```powershell
docker compose up -d
docker compose exec -T frontend npm run build
```

首次启动前需按 [根 README](../README.md) 准备镜像、模型及本机覆盖配置所依赖的资源。

## API 与代理配置

| 变量 | 默认值 | 用途 |
| --- | --- | --- |
| `VITE_API_BASE_URL` | `/api` | 浏览器请求的同源 API 前缀 |
| `VITE_DEV_PROXY_TARGET` | `http://localhost:8080` | Vite 开发服务器转发请求的后端地址 |

不同运行方式对应的代理目标：

- 前端、后端都在宿主机：使用实际后端地址，默认 `http://localhost:8080`。
- 前端在宿主机，后端使用根目录 Compose：`http://localhost:18080`。
- 前后端都在 Compose：`http://backend:8080`，由编排文件提供。

保持浏览器请求走 `/api`，由 Vite 代理到后端。将浏览器 API 前缀改成另一个端口可能触发跨域，容器内的 `localhost` 也不能代替后端服务名。

`/api/qa/ask` 配置单独的长请求代理超时；个人助手使用 SSE 接收流式事件。静态资源正式部署时，需要另外设置同源 API 转发、SPA 路由回退及适合流式请求的超时和缓冲策略。

修改 `VITE_API_BASE_URL` 后重新启动开发服务器或重新构建；不要在 `VITE_*` 中放模型密钥，浏览器可读的配置不能保存服务端凭据。

## 目录结构

```text
src/
├─ api/                    # 登录、知识库、文档、助手和管理员接口
├─ assets/                 # 页面和共享样式
├─ components/
│  ├─ layout/              # 工作台、导航和标题组件
│  ├─ assistant/           # 会话、工具记录、任务状态和报告确认
│  └─ auth/                # 认证页面布局
├─ constants/              # 超时等共享常量
├─ pages/                  # 认证、账号、组、文档、问答、助手、AI设置和管理页面
├─ router/                 # 页面路由与登录/角色守卫
├─ stores/                 # Pinia 身份及组上下文
├─ types/                  # 请求、流式事件和业务类型
└─ utils/                  # 日期、请求编号和文档链接等工具
```

## 验证范围

- `npm run build`：执行 `vue-tsc -b` 和 Vite 构建，检查类型与构建结果。
- 浏览器交互验证：关注桌面/手机布局、流式输出、会话恢复、报告下载、确认入库、取消和异常状态。
- 权限及数据一致性：由后端测试验证，入口见 [Harness README](../harness/README.md)。

当前 `package.json` 没有独立的前端单元测试或 E2E 测试脚本。构建通过不能替代浏览器交互和后端权限验证；任务状态持久化也不代表服务重启后能自动续跑。
