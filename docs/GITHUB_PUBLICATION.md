# GitHub 发布前配置与文件检查

这份说明记录公开源码与私有运行配置的边界。仓库只保存可复用的代码和示例，实际凭据由部署环境提供。

## 公开配置

- `.env.example`：变量名和空的敏感字段，不包含可直接使用的密码或密钥。
- `scripts/setup-local.ps1`：为新环境生成独立随机值，写入私有 `.env`，拒绝覆盖已有文件且不输出密钥。
- `docker-compose.override.example.yml`：可选 MinIO 源码构建示例；准备资源后再复制为本机覆盖文件。
- `docker-compose.yml`：从环境读取凭据；必要变量为空时拒绝启动。
- `.dockerignore`：避免本机凭据、备份和验证资料进入常规 Docker 构建上下文。

`.env`、`docker-compose.override.yml`、`.tools/`、自动分析报告、README副本和私有备份已被忽略；根目录 `output/` 与 `tmp/` 中的个人导出和临时预览也不进入 Git 或 Docker 构建上下文。保留 `.env.example`，不要将整个环境文件类别误当成需要删除的示例。

## 首次运行

在 PowerShell 项目根目录执行：

```powershell
.\scripts\setup-local.ps1
```

如果需要创建第一个管理员，在私有 `.env` 中设置 `JOKER_RAG_DEV_ADMIN_ENABLED=true`，然后启动服务。初始密码只从本机文件读取，新管理员首次登录需要改密。默认不开启初始化；用户名已存在时不会重置密码、资料或角色。

Compose 会读取根 `.env`，但直接使用 Maven 或 IDE 运行后端不会自动读取它。自行运行后端时应配置 `SPRING_DATASOURCE_*`、`MINIO_*` 或 `STORAGE_MINIO_*`、`JOKER_RAG_JWT_SECRET` 和 `JOKER_RAG_API_KEY_ENCRYPTION_SECRET` 等环境变量。

默认端口绑定 `127.0.0.1`，用于本地开发。需要对外提供访问时，应先配置合适的入口、认证和网络隔离，不能只把所有内部服务改为公开监听。

## 已有数据的处理

本次调整只将原有运行凭据移出公开配置，未轮换当前数据库、MinIO、签名或加密密钥；也不自动修改已初始化数据库的账号。

- 不要为已有环境直接重建 `.env`。
- JWT 签名密钥变更会使已有访问令牌失效。
- 模型主加密密钥变更必须配合密文迁移，否则已有模型连接无法解密。
- PostgreSQL 容器环境中的初始密码变量，不会自动修改数据卷里已经存在的数据库密码。
- 若旧值曾公开、被提交或实际用于公网环境，应按依赖顺序轮换；仅删除仓库中的字符串不能撤销已泄露凭据。

## 扫描实际候选文件

安装 Git 和 Python 后，在项目根目录运行：

```powershell
python scripts/check-publication.py --report .tools/security-review/publication-audit.json
```

工具检查已跟踪文件和未被忽略的新增文件，报告只记录文件名、行号和风险类别，不输出匹配密钥。没有根 Git 仓库时，使用临时 Git 元数据解析忽略规则，不会在项目根创建仓库。

检查包括：私有文件进入候选集、常见供应商令牌、私钥、固定JWT、个人绝对路径，以及候选文件是否包含本机 `.env` 中的长凭据。测试中已知的合成令牌会单独计数，不被当作实际供应商密钥。

这是启发式静态检查，不能保证发现所有秘密；它也不扫描远端、全部历史提交或忽略目录中的真实数据库数据。二进制候选和未识别格式需要人工复核。根 README 使用的 `docs/images/screenshots/*.png` 是已人工检查的页面截图，使用演示账号与模拟业务数据；不得用包含真实凭据、个人资料或私人文档的截图替换。扫描工具仍会将这些 PNG 标记为 `binary-needs-manual-review`，需结合图片内容逐张复核，不能直接将全部二进制文件加入白名单。

## 初始化并提交

先完成候选扫描，再按自己的 GitHub 仓库地址操作。首次提交前建议按需选取文件，不要直接上传整个文件夹压缩包：

```powershell
git init
python scripts/check-publication.py --report .tools/security-review/publication-audit.json
git status --short
```

根据 `git status` 添加源码、公开示例、文档和测试后，检查暂存差异，再提交。额外核对：

```powershell
git diff --cached --name-only
git diff --cached --check
```

本机查看差异时不要将含凭据的输出粘贴到公开问题、聊天或截图中。若文件之前已被跟踪，新增 `.gitignore` 不会将它移出索引；若已进入历史，还需要检查历史及轮换相关凭据。

新仓库可开启 GitHub 提供的敏感信息检测和推送保护，并使用额外扫描工具检查历史；它们不能替代候选文件复核。上述扫描工具仅执行本地检查，不会自动提交、推送或创建远程仓库。

## 代码中的测试数据

`src/test/resources/application-dev.properties` 中的签名和加密值明确标记为测试专用，仅在测试 classpath 中使用，不进入正常应用配置。测试代码中的模拟 API Key、测试用户和数据库参数用于断言或隔离开发数据库，不应复制到部署环境。

已执行的 Flyway 迁移和测试种子不在本次检查中改写，避免已有数据库校验失败。
