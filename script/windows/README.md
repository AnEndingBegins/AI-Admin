# Windows 本地启动

在项目根目录执行：

```powershell
powershell -ExecutionPolicy Bypass -File .\script\windows\start-local.ps1
```

脚本依次启动本地 MySQL、Redis 和后端；后端自动启动 MCP。已有监听服务时会复用。需要事先初始化数据库、导入 `sql/mysql` 中的基础及业务 SQL，并打包后端。脚本不自动覆盖数据库。

新建本地库时，按 [样例数据说明](../../sql/mysql/sample/README.md) 导入 ERP 和灵长类数据。两套数据都位于默认租户 `1`。

默认路径：

- JDK 11：`D:\Java\jdk-11`
- Maven 3.9.11：`D:\tools\apache-maven-3.9.11`
- MySQL：`D:\tools\mysql-8.0.40-winx64`，数据保存在其 `data` 目录
- Redis：`D:\tools\redis-7.4.11`，数据保存在实际 `redis-server.exe` 所在目录
- Python：`tools/primate-analytics-mcp/.venv/Scripts/python.exe`
- 后端：`http://127.0.0.1:48080`
- MCP：`http://127.0.0.1:18787/mcp`

当前电脑的 Windows 保留了 `8731–8830` 端口，因此本地脚本使用 `18787`。MCP 管理页的服务地址也应填写该地址。可通过 `-McpPort` 修改。

虚构样例已导入本地租户 `1`，脚本通过 `PRIMATE_TENANT_ID=1` 让 MCP 查询同一租户。可通过 `-TenantId` 改为其他已有租户。飞书密钥、模型密钥与旧会话存储在数据库中，需要在新库重新配置。

脚本启动的日志位于 `ai-admin-server/target/local-logs/`；MCP 日志位于 `tools/primate-analytics-mcp/server-error.log`。
