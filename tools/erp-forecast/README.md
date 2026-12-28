# ERP 销量预测与补货演示

Java ERP 通过 HTTP 提交一批 SKU 和仓库，轮询任务状态，再读取预测、补货和回测结果。服务用 SQLite 管理队列和保存结果，每次在独立进程中计算一个批次。ERP 继续负责库存主数据、采购单和审批。

## Windows 本机运行

项目虚拟环境位于本目录的 `.venv`，这台电脑的 Python 3.12 运行时和安装缓存位于 `E:\ERP-Forecast-Runtime`。从项目目录启动。

```powershell
& .\start.ps1
```

默认监听 [127.0.0.1:18765](http://127.0.0.1:18765/docs)。可在 Swagger 打开 `POST /v1/tasks`，粘贴 [示例 JSON](examples/batch.json)。也可直接用 Java 11 调试。

```powershell
java examples/ForecastErpDemo.java http://127.0.0.1:18765 examples/batch.json data/java-result.json
```

在另一台机器重建环境时，用实际安装的 Python 3.12 创建虚拟环境。如果使用本机已装的 uv，可运行以下命令，缓存和 Python 安装目录由环境变量指定。

```powershell
$env:UV_PYTHON_INSTALL_DIR = 'E:\ERP-Forecast-Runtime\python'
$env:UV_CACHE_DIR = 'E:\ERP-Forecast-Runtime\cache\uv'
$env:TEMP = 'E:\ERP-Forecast-Runtime\tmp'
$env:TMP = $env:TEMP
$uv = 'E:\ERP-Forecast-Runtime\bootstrap\bin\uv.exe'
& $uv python install 3.12 --no-bin
& $uv venv --managed-python --python 3.12 .venv
& $uv pip install --python .\.venv\Scripts\python.exe -r requirements.txt
```

## Java ERP 接口

| 请求 | 返回 |
| --- | --- |
| `GET /health` | 服务状态和默认引擎 |
| `POST /v1/tasks` | `202`、`taskId` 和 `Location` 响应头 |
| `GET /v1/tasks/{taskId}` | `queued`、`running`、`succeeded`、`failed` 或 `timed_out`。任务有结果时附 SKU 统计、下载地址和导出警告 |
| `GET /v1/tasks/{taskId}/result` | 按 SKU 和仓库返回 JSON。任务未产出结果时返回 `409` |
| `GET /v1/tasks/{taskId}/exports/{kind}` | `replenishment`、`backtest` 或 `frepple` CSV。未生成返回 `404` |

提交时用 `Content-Type: application/json`。建议把 ERP 批次 ID 放进 `Idempotency-Key`，重试同一份请求时复用该值。相同键和内容返回原任务 ID，内容变化返回 `409`。按每 1～3 秒轮询，收到 `429` 时按 `Retry-After` 等待后重试。请持久化原请求、任务 ID 和库存快照时间，并在 Java 中用 JSON 库读取 `summary`、`resultUrl` 和各 SKU 的 `status`。示例 Java 程序可直接运行，ERP 正式接入时使用自己的 HTTP 和 JSON 客户端。

本仓库的 Java ERP 已有直接读取 ERP 表并转发预测的接口。参见 [AI-Admin ERP 接入说明](ERP-INTEGRATION.md)。

批次内只要一个 SKU 产出预测即可返回 `succeeded`。SKU 单独记录 `succeeded`、`degraded` 或 `failed`。全批次没有可用预测时标记 `NO_SERIES_FORECAST`，仍可读取诊断 JSON。任务计时从启动计算进程开始。超时会终止进程并标记 `TASK_TIMEOUT`。重启后原排队任务继续执行，前次尚在运行的任务标记 `SERVICE_RESTART`。业务重跑需要新的键。

## 请求字段

请求由 `as_of`、`series` 和可选的 `options` 组成。全部日期使用 `YYYY-MM-DD`，采用 ERP 约定的业务日。约定 `as_of` 是最后一个已结算销售日，预测从次日开始。数量单位应与 ERP 的库存单位一致。

| 对象 | 字段和含义 |
| --- | --- |
| `series[]` | `sku`、`warehouse` 构成唯一键。同批次只允许一个库存快照 |
| `history[]` | `sale_date`、非负整数 `sale_qty`。可选 `promo_flag`、`holiday_flag` 默认为 0。可选 `stockout_flag` 为 1 时表示当天销量受断货影响 |
| `future_features[]` | `sale_date`、`promo_flag`、`holiday_flag`，两个标记均为 0/1。MLForecast 需要逐日提供到该 SKU 的展示天数和提前期中的较大值。节假日按销售市场提供 |
| `inventory_snapshot` | `lead_time` 为正整数日历天，`current_stock` 为当前可用库存，`moq` 默认为 1，`order_multiple` 可显式设置，`service_level` 默认 0.95 |
| 在途库存 | 可用 `in_transit_qty` 传入假定在提前期内到货的数量，或用 `receipts[]` 传入 `expected_date`、`qty`。到货日必须晚于 `as_of` 且不晚于提前期末才计入。两种输入只使用其中一种 |
| `frepple` | 可选，包含目标实例的 `item`、`location` 和 `customer` |
| `options` | `engine`、`horizon`、`run_backtest`、`export_replenishment`、`export_frepple`。省略时使用服务配置，`run_backtest` 默认 true |

日期缺口和明确断货的日期保留在时间轴上。训练值用之前的有效销量中位数填补，评估时排除这些日期。原销量、填补值和原因记录在 `cleaning`。缺少断货标记时会保留实销零值，仍可识别间歇需求。历史少或模型异常时回退到近期加权平均。没有任何有效历史时，返回 `NO_USABLE_HISTORY`。

## 模型、回测与补货

- 在 [config.yaml](config.yaml) 修改 `engine` 后重启，或提交时指定 `options.engine`。StatsForecast 根据零销量比例分类，在较早的滚动窗口上选用 AutoETS、AutoARIMA、TSB、IMAPA 或 CrostonClassic。MLForecast 用一套 LightGBM 模型训练合格的序列，输入历史滞后、星期、月份、促销与节假日。缺少预测期外生变量的 SKU 会回退到基线。参见 [StatsForecast 模型文档](https://nixtlaverse.nixtla.io/statsforecast/src/core/models.html)和 [MLForecast 外生变量文档](https://nixtlaverse.nixtla.io/mlforecast/docs/how-to-guides/exogenous_features.html)。
- 回测按日期向前滚动。模型选择、误差校准、评估使用依次向后的日期区间。报告含 WAPE、以 7 日季节朴素误差为分母的 MASE、Bias、提前期累计误差和分位数覆盖率。Bias 为 `(预测－实际)/实际`，正值表示高估。分母不足时返回 `null` 和原因。加权平均是演示基准。回测用历史记录中的促销和节假日，如果当时尚无促销计划，结果可能高估实际表现。
- 对每个 SKU，累计提前期日点预测为 `lead_time_demand`。安全库存取提前期累计需求分位数与累计点预测之差下限为零。系统优先用滚动预测累计残差，样本不足则用保持时间连续性的历史需求块估计，并标记估计方法与样本量。历史需求块可能重叠，且假定历史波动可以代表未来。默认 8 个校准窗口与 20 个样本门槛意味着通常会用历史需求块，可用更长历史和更多校准窗口评估残差方法。样本仍不足时，安全库存与建议采购量返回 `null`。`service_level` 是提前期内库存覆盖需求的目标概率。
- 净需求等于累计点预测加安全库存，再扣减可用库存和满足到货日期的在途库存。净需求不大于零时，建议量为 0。正净需求先取 `max(净需求, MOQ)`，再向上对齐订单倍数。未提供倍数时使用 MOQ，MOQ 为 0 时取 1。默认展示 30 天，内部预测至少覆盖最长提前期。这个演示计算期末累计量，采购系统做逐日到货及断货检查。

## CSV 文件

调试 CSV 可离线转换为 JSON，也可提交到本机服务。模板使用 `inventory`、`history`、`future` 三种 `row_type`。历史行允许重复提供同一份库存数据。带日期的分批在途请使用 JSON。

```powershell
& .\.venv\Scripts\python.exe -m forecast_service.csv_input examples/batch.csv --output data/from-csv.json
& .\.venv\Scripts\python.exe -m forecast_service.csv_input examples/batch.csv --engine mlforecast --frepple --submit http://127.0.0.1:18765
```

补货建议表包含 SKU、仓库、模型、净需求和建议采购量。Excel 可以直接识别其 UTF-8 编码。ERP 应根据自己的导入配置映射列名，并把空建议量当作需要复核。

Frepple 导出开启后生成 `forecastoverride.csv`，包含 `item,location,customer,start date,end date,forecastoverride`。每行覆盖一天，数量是日点预测。默认用请求中的明确映射。配置了 `frepple_default_customer` 时，可用 SKU 和仓库直接映射 `item` 与 `location`。缺少映射的序列会跳过并报告原因，重复映射时取消这份导出，以免重复覆盖。先在目标环境用 Forecast Report 导出 CSV List，对照日期格式、列名、客户和时间桶，再导入本文件并核对覆盖值。周桶及月桶要核对目标实例的聚合规则。参见 [Frepple Forecast plan](https://frepple.com/docs/current/model-reference/forecast-plan.html)。

## 配置、文件和容器部署

| 配置 | 默认与说明 |
| --- | --- |
| `engine`、`horizon`、`default_service_level` | StatsForecast、30 天、0.95 |
| `stats_regular`、`stats_intermittent`、`intermittent_zero_share` | 统计模型候选和间歇序列零销量比例阈值，默认 60% |
| `min_history`、`baseline_window`、`ml_lags` | 42 个有效日、最近 28 个有效观测、LightGBM 滞后 1/7/14/28 天 |
| `backtest_windows`、`backtest_stride`、`calibration_windows`、`min_calibration_samples` | 3 个评估窗口、间隔 14 天、8 个校准窗口、样本数至少 20 |
| `max_series`、`max_history_days`、`max_horizon`、`max_request_bytes` | 500 个组合、730 历史日、90 预测日、32 MiB 请求体。单批必须同时满足四项限制 |
| `queue_size`、`timeout_seconds`、`threads` | 最多 4 个待处理任务，每个任务最多运行 900 秒，数值计算使用 1 个线程 |
| `database`、`export_dir` | SQLite、CSV 和每个任务的 `worker.log` 位于 `data/`。相对路径以配置文件所在目录为起点 |
| `json_enabled`、`export_replenishment`、`export_frepple` | 默认 JSON 开、补货 CSV 开、Frepple CSV 关 |

可通过 `ERP_FORECAST_CONFIG` 指定其他配置文件。任务提交时保存有效配置快照。定期按演示需求备份或清理已完成的任务数据库和 CSV。清理前先停止服务。

[Dockerfile](Dockerfile) 和 [Compose 示例](compose.yaml) 配置单实例，每实例上限 2 核 CPU 和 4 GB 内存。应用通过独立容器网络运行，宿主端口只绑定 `127.0.0.1`。如果 ERP 也使用 Docker，把它接入相同私有网络后可使用 `http://erp-forecast:8000`，删除 Compose 中的宿主机端口映射。服务预期部署于同机或隔离内网，由 ERP 管理业务权限。本机 Windows 直接运行时会限制计算线程、批量大小和任务时间，内存上限由容器部署提供。实际可跑批次和时间要基于 ERP 的历史数据及同机余量测试。

```sh
docker compose up -d --build
```

开发验证可运行 `python -m pytest -q`，依赖见 [requirements-dev.txt](requirements-dev.txt)。
