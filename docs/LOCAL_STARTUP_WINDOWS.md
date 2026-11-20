# Windows 单机启动与排查

我使用 Docker Compose 在一台 Windows 开发机上运行前端、后端、PostgreSQL / pgvector、Elasticsearch、MinIO 和 Ollama。本文件说明仓库中的实际启动方式；命令从项目根目录执行，资源路径按自己的机器设置。

项目功能见[根 README](../README.md)，Agent 使用与限制见[第一阶段](KNOWLEDGE_AGENT_PHASE1.md)和[第二阶段](KNOWLEDGE_AGENT_PHASE2.md)。

## 1. 前置条件

- Docker Desktop 已启动，能够运行 Linux 容器，并可使用 Docker Compose。
- 能获取编排引用的镜像、Elasticsearch IK 插件和 Ollama Embedding 模型；或者提前准备对应离线资源。
- 使用 Docker 运行项目时，不需要在宿主机额外安装 JDK 或 Go。
- 只有使用 MinIO 源码解压脚本时才需要宿主机 Python；Go 编译在 Docker 内执行。

先生成私有本机凭据（已有 `.env` 时不要重建）：

```powershell
.\scripts\setup-local.ps1
```

也可从 `.env.example` 复制并填入独立随机值。`.env` 已被 Git 和 Docker 构建上下文忽略；Compose 使用它进行变量替换。脚本不会覆盖旧文件，避免更换加密密钥后无法读取已有模型连接。

再检查：

```powershell
docker info
docker compose version
docker compose config --quiet
```

`docker compose config` 检查的是合并后的配置，不代表镜像和构建资源已经准备好。

## 2. 选择启动方式

### 已准备资源的日常启动

```powershell
docker compose up -d --no-build --pull never
docker compose ps -a
```

这要求相应镜像已存在。本机的 `docker-compose.override.yml` 会自动合并，MinIO 和 Elasticsearch 使用预先准备的构建或离线资源。

### 新环境使用基础编排

```powershell
docker compose -f docker-compose.yml up -d --build
docker compose -f docker-compose.yml ps -a
```

显式指定基础文件可避免自动合并本机覆盖配置。首次启动需要获取镜像、下载构建依赖、安装 npm/Maven 依赖以及准备 Embedding 模型。基础编排指定了 MinIO 版本；若镜像不可获取，可按下文准备源码构建镜像，再使用覆盖配置。

### 本机覆盖配置的准备条件

当前覆盖配置引用：

- `.tools/minio-source-20250907`：从指定版本 ZIP 解压的 MinIO 源码。
- `docker/minio/Dockerfile.source`：多阶段构建文件。
- `docker/elasticsearch/Dockerfile.offline` 及同目录的 `analysis-ik-8.15.3.zip`：离线 IK 构建资源。
- 已存在的 Ollama 模型会跳过重复下载。

这些资源并非都包含在公开源码中，`.tools/` 已被忽略。使用覆盖配置前应先准备完整，不能直接把本机目录复制到公开仓库来替代依赖说明。

## 3. 访问地址

| 服务 | 本机地址 |
| --- | --- |
| 应用登录 | `http://localhost:5173/login` |
| 后端健康检查 | `http://localhost:18080/actuator/health` |
| PostgreSQL | `localhost:5433`，数据库 `joker_rag` |
| Elasticsearch | `http://localhost:9200` |
| MinIO Console | `http://localhost:9001` |
| Elasticvue | `http://localhost:8088` |
| Ollama | `http://localhost:11434` |

浏览器通过前端 `/api` 同源访问；Compose 中 Vite 代理目标为 `http://backend:8080`。在宿主机单独启动前端时应改用后端映射地址，见[前端说明](../frontend/README.md)。

`ollama-model-init` 是一次性初始化任务，成功后显示 `Exited (0)` 属于正常状态。后端健康检查通过后前端才启动，首次 Maven 依赖下载可能需要较长时间。

## 4. 账号、模型和数据库

开发管理员初始化默认关闭。首次启动确实需要创建管理员时，在私有 `.env` 中启用 `JOKER_RAG_DEV_ADMIN_ENABLED=true` 并提供 `JOKER_RAG_DEV_ADMIN_PASSWORD`；新用户首次登录需改密。用户名已存在时不会重置密码或提升角色，初始化后可将该开关关闭。额外管理员由后台添加。

普通业务用户从注册页创建。管理员可在“用户管理”添加管理员，在“模型治理”配置平台连接、测试、授权和路由；普通用户可在“AI 设置”配置自己的连接。

启动无需 Chat API Key；发起真实问答或 Agent 任务前，需在应用内配置可用模型。知识任务还要求模型支持工具调用。Ollama 默认只承担 Embedding，当前模型为 `qllama/bge-small-zh-v1.5`。

Flyway 目前执行 V1 至 V20。服务启动自动校验并应用迁移，报告、任务记录和问答历史均在 PostgreSQL 中保存。

## 5. MinIO 源码构建

源码版本为 `RELEASE.2025-09-07T16-13-09Z`。准备该版本源码 ZIP 后，传入实际文件路径：

```powershell
$sourceZip = Read-Host '输入 MinIO 源码 ZIP 的完整路径'
.\scripts\build-minio.ps1 -SourceZip $sourceZip
```

脚本安全解压到 `.tools/minio-source-20250907`，再使用 `docker/minio/Dockerfile.source` 构建：

```text
joker-rag-minio-source:RELEASE.2025-09-07T16-13-09Z
```

构建阶段使用 `golang:1.24.8-alpine`，目标为 `linux/amd64`，Go 模块和编译缓存使用 BuildKit。运行镜像包含 MinIO 及用于健康检查的必要文件。

这是源码构建镜像，不是上游发布镜像的逐字节副本。源码 ZIP 没有 Git 元数据时，不能据此声称已验证上游提交号。镜像版本可检查：

```powershell
docker run --rm --network none joker-rag-minio-source:RELEASE.2025-09-07T16-13-09Z --version
```

Windows 的 MinIO `.exe` 和源码 `.zip` 都不能直接作为 Docker 镜像归档导入。

## 6. 离线资源与辅助脚本

`scripts/start-local.ps1` 接受 `-OfflineDirectory`，默认读取项目根目录的 `offline` 文件夹，也可指定实际离线资源目录。例如已将离线文件放在项目旁的 `offline` 目录：

```powershell
.\scripts\start-local.ps1 -OfflineDirectory (Resolve-Path .\offline).Path
```

该目录和资源需要自行准备；脚本还会检查和构建依赖，不等于零网络条件下的完整安装包。Maven、npm 和 Go 缺失依赖仍可能需要联网获取。

| 文件或资源 | 用途 |
| --- | --- |
| `maven-3.9.9-java21.tar` | 后端 Maven / Java 21 环境 |
| `elasticsearch-8.15.3.tar` | Elasticsearch 基础镜像 |
| `elasticvue-latest.tar` | 检索管理页面 |
| `ollama-latest.tar` | Embedding 服务 |
| `minio-source-2025-09-07.tar` | 已构建的 MinIO 镜像 |
| `embedding/models` | 预下载的 Ollama 模型文件 |

同时还需 Node、PostgreSQL / pgvector 及构建涉及的基础镜像。镜像归档由 `docker save` 生成，可使用以下示例命令导入：

```powershell
docker load --input .\offline\minio-source-2025-09-07.tar
```

离线归档、模型权重和本机缓存单独保存，不直接放入源码仓库。

## 7. 停止与数据持久化

```powershell
docker compose down
```

该命令停止服务并保留命名数据卷。`docker compose down -v` 会删除数据卷，因此不能将其用于普通重启或迁移失败排查。升级前单独备份数据库和文档对象。

## 8. 排查顺序

```powershell
docker compose ps -a
docker compose logs --tail 100 backend frontend
docker compose logs --tail 100 minio ollama elasticsearch
```

| 现象 | 优先检查 |
| --- | --- |
| 镜像拉取或构建失败 | 镜像是否存在、网络是否可达、覆盖配置引用的资源是否完整 |
| 后端长时间未就绪 | Maven 依赖、数据库健康、Flyway 校验和 Ollama 初始化 |
| `ik_max_word` 不存在 | Elasticsearch 是否使用了版本匹配的 IK 插件镜像 |
| 前端 API 失败 | 浏览器请求是否为 `/api`，Vite 代理目标是否匹配运行位置 |
| 模型不可用 | 应用内连接测试、授权、模型启用状态和场景路由 |
| 报告无法入库 | 是否本人报告、当前是否 OWNER、确认凭据是否过期或版本变化 |
| Agent 取消或预算耗尽 | 任务状态区的终止原因；不要把估算用量当作计费 Token |

不要把本机代理端口、个人路径、真实连接密钥或包含用户资料的完整日志写入公开排查文档。分享问题时只保留必要的脱敏信息。


## 公开仓库与既有环境

公开文件不再提供固定数据库、MinIO、JWT 或模型加密主密钥，缺少必要凭据时启动会失败。开发端口默认绑定 `127.0.0.1`；对外部署需要另外设计 HTTPS、反向代理及访问控制，不能直接把内部数据服务暴露出去。

Compose 自动读取 `.env`，直接运行 `mvn spring-boot:run` 不会自动读取这个文件，需在 IDE 或进程环境中设置相应变量。测试使用 `src/test/resources/application-dev.properties` 中明确标识的合成凭据，不用于部署。

已有环境不要重新生成密钥或修改数据库容器密码期望它自动更改已初始化数据库。模型加密主密钥变化前必须迁移已加密数据；签名密钥变化会要求重新登录。发布检查入口见 [GitHub 发布检查](GITHUB_PUBLICATION.md)。
