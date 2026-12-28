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
