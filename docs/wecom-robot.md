# 企业微信机器人

在企业微信群中添加群机器人并复制 Webhook 地址，然后进入管理后台的“AI Agent 平台 → 企业微信机器人”。填写名称和完整地址后保存，点击“发送测试消息”检查群内是否收到消息。

Webhook 格式为 `https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=...`。地址含有机器人的密钥，加密入库，读取配置时只返回是否配置；保存时留空会保留已有地址。请求日志对 `webhookUrl` 脱敏。每个租户单独保存配置。

打开“自动推送 Agent 回复”并保存后，该租户每条新生成且成功完成的助手正文会推送到配置群。推送保留原回复的 Markdown 表格，使用企业微信 `markdown_v2` 类型；长消息按不超过 4096 个 UTF-8 字节分段。分段消息中的长表格可能分布在多条消息中。机器人发送频率受企业微信限制，超限或发送失败会记录告警。使用支持 Markdown V2 的企业微信客户端查看表格。

消息推送只发送助手正文；停止、失败、空回复和历史消息不会自动推送。飞书与企业微信各自发送，任一发送失败不会阻止另一通道发送，也不会将会话标记为生成失败。企业微信自动推送默认关闭，手动测试不受此开关影响。

已有数据库升级需要执行：

```text
sql/mysql/upgrade/2026-12-26-ai1-wecom-config.sql
```

脚本创建配置表、菜单及 `ai1:wecom:query`、`ai1:wecom:update` 权限，给现有 `super_admin` 角色授权，可重复执行。其他角色或租户需要在角色/套餐管理中授予相应菜单权限。

接口：

- `GET /admin-api/ai1/wecom/config`：读取脱敏配置
- `PUT /admin-api/ai1/wecom/config`：保存配置，字段为 `robotName`、`webhookUrl`、`replyPushEnabled`
- `POST /admin-api/ai1/wecom/send-test`：使用已保存的地址发送测试消息

配置 API 不返回 Webhook 原文，错误信息也不会携带地址和密钥。

企业微信官方配置文档：https://developer.work.weixin.qq.com/document/path/91770
