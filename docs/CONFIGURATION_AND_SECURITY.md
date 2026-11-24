# 配置与安全约定

JOKER RAG 将可复用的配置模板与实际运行凭据分开管理。源码保留变量定义和示例，数据库密码、对象存储凭据、签名密钥及模型密钥由部署环境提供。完整启动步骤见 [Windows 启动说明](LOCAL_STARTUP_WINDOWS.md)。

## 配置入口

| 文件 | 用途 |
| --- | --- |
| `.env.example` | 环境变量模板，敏感字段留空 |
| `scripts/setup-local.ps1` | 为新环境生成随机凭据并写入私有 `.env`，拒绝覆盖已有文件 |
| `docker-compose.yml` | 单机服务、数据卷、端口及环境变量映射，必要凭据为空时拒绝启动 |
| `docker-compose.override.example.yml` | 可选的 MinIO 源码构建示例 |
| `src/main/resources/application.yml` | 应用基础配置与 Agent 执行限制 |
| `src/main/resources/application-dev.yml` | 开发环境的数据源、检索、存储及认证配置 |

Compose 自动读取根目录 `.env` 进行变量替换。直接使用 Maven 或 IDE 运行后端时，需要在进程环境中设置配置，不会自动加载该文件。数据库使用 `SPRING_DATASOURCE_*`，存储参数通过 `MINIO_*` 或 `STORAGE_MINIO_*` 提供，具体映射以配置文件为准。

## 凭据与账号

| 配置 | 用途与维护要求 |
| --- | --- |
| `POSTGRES_PASSWORD` | 初始化数据库凭据；已有数据卷的密码需通过数据库操作变更 |
| `MINIO_ROOT_USER`、`MINIO_ROOT_PASSWORD` | 本地对象存储凭据，Compose 将其映射为后端存储连接参数 |
| `JOKER_RAG_JWT_SECRET` | 访问令牌签名密钥；变更后已有访问令牌无法继续通过校验 |
| `JOKER_RAG_API_KEY_ENCRYPTION_SECRET` | 模型连接密钥的主加密密钥；变更前必须规划已有密文迁移 |
| `JOKER_RAG_DEV_ADMIN_*` | 可选的首次管理员初始化，默认关闭，不重置或提升已有账号 |

模型 API Key 在管理员或用户创建连接时提供，启动项目不要求设置聊天模型 API Key。后端使用 AES-256-GCM 加密保存连接密钥，查询接口只返回掩码。主加密密钥需要与数据库备份配套保管。

首次管理员由私有 `.env` 配置初始化，新增管理员通过后台创建。普通业务用户自行注册；系统管理员角色与组内 OWNER / MEMBER 权限分离。具体权限链路见 [源码阅读指南](PROJECT_READING_GUIDE.md)。

## 本地访问与持久化资源

默认端口绑定 `127.0.0.1`，用于本地开发。Elasticsearch 在当前 Compose 中关闭安全认证，对外部署前需要补充 HTTPS、入口认证和网络隔离，不能直接公开内部数据服务。

浏览器通过前端 `/api` 同源代理访问后端；Compose 内代理目标为 `http://backend:8080`。宿主机独立运行前端时，按 [前端说明](../frontend/README.md) 设置代理目标。

| 资源 | 默认名称或配置 |
| --- | --- |
| Compose 项目 / 命名数据卷前缀 | `joker_rag` |
| 容器名称前缀 | `joker-rag` |
| PostgreSQL 数据库 | `joker_rag` |
| MinIO 文档桶 | `joker-rag-documents` |
| Elasticsearch 文档索引 | `joker_rag_document_chunks` |
| 登录刷新 Cookie | `JOKER_RAG_REFRESH_TOKEN` |
| 应用配置 / 自定义环境变量前缀 | `jokerrag` / `JOKER_RAG_` |

复用已有环境时保留原 `.env` 与数据卷，升级前备份数据库和文档对象。`docker compose down` 保留命名数据卷，`docker compose down -v` 会删除它们。修改应用名称不会自动迁移数据库、存储桶、索引或已加密的模型连接。

## 源码与运行数据的边界

`.env`、本机 `docker-compose.override.yml`、`.tools/`、数据库备份、离线资源、个人导出 `output/` 和临时预览 `tmp/` 不随源码维护。`.env.example` 与 `docker-compose.override.example.yml` 是可提交的模板。

README 截图位于 `docs/images/screenshots/`，使用演示账号与模拟业务数据。更新截图、日志示例或模型返回内容时，应核对是否包含真实账号、私人文档、连接地址和凭据。

`src/test/resources/application-dev.properties` 中的合成凭据仅用于测试 classpath，不用于部署。真实凭据不应写入测试种子、日志或文档。

## 敏感信息检查

在项目根目录运行：

```powershell
python scripts/check-publication.py --report .tools/security-review/publication-audit.json
```

工具检查已跟踪文件和未被忽略的新增文件，包括常见供应商令牌、私钥、固定 JWT、个人绝对路径、私有文件，以及是否包含本机 `.env` 中的长凭据。报告只记录文件、行号与风险类别，不输出匹配内容；工具不会自动提交或推送。

扫描属于启发式检查，不覆盖全部历史提交、远端仓库或忽略目录中的运行数据。图片等二进制文件会标记为 `binary-needs-manual-review`，需要逐项复核，不能把扫描通过视为不存在秘密的保证。

若真实凭据已泄露，应轮换或撤销相关凭据，并检查提交历史；删除当前文件中的字符串或添加忽略规则不能撤销泄露。
