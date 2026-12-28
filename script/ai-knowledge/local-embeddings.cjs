const { execFile } = require('node:child_process')
const { readFile } = require('node:fs/promises')
const { createServer } = require('node:http')
const { createRequire } = require('node:module')
const { join, resolve } = require('node:path')
const { promisify } = require('node:util')

const runtime = process.argv[2]
const modelDir = join(runtime, 'bge-small-zh-v1.5')
const python = join(runtime, 'venv', 'Scripts', 'python.exe')
const ort = createRequire(join(runtime, 'package.json'))('onnxruntime-web/wasm')

const model = 'BAAI/bge-small-zh-v1.5'
const docs = resolve(__dirname, '../../tools/erp-forecast')
const importFiles = new Set(['ERP-INTEGRATION.md', 'REPLENISHMENT-RULES.md'])
const execute = promisify(execFile)
const tokenizeSource = `
import json, sys
from tokenizers import Tokenizer
model = Tokenizer.from_file(sys.argv[1])
model.enable_truncation(max_length=512)
model.enable_padding(pad_id=0, pad_token="[PAD]")
encoded = model.encode_batch(json.load(sys.stdin))
print(json.dumps([
    {"input_ids": entry.ids, "attention_mask": entry.attention_mask, "token_type_ids": entry.type_ids}
    for entry in encoded
]))
`

async function encode(texts) {
  const process = execute(
    python, ['-X', 'utf8', '-c', tokenizeSource, join(modelDir, 'tokenizer.json')],
    { windowsHide: true, timeout: 15000, maxBuffer: 4 * 1024 * 1024 }
  )
  process.child.stdin.end(JSON.stringify(texts))
  const { stdout } = await process
  return JSON.parse(stdout)
}

async function embed(session, texts) {
  const vectors = []
  for (let start = 0; start < texts.length; start += 8) {
    const rows = await encode(texts.slice(start, start + 8))
    const feeds = {}
    for (const key of session.inputNames) {
      feeds[key] = new ort.Tensor(
        'int64', BigInt64Array.from(rows.flatMap(row => row[key]), BigInt),
        [rows.length, rows[0][key].length]
      )
    }
    const outputs = await session.run(feeds)
    const output = outputs[session.outputNames[0]]
    const width = output.dims.at(-1)
    if (width !== 512) throw new Error('Unexpected model output dimension')
    const stride = output.dims.length === 3 ? output.dims[1] * width : width
    for (let row = 0; row < rows.length; row++) {
      const firstToken = output.data.subarray(row * stride, row * stride + width)
      const norm = Math.hypot(...firstToken)
      if (!(norm > 0) || !Number.isFinite(norm)) throw new Error('Invalid embedding norm')
      vectors.push(Array.from(firstToken, value => value / norm))
    }
  }
  return vectors
}

function json(response, status, payload) {
  response.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8' })
  response.end(JSON.stringify(payload))
}

async function start() {
  ort.env.wasm.numThreads = 1
  const session = await ort.InferenceSession.create(await readFile(join(modelDir, 'model_optimized.onnx')))
  const service = createServer(async (request, response) => {
    try {
      if (request.method === 'GET' && request.url === '/health') {
        return json(response, 200, { status: 'ok', model })
      }
      if (request.method === 'GET' && request.url.startsWith('/erp-documents/')) {
        const filename = request.url.slice('/erp-documents/'.length)
        if (!importFiles.has(filename)) return json(response, 404, { error: 'Unknown document' })
        const contents = await readFile(join(docs, filename))
        response.writeHead(200, { 'Content-Type': 'text/markdown; charset=utf-8' })
        return response.end(contents)
      }
      if (request.method !== 'POST' || request.url !== '/v1/embeddings') {
        return json(response, 404, { error: 'Unknown route' })
      }
      let body = ''
      request.setEncoding('utf8')
      for await (const buffer of request) {
        body += buffer
        if (Buffer.byteLength(body) > 256 * 1024) {
          return json(response, 413, { error: 'Request too large' })
        }
      }
      const input = JSON.parse(body)
      const texts = Array.isArray(input.input) ? input.input : [input.input]
      if (input.model !== model || !texts.length || texts.length > 128 ||
          texts.some(text => typeof text !== 'string' || text.length > 4096) ||
          ![undefined, null, 'float', 'base64'].includes(input.encoding_format) ||
          ![undefined, null, 512].includes(input.dimensions)) {
        console.warn('Unsupported embedding request metadata', {
          model: input.model, encoding: input.encoding_format, dimensions: input.dimensions,
          count: texts.length, maxLength: Math.max(0, ...texts.map(text => typeof text === 'string' ? text.length : -1))
        })
        return json(response, 400, { error: 'Invalid embedding input' })
      }
      const vectors = await embed(session, texts)
      return json(response, 200, {
        object: 'list', model,
        data: vectors.map((embedding, index) => ({
          object: 'embedding', index,
          embedding: input.encoding_format === 'base64'
            ? Buffer.from(Float32Array.from(embedding).buffer).toString('base64')
            : embedding
        })),
        usage: { prompt_tokens: 0, total_tokens: 0 }
      })
    } catch (error) {
      console.error('Local embedding request failed:', error.message)
      json(response, 500, { error: 'Local embedding request failed' })
    }
  })
  service.listen(18766, '127.0.0.1', () => console.log('Local embedding service on 127.0.0.1:18766'))
}

start().catch(error => { console.error(error.message); process.exitCode = 1 })
