# Windows 本地启动

在项目根目录执行：

```powershell
powershell -ExecutionPolicy Bypass -File .\script\windows\start-local.ps1
```

脚本依次启动本地 MySQL、Redis 和 Java 后端。使用 `local` 配置启动 Java 后端时，后端也会启动 MCP、ERP 智能补货和中文向量服务。启动脚本会检查这三个服务是否就绪。智能补货和向量服务按各自的 HTTP 健康检查复用已运行实例。

首次运行需要初始化数据库、导入 [Quartz 表](../../sql/mysql/quartz.sql) 及基础业务 SQL，并打包后端。预测虚拟环境按 [ERP 预测服务说明](../../tools/erp-forecast/README.md) 安装，预测日历表按 [ERP 接入说明](../../tools/erp-forecast/ERP-INTEGRATION.md) 初始化。向量模型和运行组件可用 [向量环境安装脚本](../ai-knowledge/install-local-embedding.ps1) 准备。启动后按 [Agent 知识库与记忆配置](../ai-knowledge/README.md#配置知识库与长期记忆) 初始化当前租户。

新建本地库时，按 [样例数据说明](../../sql/mysql/sample/README.md) 导入 ERP 和灵长类数据。两套数据都位于默认租户 `1`。

默认路径：

- JDK 11：`D:\Java\jdk-11`
- Maven 3.9.11：`D:\tools\apache-maven-3.9.11`
- MySQL：`D:\tools\mysql-8.0.40-winx64`，数据保存在其 `data` 目录
- Redis：`D:\tools\redis-7.4.11`，数据保存在实际 `redis-server.exe` 所在目录
- Python：`tools/primate-analytics-mcp/.venv/Scripts/python.exe`
- 后端：`http://127.0.0.1:48080`
- MCP：`http://127.0.0.1:18787/mcp`
- ERP 智能补货：`http://127.0.0.1:18765`，使用 `tools/erp-forecast/.venv`
- AI 中文向量：`http://127.0.0.1:18766`，使用 `D:\nodejs\node.exe` 和 `E:\ERP-Forecast-Runtime\ai-embedding`

可以通过 `yudao.local-services.node-executable`、`yudao.local-services.embedding-runtime` 覆盖向量服务路径。Java 从项目内的目录启动时会自动定位项目根目录，从其他目录启动时可设置 `yudao.local-services.project-directory`。正常关闭 Java 后端时，由它启动的预测与向量子进程会一并停止。

当前电脑的 Windows 保留了 `8731–8830` 端口，因此本地脚本使用 `18787`。MCP 管理页的服务地址也应填写该地址。可通过 `-McpPort` 修改。

虚构样例已导入本地租户 `1`，脚本通过 `PRIMATE_TENANT_ID=1` 让 MCP 查询同一租户。可通过 `-TenantId` 改为其他已有租户。飞书密钥、模型密钥与旧会话存储在数据库中，需要在新库重新配置。

脚本启动的日志位于 `ai-admin-server/target/local-logs/`；MCP 日志位于 `tools/primate-analytics-mcp/server-error.log`。
