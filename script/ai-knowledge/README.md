# AI 知识库增强组件

知识库的两个可选组件，默认不启动，也不随 `script/docker-compose/docker-compose.yml` 启动：

- **docling-serve**：独立的文档解析服务，知识库“解析引擎”选 Docling 时使用（版式、表格、扫描页 OCR、图片）；
- **Elasticsearch**：知识库的全文检索、混合检索。

两者互不依赖，可以只启动其中一个。

## 启动

```bash
cd ruoyi-vue-pro/script/ai-knowledge
# 全部启动
docker compose up -d
# 只启动 Docling
docker compose up -d docling-serve
# 查看健康状态：STATUS 为 healthy 后再使用；Docling 首次启动需要下载模型，约 1-3 分钟
docker compose ps
```

停止：`docker compose down`；同时删除 Elasticsearch 数据：`docker compose down -v`。

## 端口

| 服务 | 本机地址 | 说明 |
| --- | --- | --- |
| docling-serve | `http://127.0.0.1:5001` | 只绑定回环地址，`DOCLING_PORT` 可改 |
| Elasticsearch | `http://127.0.0.1:9200` | 只绑定回环地址，`ELASTICSEARCH_PORT` 可改 |

## 环境变量

在本目录新建 `.env` 或执行前 `export`：

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `DOCLING_SERVE_VERSION` | `latest` | docling-serve 镜像版本；生产请固定版本 |
| `DOCLING_API_KEY` | 空 | docling-serve 的 API Key；为空不鉴权。芋道读取同名环境变量，两边取同一个值 |
| `DOCLING_MAX_DOCUMENT_TIMEOUT` | `600` | 单文档最长处理秒数，应不小于芋道的 `docling.timeout`（默认 5 分钟） |
| `DOCLING_WORKERS` | `3` | 处理线程数；芋道的 `docling.concurrency` 不宜超过它 |
| `ELASTICSEARCH_VERSION` | `8.5.3` | Elasticsearch 镜像版本 |

## 芋道配置

在 `yudao-server` 的 `application-local.yaml`（或环境变量）中打开，其它项见 `application.yaml` 的 `yudao.ai1.knowledge` 段：

```yaml
yudao:
  ai:
    knowledge:
      docling:
        enabled: true
        url: http://127.0.0.1:5001
      elasticsearch:
        enabled: true
        uris: http://127.0.0.1:9200
```

Docling、Elasticsearch 地址属于部署配置，可以是内网地址，芋道直接访问，不需要额外配置白名单。

yudao-server 也运行在 Docker 中时，把地址改为宿主机地址（例如 macOS / Windows 的 `http://host.docker.internal:5001`），或让两边加入同一个 Docker 网络后使用服务名（`http://docling-serve:5001`、`http://elasticsearch:9200`）。

## 验证

```bash
# Docling：健康检查返回 HTTP 200
curl -fsS -o /dev/null -w "%{http_code}\n" http://127.0.0.1:5001/health
# Docling：转换一个文件（开启 API Key 时加 -H "X-Api-Key: $DOCLING_API_KEY"）
curl -fsS -X POST http://127.0.0.1:5001/v1/convert/file -F "files=@/path/to/sample.pdf" | head -c 500
# Elasticsearch：status 为 green 或 yellow
curl -fsS http://127.0.0.1:9200/_cluster/health
```

芋道侧：在「知识库配置」新建知识库，“解析引擎”选择 Docling 并上传 PDF，文档处理完成后在文档预览中查看 Markdown、解析摘要；检索模式选择全文或混合时，召回测试能返回结果。

## 中文分词

示例镜像不包含 analysis-ik 插件，芋道在 `analyzer: AUTO` 时自动退回 standard 分词（中文按字切分）。需要中文分词时，用自带 analysis-ik 的 Elasticsearch 镜像替换 `docker-compose.yml` 中的 image，并保持 `analyzer: AUTO`。

## Windows 本机 ERP 知识库向量服务

从项目根目录执行以下命令安装 [BGE Small 中文模型](https://huggingface.co/Qdrant/bge-small-zh-v1.5)、分词环境和 WebAssembly 运行库。安装脚本校验固定版本的模型文件，可重复运行。默认路径为 `E:\ERP-Forecast-Runtime\ai-embedding`，可用 `-RuntimeRoot`、`-Python` 和 `-Npm` 指定机器上的路径。

```powershell
.\script\ai-knowledge\install-local-embedding.ps1
```

向量服务绑定 `127.0.0.1:18766`，会随以 `local` 配置启动的 [Java 主服务](../windows/README.md) 一起运行。可用 `start-local-embedding.ps1 -Background` 单独调试。从该服务的 `/erp-documents/ERP-INTEGRATION.md` 和 `/erp-documents/REPLENISHMENT-RULES.md` 导入操作说明和计算规则。

### 配置知识库与长期记忆

1. 用新环境自己的模型凭据创建对话模型与 Agent，确认 Agent 已能正常对话。准备该 Agent 所属的租户 ID、Agent ID，以及 Agent 所属用户的后台登录令牌。该账号需要模型、知识库和定时任务管理权限。
2. 确认数据库已初始化 [Quartz 表](../../sql/mysql/quartz.sql)。在目标数据库执行 [归档任务参数脚本](configure-memory-archive.sql)。如果租户 ID 不是 `1`，先在同一 SQL 会话设置 `@erp_agent_tenant_id`。脚本只填充暂停且未指定租户的现有任务。如果任务已配置其他租户，请先在系统中确认目标归属。记下查询返回的任务 ID，初始种子通常为 `12925`。
3. 启动 Java 和配套服务。将令牌通过当前终端的 `ERP_AGENT_ADMIN_TOKEN` 环境变量传给初始化脚本。下例的三个参数依次为 Agent ID、租户 ID、归档任务 ID，请替换为当前环境的实际编号。

```powershell
$env:ERP_AGENT_ADMIN_TOKEN = Read-Host -MaskInput '后台登录令牌'
try {
    & 'D:\nodejs\node.exe' .\script\ai-knowledge\setup-local-erp-agent.cjs 1 1 12925
} finally {
    Remove-Item Env:ERP_AGENT_ADMIN_TOKEN
}
```

上例使用 PowerShell 7。初始化脚本创建本机 OpenAI 兼容向量供应商、BGE 模型和「ERP 智能补货」知识库，等两份文档索引完成后关联现有 Agent，并启用目标租户的记忆归档。重复执行会复用匹配的配置。任务按种子配置每 10 分钟运行。

验收时，在同一 Agent 的一个会话里提供一条可识别的测试偏好，等归档完成后到新会话询问该偏好。再问“提前期需求 78 件、累计需求 P95 为 101 件、当前库存 43 件、提前期到货 15 件、MOQ 12 件、采购倍数 8 件，建议补多少？”。检查回复是否引用计算规则，并给出安全库存 23 件、净需求 43 件和建议补货 48 件。
