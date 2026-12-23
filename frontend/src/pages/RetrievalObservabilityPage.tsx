import { useEffect, useState } from 'react'
import { App, Button, Card, Descriptions, Drawer, Space, Table, Tag, Typography } from 'antd'
import type { ColumnsType } from 'antd/es/table'
import { api } from '../api/client'

interface RetrievalTraceRow {
  id: number
  retrievalMode: string
  queryText: string
  traceJson: string
  createdAt: string
}

interface TraceCandidate {
  chunkId: number
  documentId: number
  documentName: string
  pageNumber?: number
  rank: number
  vectorSimilarity?: number
  lexicalScore?: number
  hybridScore?: number
  rerankScore?: number
  excerpt: string
}

interface RetrievalTraceData {
  query: string
  mode: string
  rerankerApplied: boolean
  rerankerProvider: string
  vectorCandidates: TraceCandidate[]
  lexicalCandidates: TraceCandidate[]
  fusedCandidates: TraceCandidate[]
  rerankedCandidates: TraceCandidate[]
  finalCandidates: TraceCandidate[]
  timings: {
    embeddingMs: number
    vectorSearchMs: number
    lexicalSearchMs: number
    fusionMs: number
    rerankMs: number
    totalMs: number
  }
}

const score = (value?: number) => value == null ? '—' : value.toFixed(4)

const candidateColumns: ColumnsType<TraceCandidate> = [
  { title: 'Rank', dataIndex: 'rank', width: 70 },
  { title: 'Chunk ID', dataIndex: 'chunkId', width: 90 },
  { title: '文档', dataIndex: 'documentName', width: 180, ellipsis: true },
  { title: 'Document ID', dataIndex: 'documentId', width: 100 },
  { title: '页码', dataIndex: 'pageNumber', width: 70, render: (value?: number) => value ?? '—' },
  { title: 'Vector', dataIndex: 'vectorSimilarity', width: 95, render: score },
  { title: 'Lexical', dataIndex: 'lexicalScore', width: 95, render: score },
  { title: 'RRF', dataIndex: 'hybridScore', width: 95, render: score },
  { title: 'Reranker', dataIndex: 'rerankScore', width: 100, render: score },
  { title: '内容片段', dataIndex: 'excerpt', ellipsis: true },
]

export function RetrievalObservabilityPage() {
  const { message } = App.useApp()
  const [rows, setRows] = useState<RetrievalTraceRow[]>([])
  const [selected, setSelected] = useState<RetrievalTraceRow>()
  const [loading, setLoading] = useState(false)

  async function load() {
    setLoading(true)
    try { setRows(await api<RetrievalTraceRow[]>('/api/retrieval/traces?limit=100')) }
    catch (error) { message.error(error instanceof Error ? error.message : '加载检索链路失败') }
    finally { setLoading(false) }
  }
  useEffect(() => { void load() }, [])

  const columns: ColumnsType<RetrievalTraceRow> = [
    { title: 'Trace ID', dataIndex: 'id', width: 90 },
    { title: '模式', dataIndex: 'retrievalMode', width: 170, render: (value: string) => <Tag color={value === 'DENSE_ONLY' ? 'blue' : value === 'HYBRID_RERANKER' ? 'purple' : 'cyan'}>{value}</Tag> },
    { title: '查询', dataIndex: 'queryText', ellipsis: true },
    { title: '时间', dataIndex: 'createdAt', width: 190, render: (value: string) => new Date(value).toLocaleString() },
    { title: '详情', width: 90, render: (_: unknown, row) => <Button type="link" onClick={() => setSelected(row)}>查看链路</Button> },
  ]

  let trace: RetrievalTraceData | undefined
  try { trace = selected ? JSON.parse(selected.traceJson) as RetrievalTraceData : undefined } catch { trace = undefined }
  const stages: Array<{ title: string; key: keyof Pick<RetrievalTraceData, 'vectorCandidates' | 'lexicalCandidates' | 'fusedCandidates' | 'rerankedCandidates' | 'finalCandidates'>; note: string }> = [
    { title: '向量召回候选', key: 'vectorCandidates', note: 'pgvector cosine similarity 排序' },
    { title: '词法召回候选', key: 'lexicalCandidates', note: 'PostgreSQL Full Text、pg_trgm 和中文 n-gram 命中' },
    { title: 'RRF 融合结果', key: 'fusedCandidates', note: '基于两路排名位置进行 Reciprocal Rank Fusion' },
    { title: 'Reranker 重排结果', key: 'rerankedCandidates', note: '仅当远程 Reranker 实际成功执行时有结果' },
    { title: '最终返回 Context', key: 'finalCandidates', note: '最终送入 RAG Context 的候选片段' },
  ]

  return <Space direction="vertical" size={16} style={{ width: '100%' }}>
    <div>
      <Typography.Title level={2}>检索可观测</Typography.Title>
      <Typography.Paragraph type="secondary">查看每次检索的向量召回、中文词法召回、RRF 融合、Reranker 结果和阶段耗时。仅显示当前登录用户创建的检索记录。</Typography.Paragraph>
    </div>
    <Card title="检索 Trace" extra={<Button onClick={() => void load()} loading={loading}>刷新</Button>}>
      <Table rowKey="id" columns={columns} dataSource={rows} loading={loading} pagination={{ pageSize: 10 }} />
    </Card>
    <Drawer title={selected ? `检索链路 #${selected.id}` : '检索链路'} width="min(1180px, 96vw)" open={!!selected} onClose={() => setSelected(undefined)}>
      {selected && trace && <Space direction="vertical" style={{ width: '100%' }} size={14}>
        <Descriptions bordered size="small" column={2}>
          <Descriptions.Item label="检索模式">{selected.retrievalMode}</Descriptions.Item>
          <Descriptions.Item label="Reranker">{trace.rerankerApplied ? <Tag color="success">已执行 · {trace.rerankerProvider}</Tag> : <Tag color="warning">未执行 / 已回退</Tag>}</Descriptions.Item>
          <Descriptions.Item label="查询" span={2}>{selected.queryText}</Descriptions.Item>
          <Descriptions.Item label="Embedding">{trace.timings.embeddingMs} ms</Descriptions.Item>
          <Descriptions.Item label="向量检索">{trace.timings.vectorSearchMs} ms</Descriptions.Item>
          <Descriptions.Item label="词法检索">{trace.timings.lexicalSearchMs} ms</Descriptions.Item>
          <Descriptions.Item label="RRF 融合">{trace.timings.fusionMs} ms</Descriptions.Item>
          <Descriptions.Item label="Reranker">{trace.timings.rerankMs} ms</Descriptions.Item>
          <Descriptions.Item label="检索总耗时">{trace.timings.totalMs} ms</Descriptions.Item>
        </Descriptions>
        {stages.map((stage) => {
          const candidates = trace?.[stage.key] ?? []
          return <Card key={stage.key} size="small" title={`${stage.title}（${candidates.length}）`}>
            <Typography.Text type="secondary">{stage.note}</Typography.Text>
            <Table rowKey="chunkId" size="small" columns={candidateColumns} dataSource={candidates}
              pagination={candidates.length > 8 ? { pageSize: 8 } : false} scroll={{ x: 1050 }} />
          </Card>
        })}
        <details>
          <summary>查看原始 Trace JSON</summary>
          <pre style={{ whiteSpace: 'pre-wrap', overflowWrap: 'anywhere', background: '#f5f5f5', padding: 12, borderRadius: 8 }}>{JSON.stringify(trace, null, 2)}</pre>
        </details>
      </Space>}
      {selected && !trace && <Typography.Text type="danger">Trace JSON 无法解析，原始数据：{selected.traceJson}</Typography.Text>}
    </Drawer>
  </Space>
}
