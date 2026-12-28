# AI-Admin ERP 接入

ERP 管理后台接口从当前租户已审核的销售出库单和仓库库存取数。浏览器只调用 Java ERP，FastAPI 地址由后端配置。查询任务需要与提交时相同的租户和用户。接口使用已有的 `erp:stock:query` 和 `erp:sale-out:query` 权限，任务归属在 ERP 的 Redis 中保留 7 天。

## 运行

先启动本目录的 [预测服务](README.md)，再从仓库根目录打包服务端。标准构建包含 ERP。启用 `erp` Maven profile 可以另外输出 `yudao-server-erp.jar`。

```powershell
mvn -pl ai-admin-server -am -DskipTests package
powershell -ExecutionPolicy Bypass -File .\script\windows\start-local.ps1
```

启动前让 Java ERP 使用已有 ERP 销售和库存表的业务数据源，执行 [日历表迁移](../../sql/mysql/upgrade/2026-12-28-erp-forecast-calendar.sql) 和 [可售与促销计划表迁移](../../sql/mysql/upgrade/2026-12-29-erp-forecast-day-context.sql)，并配置应用现有的 Redis。设置 `yudao.erp.forecast.enabled=true`，并通过 `yudao.erp.forecast.url` 指定内网地址。同机部署可用 `http://127.0.0.1:18765`。业务日界线默认使用 `Asia/Shanghai`，可用 `yudao.erp.forecast.zone` 修改。

## 提交和轮询

后台入口是 **ERP 系统 → 库存管理 → 智能补货**。选择仓库和商品后可调整提前期、最小起订量、预测天数和目标服务水平。提交后页面轮询任务状态，展示安全库存、建议补货量和逐日销量预测。每日预测上界使用该次任务的服务水平，例如 99% 显示 P99。计算区展示提前期累计需求分位数、净需求和按起订量及采购倍数取整的过程。

新的数据库环境可应用 [菜单升级脚本](../../sql/mysql/upgrade/2026-12-27-erp-smart-replenishment-menu.sql)。普通角色需有该菜单和原有的库存查询、销售出库查询权限。

使用现有的 ERP 登录凭据和租户请求头。默认管理接口前缀是 `/admin-api`。提交示例中的编号替换为业务库中的仓库和产品编号。

```http
POST /admin-api/erp/forecast/tasks
Content-Type: application/json
Idempotency-Key: repl-batch-001
```

```json
{
  "warehouseId": 3001,
  "historyDays": 180,
  "horizon": 30,
  "items": [
    {
      "productId": 4001,
      "leadTime": 7,
      "moq": 12,
      "orderMultiple": 6,
      "serviceLevel": 0.95,
      "inTransitQty": 2
    }
  ]
}
```

`historyDays` 和 `horizon` 分别默认 365 和 30。`historyDays` 是训练窗口上限，`autoSelect` 默认启用，传 `false` 可使用固定回看范围的 StatsForecast。每次提交一个仓库，包含 1 至 50 个产品。每个产品的 `leadTime` 为必填，`moq` 默认 1。ERP 的采购订单明细没有收货仓及预计到货日，`inTransitQty` 可由调用方传入在提前期内确认可到货的数量，省略时按 0 计算。

1. 提交后从 ERP 标准响应的 `data.taskId` 取任务编号。批次重试可复用自定义 `Idempotency-Key`。库存或销售快照变化后，应使用新键。
2. 每隔 1 至 3 秒读取 `GET /admin-api/erp/forecast/tasks/{taskId}`，查看 `data.status`。状态包括 `queued`、`running`、`succeeded`、`failed` 和 `timed_out`。
3. 任务完成后用 `GET /admin-api/erp/forecast/tasks/{taskId}/result` 读取 `data.series[]`。其中包含 `forecast`、`backtest`、`replenishment` 和 SKU 的降级说明。每条 `sku` 是 ERP 产品 ID 的字符串，`warehouse` 是 ERP 仓库 ID 的字符串。建议采购量由 ERP 业务人员或后续采购流程处理。

## 取数口径

- 销量按 `erp_sale_out.out_time` 和 `erp_sale_out_items` 汇总，只读取已审核且未删除的记录。退货是独立的库存流转。日销量反映已出库的客户需求，不冲减退货发生日的销量。
- 历史截止业务时区的昨日。每条序列从窗口内首个销售出库日开始，无出库的日期按零出库计入。历史断货标记缺失时，零出库只表示当天没有记录到发货。
- 库存来自 `erp_stock.count` 的当前账面量，仓库内无记录时按 0 处理。原型按整数件处理，负数库存和小数单位会返回校验错误。预留和当天已出库数量需要按业务约定纳入可用库存口径。
- 批次所有产品都没有符合条件的销售出库时返回数据不足。部分产品无历史时，其余产品仍能提交。接口读取 ERP 业务数据，并在 Redis 中登记任务归属。

## 日历与自动选模

日历按租户、仓库、商品、日期匹配。一条记录可以同时标记促销和节假日，未登记日期两项均视为 0。历史活动和预测日起至预测期或采购提前期末的计划活动都会送入服务。

运营日历 CSV 的列为 `warehouse_id,product_id,date,event_name,promo_flag,holiday_flag`，日期用 `YYYY-MM-DD`，标记用 0 或 1。年度零售演示数据的历史标记来自生成数据时保留的活动字段，可与 [未来日历示例](examples/forecast-calendar.csv) 一并导入。示例只为有对应情景的商品登记选定节日。春节日期见[香港天文台 2027 年 2 月历](https://www.hko.gov.hk/en/gts/astron2027/files/2027cal02.pdf)。

```powershell
python tools/erp-forecast/examples/import_erp_forecast_calendar.py --tenant 1 --daily-sales path/to/daily-sales.csv --calendar tools/erp-forecast/examples/forecast-calendar.csv --output import-calendar.sql
```

先执行建表迁移，再对 ERP 数据库执行生成的 SQL。已有的同租户、仓库、商品、日期记录保留原值。导入时使用该租户的 ERP 商品和仓库 ID。回测将登记的历史活动视为当时已知的计划，公开交易样本保留原有日历缺失状态。

默认对每个商品和仓库比较 180 天和 365 天训练窗口、适合该销量序列的统计模型、LightGBM 和近期 28 天加权平均。较早的验证窗口用来选出绝对误差最小的组合，较新的滚动窗口用来报告 WAPE、MASE 和偏差。最终用选中的模型及回看天数训练至昨日。返回的 `selection` 记录模型、回看上限和实际训练日数，`calendar` 记录未来活动和模型是否接收活动特征。活动日回测只统计留出窗口命中的已登记活动日。

## 预测输入与选模依据

智能补货默认启用增强输入。需要对照时，ERP 请求传 `enhancedFeatures: false`。普通数据同样可以提交，未提供的可售时长视为未知。

- `available_minutes` 是已核实的历史日可售分钟数，范围为 0 到 1440。低于 `min_available_minutes`（默认 720）的当天实销量不作为完整需求样本，不参与回测误差，训练缺口用此前可用销量中位数填补。
- `discount_rate` 是计划降价比例，例如 0.20 表示降价 20%。`promo_phase` 支持 `preview`（预热）、`peak`（爆发）、`encore`（返场）。填任一项时须提供 `known_at`。预测和回测只使用在对应起点前已经知道的活动计划。
- 增强 LightGBM 测试近 7、14、28 天滚动均值。同一任务至少有两个合格的同仓、同类商品时，还比较共享模型。ERP 商品分类从主数据获取。调用方可提供 `items[].channel` 以按渠道隔离共享训练，历史销量仍是该仓商品汇总口径。
- `selectionTarget` 默认为 `daily`，按逐日绝对误差选模。可选 `lead_time`，按各商品自己的采购提前期比较累计销量的绝对误差。

可售和促销 CSV 列为 `warehouse_id,product_id,date,available_minutes,discount_rate,promo_phase,known_at`。将已经核对的运营数据转换为 SQL 后导入。已有的同租户、仓库、商品、日期记录保留原值。

```powershell
python tools/erp-forecast/examples/import_erp_day_context.py day-context.csv import-context.sql --tenant 1
```

可直接导入的全年样例及来源见[样例数据说明](../../sql/mysql/sample/README.md#erp-预测全年样例)。

## 本机演示数据

本机 MySQL 的 `ruoyi-vue-pro-jdk8` 库已初始化 33 张 ERP 表。租户 `1` 的演示单据使用 `DEMO-` 单号和 `ERP-FORECAST-DEMO` 备注，销售单据和库存流水的创建人使用 ERP 用户编号。两座仓库编号为 `9420001`、`9420002`，共有 20 个产品和对应库存。原始销售覆盖 168 天，每个仓库均含规律、周期和间歇销量。

[演示数据生成器](examples/make_erp_mysql_demo.py) 从项目的 ERP 测试结构生成 MySQL DDL，以及单事务的演示数据脚本和两个仓库的 API 请求 JSON。

```powershell
& .\.venv\Scripts\python.exe examples/make_erp_mysql_demo.py data/mysql-demo
```

生成目录内的 `schema.sql` 只建不存在的表，`seed.sql` 使用固定的演示 ID。仅向确认未插入过这批演示数据的本地库导入一次。检查导入工具遇到 SQL 错误时会停止执行。生成的 `manifest.json` 记录应有的行数和日期范围。

## 联调

H2 测试可在任意机器重复运行。MySQL 演示测试读取已导入的真实 MySQL 表，并向运行中的 FastAPI 提交两座演示仓的任务。MySQL 测试不会初始化或清空数据库。设置 `ERP_DEMO_MYSQL_URL`、`ERP_DEMO_MYSQL_USER` 和 `ERP_DEMO_MYSQL_PASSWORD` 后，运行下列第二条命令。使用已有 MySQL 配置并避免将密码写入命令历史。结果写到 `data/mysql-demo/forecast-results.json`。

```powershell
mvn -pl ai-admin-module-erp -am '-Dtest=ErpForecastIntegrationTest' '-Dsurefire.failIfNoSpecifiedTests=false' '-Derp.forecast.live-url=http://127.0.0.1:18765' test
mvn -pl ai-admin-module-erp -am '-Dtest=ErpForecastMysqlDemoTest' '-Dsurefire.failIfNoSpecifiedTests=false' '-Derp.forecast.live-url=http://127.0.0.1:18765' '-Derp.forecast.demo-dir=E:/AI-Admin/tools/erp-forecast/data/mysql-demo' test
```
