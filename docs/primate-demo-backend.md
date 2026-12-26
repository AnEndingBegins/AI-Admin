# 灵长类繁育托管演示模块

## 集成方式

模块 `ai-admin-module-primate` 已加入 Maven reactor 和 server。`POST /api/sso/login` 适配现有账号密码认证并返回其 JWT 与安全用户摘要；不会复制密码存储或签发第二种 token。灵长类 API 使用 `/api/biz/primate/**`，`BizAccessInterceptor` 在 Spring Security JWT 认证后检查 `sso_user_biz_rel`，控制器权限表达式查询业务域自己的角色菜单。

Vue 管理端侧栏由平台 `system_menu` 生成，因此还需要执行 `sql/mysql/upgrade/2026-12-24-primate-admin-menu.sql`。动物档案页为 `frontend/admin-vue3/src/views/primate/animal/index.vue`，菜单授权给现有 `super_admin` 角色。

多租户授权需要同时配置平台套餐和业务 SSO。对已有数据库先执行一次 `2026-12-24-primate-tenant-permission-index.sql`，再执行可重复运行的 `2026-12-24-primate-tenant-permissions.sql`。后者为分配了“动物管理专项”套餐的租户复制灵长类权限菜单，创建租户私有 `primate_admin` 角色，并把该租户平台 `tenant_admin` 角色用户授予 `primate` 业务访问权。新增 Animal 套餐租户后再次运行权限同步 SQL，即可完成初始化。新建数据库直接使用 `2026-12-24-primate-demo.sql` 中已按租户隔离的唯一键，然后运行权限同步 SQL。

系统角色菜单现作为灵长类操作权限的唯一维护入口。`PermissionServiceImpl` 在角色菜单或用户角色变更后发布事件，灵长类模块按 `system_menu.permission` 同步 `sso_role_menu_rel`、`sso_user_role_rel` 和 `sso_user_biz_rel`；后端启动时也会回填已有菜单分配。操作按钮权限位于各灵长类菜单下，可在“系统管理 - 角色管理 - 菜单权限”中逐项勾选。业务 API 仍在服务端校验同步后的 SSO 权限。

## 数据与扩展边界

执行 `sql/mysql/upgrade/2026-12-24-primate-demo.sql` 创建本模块表。动物、栏舍、客户、协议为单表；繁育、健康、休药、审计为预留流水表。动态表名配置通过 `primate.sharding.enabled=true` 开启，默认关闭；开启前要按月份创建表并实现跨月查询归并与历史迁移。`MonthlyTableNameStrategy` 从事件日期选择 `表名_yyyyMM`。

## 虚构演示数据

执行 `sql/mysql/upgrade/2026-12-25-primate-sample-data.sql` 可导入虚构猴只档案、寄养协议、繁育、健康、疫苗、实验分配/回收、销售与实验出库、库存流水和审批数据。样例使用 `DEMO` 或“演示数据”标记；脚本可重复执行，不会重复插入样例记录。

脚本默认写入租户 `173`，与当前 MCP 默认 `PRIMATE_TENANT_ID=173` 对齐。部署租户 ID 不同时，执行前修改脚本顶部 `@demo_tenant_id`，并把 MCP `PRIMATE_TENANT_ID` 设为相同值。样例经办用户 ID 使用 `1`。本模块流水分表默认关闭；若开启分表，需要另行准备按月表。

建议导入顺序：先执行 `2026-12-24-primate-demo.sql` 建表，再执行菜单与租户权限脚本，最后执行 `2026-12-25-primate-sample-data.sql`。

## 已实现

- `primate` / `ecommerce` 业务域枚举，以及动物状态、权属、审批、休药期枚举。
- 动物档案 CRUD、栏舍笼位/隔离/转笼历史、寄养协议与费用台账、客户与动物绑定。
- 繁育事件登记、两代血缘近交检查结果持久化、幼仔档案父母关联、审批记录。
- 巡栏/诊疗/接种计划与执行、用药休药截止计算、物料库存与出入库流水。
- 实验分配/回收，销售与实验出库申请及审批，出库前复核寄养权属和休药期。
- 按耳标一猴一档聚合，动物档案创建/更新/删除、转笼、繁育、兽医、实验和出库写操作审计。
- 业务域授权列表与菜单树查询；登录继续走已有平台 JWT 登录接口。

## 当前限制

- 完整流程目前是演示级实现，异常仍使用平台统一异常处理，尚未补充专用业务错误码与精细字段校验。
- `BreedingRule` 覆盖自交、直系亲子与全同胞两代关系；没有遗传系数/多代共同祖先的复杂近交系数计算。
- 用药会在同名库存物料存在时扣减 1 个库存单位；实际剂量与包装单位换算尚未建模。
- 岗位范围由动物档案 `assigned_user_id` 实现单用户负责范围；复杂的多人岗位/区域授权未建模。
- 月分表默认关闭；开启前必须按月份建表并实现跨月档案归并查询，逻辑主表不会自动复制成月表。

## 新增业务域

1. 在 `BizCodeEnum` 增加稳定的小写业务编码。
2. 新增 `biz.<domain>` 包和 Maven 模块，或在 server 模块依赖其模块；业务表用自己的前缀并在每张表保存 `biz_code`。
3. 为角色、菜单、角色菜单、用户角色和用户业务授权写入该 `biz_code` 的初始化记录；角色不跨域复用。
4. API 统一放在 `/api/biz/{biz_code}/...`，新增 `@PreAuthorize` 权限键，并确认用户业务授权拦截器覆盖。
5. 基础表保持单表；只有流水量成为实际瓶颈时再启用按月表名映射和跨月查询。

## 构建

在仓库根目录执行 `mvn -pl ai-admin-module-primate -am -DskipTests package`。
