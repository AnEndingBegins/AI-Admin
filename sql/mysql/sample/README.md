# ERP 与灵长类业务样例

这些数据为虚构记录，默认导入租户 `1`。ERP 有两座履约仓、20 个家居与旅行收纳商品和 168 天销售历史。灵长类样例包含动物档案、栏舍、托管协议、审批和物料台账。编号、虚构机构名称和业务日期用于本地体验。

## 新数据库

仓库的 Docker Compose 部署会在 MySQL 数据卷首次初始化时按顺序导入。Windows 或外部 MySQL 部署可按以下顺序执行 SQL：

1. [系统基础表](../ruoyi-vue-pro.sql) 和 [Quartz 表](../quartz.sql)
2. [ERP 建表](03-erp-schema.sql)
3. [灵长类建表及业务域授权](../upgrade/2026-12-24-primate-demo.sql)
4. [灵长类后台菜单](../upgrade/2026-12-24-primate-admin-menu.sql)
5. [灵长类样例](../upgrade/2026-12-25-primate-sample-data.sql)
6. [ERP 样例](07-erp-sample.sql)

ERP 销售历史以首次导入日期的前一天为截止日。第二次导入会保留已生成的历史和库存。用默认租户登录后，在 ERP 库存或销售出库、灵长类动物档案中可看到数据。

维护 ERP 商品、仓库或销量样例后，可在仓库根目录运行 `python tools/erp-forecast/examples/make_erp_mysql_demo.py sql/mysql/sample --bootstrap` 重新生成建表和初始化 SQL。

## 已有旧样例的数据库

运行 [ERP 样例更新](refresh-existing-erp.sql) 和 [灵长类样例](../upgrade/2026-12-25-primate-sample-data.sql)。更新按租户和旧样例标识定位，保留主键、业务关联、已有交易日期和数量。ERP 样例保留一段固定的演示主键区间，发生冲突时应先核对数据来源。

Windows 可用 MySQL 客户端的 `SOURCE 路径.sql`，也可通过 `mysql --default-character-set=utf8mb4 -u 用户 -p 数据库` 从标准输入导入。不需要导出当前数据库或把数据库凭据提交到 Git。

## ERP 预测全年样例

[全年样例数据包](erp-forecast-annual.zip)包含租户 1 的四座仓、92 个商品、25,356 条已审核销售出库明细、库存台账、活动日历与可售时长。数据窗口固定为 2025-12-28 至 2026-12-27，供同口径复验。

在已建 ERP 业务表的演示库执行 [日历迁移](../upgrade/2026-12-28-erp-forecast-calendar.sql)、[可售与促销计划迁移](../upgrade/2026-12-29-erp-forecast-day-context.sql) 和 [菜单迁移](../upgrade/2026-12-27-erp-smart-replenishment-menu.sql)。解压后首次按 `import-erp.sql`、`import-calendar.sql`、`import-context.sql` 顺序导入。若库中已有四座编号 `9430001` 至 `9430004` 的样例仓，先核对来源，同一批已导入业务单据可直接复用。操作人员须已有 ERP 库存与销售出库查询权限。

- 英国零售日销量源自 Daqing Chen 的 **Online Retail** 数据集。按商品和日期汇总英国交易，过滤取消、退货及无效记录，并保持星期对应关系平移到演示年份。跨境活动和中式季节商品情景使用这份销量的波动形态另加标注的假设。[UCI DOI](https://doi.org/10.24432/C5BW33) · [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)
- 中国生鲜日销量从 2023 年全国大学生数学建模竞赛 C 题公开样本提取。筛选正向销售，按日汇总为整数克，并平移日期。数据包仅含处理后的商品日汇总和演示单据。[全国大学生数学建模竞赛组委会](https://www.mcm.edu.cn/html_cn/node/c74d72127066f510a5723a94b5323a26.html)
- 促销降价幅度和计划发布日期是明确标注的演示假设。可售分钟数由样例期初零库存和包内库存流水计算。日汇总 CSV 保留源日期和情景字段，包内没有公开源表的客户编号或发票编号。

可用 `import_public_retail.py` 从两份公开数据重建销售、库存和可售日记录，再用 `import_erp_forecast_calendar.py` 与 `import_erp_day_context.py` 重新生成日历与可售导入脚本。服务配置见[ERP 接入说明](../../../tools/erp-forecast/ERP-INTEGRATION.md)。
