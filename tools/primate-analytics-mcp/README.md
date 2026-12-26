# 本机猴只业务统计 MCP

这个 MCP 服务只读连接本机项目 MySQL，提供猴只档案、猴只出库、实验分配与回收、药品耗材流水、繁育和健康记录的聚合统计。模型不能传 SQL；服务端只允许白名单数据集、指标、筛选字段和分组字段。

## 启动

从 IDE 或通过 `java -jar ai-admin-server/target/yudao-server.jar --spring.profiles.active=local` 启动后端即可，MCP 由后端的 Spring 生命周期组件启动。无需单独执行 MCP 启动脚本。

主服务默认会自动管理 MCP 子进程：启动主服务时，如果 `127.0.0.1:18787` 尚未监听，就启动本 MCP；主服务关闭时，只停止由主服务启动的 MCP。若端口已有服务监听，会复用现有服务，不会重复拉起。

可在 `application.yaml` 的 `yudao.ai1.mcp-process` 下设置：

- `enabled: false`：关闭自动启动
- `project-directory`：项目根目录（也可通过 `AI_MCP_PROJECT_DIRECTORY` 设置）
- `python-executable`：Python 可执行文件（也可通过 `AI_MCP_PYTHON` 设置）
- `port`：MCP 监听端口，默认 `18787`
- `tenant-id`：MCP 查询的租户；`local` 环境默认 `1`，其他环境默认 `173`，可通过 `PRIMATE_TENANT_ID` 覆盖

自动启动前需要安装 MCP Python 依赖。Windows 可用 `.venv/Scripts/python.exe`，Linux/macOS 可用 `.venv/bin/python`；未检测到项目内虚拟环境时会从 `PATH` 查找 Python。

在项目根目录执行：

```powershell
tools/primate-analytics-mcp/.venv/Scripts/python.exe tools/primate-analytics-mcp/server.py
```

默认读取 `ai-admin-server/src/main/resources/application-local.yaml` 的 MySQL 连接配置，并使用租户 `173`。可通过环境变量覆盖 `YUDao_DB_CONFIG`、`MYSQL_HOST`、`MYSQL_PORT`、`MYSQL_DATABASE`、`MYSQL_USER`、`MYSQL_PASSWORD`、`PRIMATE_TENANT_ID` 和 `MCP_PORT`。

MCP Streamable HTTP 地址：`http://127.0.0.1:18787/mcp`。服务只绑定 loopback，不对局域网或公网监听。

## 实验分配查询

`experiment_assignments` 数据集查询实验分配与回收记录，可按 `project_code` 筛选和分组，分配量使用 `assigned_at`，回收量使用 `recovered_at`。该数据集区别于 `shipments` 中的实验出库记录。

## MCP 管理页

- 传输方式：远程（Streamable HTTP）
- 服务地址：`http://127.0.0.1:18787/mcp`
- 名称：`猴只业务统计`
- 测试连接后允许 `list_primate_datasets` 和 `aggregate_primate_data`
- 在库存日报 Agent 配置中启用 MCP 并绑定该服务

猴只档案的 `created_at` 只代表档案建档时间，不能解释成实际入场时间。当前演示数据结构没有独立的猴只入场流水表；服务会在工具说明里提示这个区别。药品耗材库存流水与猴只出入场也是不同数据集。
