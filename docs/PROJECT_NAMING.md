# JOKER RAG 项目命名

我将产品展示名称统一为 **JOKER RAG**，代码、配置和部署资源采用适合各自环境的名称。以下约定便于从界面、源码和运行环境定位同一个项目。

## 命名对应关系

| 用途 | 名称 |
| --- | --- |
| 产品与页面品牌 | `JOKER RAG` |
| 项目目录建议 | `JOKER_RAG`，以本机实际检出目录为准 |
| Java 包前缀 / Maven groupId | `com.dong.jokerrag` |
| Spring Boot 启动类 | `JokerRagApplication` |
| Maven artifactId | `JOKER_RAG` |
| 当前构建产物 | `JOKER_RAG-1.0-SNAPSHOT.jar` |
| Spring 应用名 / Docker 容器前缀 | `joker-rag` |
| Compose 项目名 / 数据卷前缀 | `joker_rag` |
| PostgreSQL 数据库 | `joker_rag` |
| MinIO 文档桶 | `joker-rag-documents` |
| Elasticsearch 文档索引 | `joker_rag_document_chunks` |
| 应用配置前缀 | `jokerrag` |
| 环境变量前缀 | `JOKER_RAG_` |
| 登录刷新 Cookie | `JOKER_RAG_REFRESH_TOKEN` |

目录位置不影响包名和品牌，公开文档不要求使用某个开发者的绝对路径。

## 启动入口

从包含 `pom.xml` 和 `docker-compose.yml` 的根目录运行。基础编排：

```powershell
docker compose -f docker-compose.yml up -d --build
```

已经准备好本机覆盖配置资源时，可使用默认的 `docker compose up -d`。运行条件和两种启动方式的区别见 [Windows 启动说明](LOCAL_STARTUP_WINDOWS.md)。

## 配置与持久化资源

应用名、配置项名、数据库名和存储对象是不同层面的资源。修改产品显示名称，不会自动迁移数据库、对象桶、搜索索引、密钥或会话 Cookie。

已有环境涉及命名变更时，需要逐项检查：

- Java 包、启动类、Mapper XML 类型与测试包路径是否一致。
- 环境变量、Spring 配置前缀和容器之间的连接地址是否匹配。
- 数据库、对象存储、搜索索引和数据卷是否仍指向原有资料。
- 模型密钥加密配置是否仍能解密已保存连接。
- Cookie 和签名配置变化后，浏览器是否需要重新登录。

先备份再迁移，验证文档下载、模型连接和用户权限。不要把删除数据卷当作改名，也不要随意修改历史 Flyway 校验记录来绕过错误。

## 文档维护

源码和说明统一使用上述名称，新增文档使用相对路径。实际数据库备份、本机迁移脚本、离线目录及历史密钥留在受控环境，不作为命名说明的公开附件。

代码阅读见[项目阅读指南](PROJECT_READING_GUIDE.md)，公开文件范围建议见[文档索引](README.md)。
