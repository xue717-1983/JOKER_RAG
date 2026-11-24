# Windows 启动与排错

我使用单机 Docker Compose 运行 JOKER RAG。基础编排启动前端、后端、PostgreSQL / pgvector、Elasticsearch、MinIO、Ollama 和 Elasticvue。以下命令均在包含 `pom.xml` 与 `docker-compose.yml` 的项目根目录执行。

项目能力见 [根 README](../README.md)，环境变量与凭据管理见 [配置与安全约定](CONFIGURATION_AND_SECURITY.md)。

## 1. 环境要求

- Docker Desktop 已启动，使用 Linux 容器，并可运行 Docker Compose。
- 可获取编排引用的镜像、Elasticsearch IK 插件、Maven / npm 依赖及 Ollama Embedding 模型。
- 使用容器运行项目时，宿主机不需要额外安装 JDK、Node.js 或 Go。
- 可选的 MinIO 源码构建脚本需要宿主机 Python，Go 编译在 Docker 内执行。

先检查 Docker：

```powershell
docker info
docker compose version
```

## 2. 新环境标准启动

### 生成私有配置

仅在没有 `.env` 的新环境执行：

```powershell
.\scripts\setup-local.ps1
```

脚本生成独立随机凭据，不输出密钥，也不覆盖已有 `.env`。也可从 `.env.example` 复制并填写必要变量。已有环境应保留原配置，尤其是模型密钥加密主密钥。

若需要初始化第一个管理员，在启动前编辑私有 `.env`，将 `JOKER_RAG_DEV_ADMIN_ENABLED` 设为 `true`，核对 `JOKER_RAG_DEV_ADMIN_*` 账号信息与初始密码。初始密码由脚本生成，保存在本机文件中。初始化器不会重置已有用户的密码或提升其角色。

### 校验并启动基础编排

```powershell
docker compose -f docker-compose.yml config --quiet
docker compose -f docker-compose.yml up -d --build
docker compose -f docker-compose.yml ps -a
```

显式指定基础文件，避免自动合并依赖个人离线资源的 `docker-compose.override.yml`。配置校验通过只说明编排可解析，不代表镜像和依赖已经获取成功。

首次启动会构建带 IK 插件的 Elasticsearch 镜像，安装 Maven / npm 依赖，并下载 `qllama/bge-small-zh-v1.5` Embedding 模型。后端等待数据库、检索、存储及模型初始化完成，前端再等待后端健康检查通过。镜像或依赖获取失败时，按第 6 节排查；MinIO 镜像不可获取时可使用第 7 节的源码构建方式。

## 3. 账号与模型配置

### 管理员与业务账号

1. 打开 `http://localhost:5173/login`，使用初始化的管理员账号登录并完成首次改密。
2. 管理员可在“用户管理”中添加其他管理员；在“模型治理”中创建平台连接、测试并启用模型，配置用户授权和场景路由。
3. 普通业务用户从注册页创建账号，在“我的组”创建或加入知识库，再上传资料。
4. 普通用户也可在“个人 AI 设置”配置自己的 BYOK 连接、个人指令和模型用量查询。

管理员不自动获得业务知识库权限。报告创建者同时为目标知识库 OWNER 时，才可确认报告入库。

第一个管理员创建后，可将 `.env` 中的 `JOKER_RAG_DEV_ADMIN_ENABLED` 改回 `false`，并运行以下命令使后端应用新配置：

```powershell
docker compose -f docker-compose.yml up -d backend
```

### 发起问答与 Agent 任务

启动服务不需要聊天模型 API Key。发起真实问答或 Agent 任务前，应在应用内配置已授权、启用且测试通过的模型；Agent 模型还需支持工具调用。Ollama 默认承担 Embedding。

文档进入 READY 后，可在知识问答中检查回答与引用。在个人助手中选择“知识任务 Agent”可执行多步分析，查看工具步骤、下载报告，并在预览确认后入库。使用说明见 [工具与报告](KNOWLEDGE_AGENT_PHASE1.md) 和 [执行控制](KNOWLEDGE_AGENT_PHASE2.md)。

## 4. 访问地址与服务验证

以下为未修改端口变量时的默认地址：

| 服务 | 本机地址 |
| --- | --- |
| 应用登录 | `http://localhost:5173/login` |
| 后端健康检查 | `http://localhost:18080/actuator/health` |
| PostgreSQL | `localhost:5433`，数据库 `joker_rag` |
| Elasticsearch | `http://localhost:9200` |
| MinIO Console | `http://localhost:9001` |
| Elasticvue | `http://localhost:8088` |
| Ollama | `http://localhost:11434` |

检查服务和后端健康状态：

```powershell
docker compose -f docker-compose.yml ps -a
Invoke-RestMethod http://localhost:18080/actuator/health
docker compose -f docker-compose.yml logs --tail 100 backend frontend
```

`ollama-model-init` 是一次性初始化任务，成功后显示 `Exited (0)` 属于正常状态。后端启动时执行 Flyway 迁移，当前包含 V1 至 V20；问答历史、会话、报告与任务记录保存到 PostgreSQL。

浏览器通过前端 `/api` 同源访问后端，Compose 中 Vite 代理目标为 `http://backend:8080`。宿主机单独运行前端时，按 [前端说明](../frontend/README.md) 设置代理目标。

## 5. 日常启动、停止与数据

使用基础编排时：

```powershell
docker compose -f docker-compose.yml up -d
docker compose -f docker-compose.yml down
```

`down` 停止服务并保留命名数据卷。`down -v` 会删除数据卷，不能用于普通重启或故障排查。升级前单独备份数据库和文档对象，保留与数据库配套的模型加密主密钥。

已有环境若配置了 `docker-compose.override.yml`，应持续使用相同的文件组合管理服务；默认 `docker compose` 会自动合并该文件。资源完整且镜像已存在时可运行：

```powershell
docker compose up -d --no-build --pull never
docker compose ps -a
```

直接使用 Maven 或 IDE 启动后端时，`.env` 不会自动加载，需在进程环境中设置数据库、存储、签名与加密参数，见 [配置与安全约定](CONFIGURATION_AND_SECURITY.md)。

## 6. 常见问题

| 现象 | 优先检查 |
| --- | --- |
| 镜像拉取或构建失败 | 目标版本、网络连接、镜像源和构建依赖；MinIO 可使用源码构建备选方案 |
| 后端长时间未就绪 | Maven 下载、数据库健康、Flyway 校验、Ollama 模型初始化和后端日志 |
| `ik_max_word` 不存在 | Elasticsearch 是否使用版本匹配的 IK 插件镜像 |
| 缺少凭据导致启动失败 | `.env` 必填变量是否完整，Compose 是否从项目根目录运行 |
| 前端 API 请求失败 | 请求是否走 `/api`，代理目标是否匹配容器或宿主机运行位置 |
| 模型不可用 | 连接测试、用户授权、模型启用状态和场景路由 |
| 报告无法入库 | 是否本人报告、是否为当前 OWNER、确认凭据是否过期或版本变化 |
| Agent 任务终止 | 任务状态区的取消、超时、预算或失败原因 |

查看相关服务日志：

```powershell
docker compose -f docker-compose.yml logs --tail 100 minio ollama elasticsearch
```

采用覆盖配置时，上述命令也应使用对应的文件组合。分享诊断信息前应移除真实凭据、个人路径和业务文档内容。

## 7. 可选：MinIO 源码构建

基础编排使用 `minio/minio:RELEASE.2025-09-07T16-13-09Z`。若无法获取该镜像，可准备相同版本的源码 ZIP，通过 Docker 构建 `linux/amd64` 镜像。

### 准备并构建源码

安装宿主机 Python，准备 `RELEASE.2025-09-07T16-13-09Z` 对应源码 ZIP，然后执行：

```powershell
$sourceZip = Read-Host '输入 MinIO 源码 ZIP 的完整路径'
.\scripts\build-minio.ps1 -SourceZip $sourceZip
```

脚本校验归档路径并解压至 `.tools/minio-source-20250907`，使用 `docker/minio/Dockerfile.source` 构建，并检查镜像版本。构建依赖 Go 模块和容器基础镜像，仍可能需要联网；不要求宿主机安装 Go。

构建镜像名称为 `joker-rag-minio-source:RELEASE.2025-09-07T16-13-09Z`。它由提供的源码编译，不等同于上游发布镜像的逐字节副本。源码 ZIP 无 Git 元数据时，不据此声称已验证上游提交号。

### 选择源码镜像启动

没有本机覆盖文件时，复制示例：

```powershell
Copy-Item .\docker-compose.override.example.yml .\docker-compose.override.yml
```

已有覆盖文件时，将示例中的 MinIO 构建与健康检查配置合并到原文件，保留其他有效设置。资源准备完成后，使用默认合并方式校验和启动：

```powershell
docker compose config --quiet
docker compose up -d --build
docker compose ps -a
```

该示例只替换 MinIO 构建方式并延长后端健康检查启动宽限期；Elasticsearch 仍需获取 IK 插件。Windows 的 MinIO `.exe` 和源码 `.zip` 都不能直接作为 Docker 镜像归档导入。

## 8. 可选：离线资源

离线镜像归档、模型权重和依赖缓存需独立准备，不包含在源码仓库中。只准备镜像归档并不等于完全离线安装，缺失的 Maven、npm 或 Go 依赖仍可能需要联网。

`scripts/start-local.ps1` 面向已准备完整资源与本机覆盖配置的环境，默认读取项目根目录 `offline/`，也支持 `-OfflineDirectory`。它不是首次拉取源码后的通用启动入口。

| 文件或资源 | 用途 |
| --- | --- |
| `maven-3.9.9-java21.tar` | 后端 Maven / Java 21 环境 |
| `elasticsearch-8.15.3.tar` | Elasticsearch 基础镜像 |
| `elasticvue-latest.tar` | 检索管理页面 |
| `ollama-latest.tar` | Embedding 服务 |
| `minio-source-2025-09-07.tar` | 已构建的 MinIO 镜像 |
| `embedding/models` | 预下载的 Ollama 模型文件 |

此外还需准备 Node、PostgreSQL / pgvector 以及构建引用的基础镜像。本机覆盖配置使用 `docker/elasticsearch/Dockerfile.offline` 时，需要准备同目录的 `analysis-ik-8.15.3.zip` 并正确指定 Dockerfile；MinIO 构建需要 `.tools/minio-source-20250907`。这些路径应与本机覆盖配置一致。

镜像归档由 `docker save` 生成，例如：

```powershell
docker load --input .\offline\minio-source-2025-09-07.tar
```

资源准备完整后可运行辅助脚本：

```powershell
.\scripts\start-local.ps1 -OfflineDirectory (Resolve-Path .\offline).Path
```

该脚本只加载和检查其列出的依赖；使用前应核对脚本、覆盖配置与离线目录，避免将某一台机器的资源清单当作完整安装包。
