const { setTimeout: delay } = require('node:timers/promises')

const agentId = process.argv[2]
const tenantId = process.argv[3] ?? '1'
const jobId = process.argv[4] ?? '12925'
const accessToken = process.env.ERP_AGENT_ADMIN_TOKEN
const api = 'http://127.0.0.1:48080/admin-api'
const embeddingUrl = 'http://127.0.0.1:18766'
const modelName = 'BAAI/bge-small-zh-v1.5'
const documents = [
  { name: 'ERP 智能补货操作说明.md', file: 'ERP-INTEGRATION.md' },
  { name: 'ERP 智能补货计算规则.md', file: 'REPLENISHMENT-RULES.md' }
]

async function request(path, method = 'GET', body) {
  const response = await fetch(api + path, {
    method,
    headers: {
      Authorization: `Bearer ${accessToken}`,
      'tenant-id': tenantId,
      'Content-Type': 'application/json'
    },
    body: body === undefined ? undefined : JSON.stringify(body),
    redirect: 'error',
    signal: AbortSignal.timeout(120_000)
  })
  if (!response.ok) throw new Error(`${path} 返回 HTTP ${response.status}`)
  const result = await response.json()
  if (result.code !== 0) throw new Error(`${path} 失败（业务错误 ${result.code}）`)
  return result.data
}

async function find(path, matches) {
  for (let page = 1; ; page++) {
    const result = await request(`${path}${path.includes('?') ? '&' : '?'}pageNo=${page}&pageSize=50`)
    const found = result.list.find(matches)
    if (found || !result.list.length || page * 50 >= result.total) return found
  }
}

async function configureKnowledge() {
  const health = await fetch(embeddingUrl + '/health', { signal: AbortSignal.timeout(5000) })
  if (!health.ok || (await health.json()).model !== modelName) {
    throw new Error('本机中文向量服务未就绪。')
  }
  const providerName = '本机中文向量 · BGE'
  const provider = await find('/ai1/model-provider/page', row => row.name === providerName)
  if (provider && (provider.url !== embeddingUrl || provider.platform !== 'OPENAI' || provider.status !== 0)) {
    throw new Error('同名向量供应商配置不同，请先在模型管理中核对。')
  }
  const providerId = provider?.id ?? await request('/ai1/model-provider/create', 'POST', {
    name: providerName, platform: 'OPENAI', apiKey: 'local-loopback', url: embeddingUrl, status: 0,
    remark: 'ERP 智能补货知识库的本机向量服务'
  })

  const model = await find('/ai1/model/page', row =>
    String(row.providerId) === String(providerId) && row.model === modelName
  )
  if (model && (model.type !== 5 || model.status !== 0)) throw new Error('现有同名向量模型的类型或状态不同。')
  const embeddingModelId = model?.id ?? await request('/ai1/model/create', 'POST', {
    providerId, name: 'BGE 中文向量（本机）', model: modelName, platform: 'OPENAI', type: 5, status: 0, sort: 0
  })

  const name = 'ERP 智能补货'
  const knowledge = await find('/ai1/knowledge/my-page', row => row.name === name)
  if (knowledge && (String(knowledge.embeddingModelId) !== String(embeddingModelId) || knowledge.status !== 0)) {
    throw new Error('现有同名知识库的向量模型或状态不同，请先核对。')
  }
  const knowledgeId = knowledge?.id ?? await request('/ai1/knowledge/create-my', 'POST', {
    name, description: 'ERP 智能补货操作、预测取数和安全库存、净需求及订购倍数规则',
    embeddingModelId, retrievalMode: 'VECTOR', status: 0,
    searchConfig: { topK: 4, similarityThreshold: 0.35, neighborChunkCount: 0 },
    parseConfig: { engine: 1, imageExtractEnabled: false },
    dedupConfig: { strategy: 2, action: 0 }
  })

  for (const document of documents) {
    const url = `${embeddingUrl}/erp-documents/${document.file}`
    const existing = await find('/ai1/knowledge/document/page?knowledgeId=' + knowledgeId,
      row => row.name === document.name)
    if (existing && existing.url !== url) throw new Error(`${document.name} 已存在，但来源不同。`)
    const documentId = existing?.id ?? await request('/ai1/knowledge/document/create', 'POST', {
      knowledgeId, name: document.name, url, source: 20, fileType: 'md',
      chunkStrategy: 1, chunkMaxTokens: 380, chunkOverlapTokens: 40
    })
    if (existing?.processStatus === 4) {
      await request('/ai1/knowledge/document/reprocess?ids=' + documentId, 'POST')
    }
    let processed
    for (let attempt = 0; attempt < 90; attempt++) {
      processed = await request('/ai1/knowledge/document/get?id=' + documentId)
      if (processed.processStatus >= 3) break
      await delay(2000)
    }
    if (processed?.processStatus !== 3 || !processed.chunkCount) {
      throw new Error(`${document.name} 尚未完成索引，请在知识库文档页检查。`)
    }
    console.log(`${document.name} 已索引 ${processed.chunkCount} 个片段。`)
  }
  return knowledgeId
}

async function main() {
  if (![agentId, tenantId, jobId].every(id => /^[1-9]\d*$/.test(id ?? '')) || !accessToken) {
    throw new Error('请设置 ERP_AGENT_ADMIN_TOKEN，并传入 Agent ID、可选租户 ID 和归档任务 ID。')
  }
  const agent = await request('/ai1/agent/get-my?id=' + agentId)
  const job = await request('/infra/job/get?id=' + jobId)
  if (job?.handlerName !== 'aiMemoryArchiveJob' || String(job.handlerParam).trim() !== tenantId) {
    throw new Error('请先按部署文档把指定的归档任务限定到这个租户。')
  }
  if (job.status !== 1 && job.status !== 2) throw new Error('长期记忆归档任务处于意外状态。')

  const knowledgeId = await configureKnowledge()
  const previousIds = agent.knowledgeBaseIds ?? []
  const linked = previousIds.some(id => String(id) === String(knowledgeId))
  if (!linked || !agent.knowledgeEnabled || !agent.memoryEnabled) {
    await request('/ai1/agent/update-my', 'PUT', {
      ...agent, knowledgeEnabled: true, memoryEnabled: true,
      knowledgeBaseIds: linked ? previousIds : [...previousIds, knowledgeId]
    })
  }
  if (job.status === 2) {
    await request('/infra/job/sync?id=' + jobId, 'POST')
    await request('/infra/job/update-status?id=' + jobId + '&status=1', 'PUT')
  }
  console.log(`租户 ${tenantId} 的 Agent ${agentId} 已关联知识库 ${knowledgeId}，自动归档使用任务 ${jobId}。`)
}

main().catch(error => {
  console.error(error.message)
  process.exitCode = 1
})
