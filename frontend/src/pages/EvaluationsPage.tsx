import {
  Alert,
  App,
  Progress,
  Button,
  Card,
  Col,
  Divider,
  Empty,
  Form,
  Input,
  Row,
  Select,
  Space,
  Rate,
  Statistic,
  Table,
  Tag,
  Typography,
} from 'antd'
import { useEffect, useMemo, useRef, useState } from 'react'

import { api } from '../api/client'
import type { KnowledgeBase } from '../types'

interface EvalDataset {
  id: number
  knowledgeBaseId: number
  name: string
  description?: string
  createdAt: string
  updatedAt: string
}

interface EvalCase {
  id: number
  question: string
  expectedAnswer?: string
  expectedDocumentIds: number[]
  expectedKeywords: string[]
  createdAt: string
}

interface EvalRun {
  id: number
  datasetId: number
  status: string
  caseCount: number
  successCount: number
  processedCount?: number
  attemptNo?: number
  parentRunId?: number
  recallAtK?: number
  precisionAtK?: number
  ndcgAtK?: number
  mrr?: number
  keywordCoverage?: number
  averageLatencyMs?: number
  averageRetrievalLatencyMs?: number
  averageFaithfulness?: number
  averageAnswerRelevancy?: number
  retrievalMode?: string
  errorMessage?: string
  configSnapshot?: string
  startedAt: string
  finishedAt?: string
}

interface EvalResult {
  id: number
  caseId: number
  retrievedDocumentIds: number[]
  recallAtK?: number
  reciprocalRank?: number
  precisionAtK?: number
  ndcgAtK?: number
  keywordCoverage?: number
  latencyMs: number
  answer?: string
  errorMessage?: string
  retrievalMode?: string
  retrievalTrace?: string
  retrievalLatencyMs?: number
  embeddingMs?: number
  vectorSearchMs?: number
  fusionMs?: number
  lexicalSearchMs?: number
  rerankMs?: number
  faithfulness?: number
  answerRelevancy?: number
  judgeReason?: string
  humanScore?: number
  humanComment?: string
}

interface RunDetail {
  run: EvalRun
  results: EvalResult[]
}

interface ComparisonRun extends EvalRun {
  rerankerApplied: boolean
}

interface DatasetFormValues {
  knowledgeBaseId: number
  name: string
  description?: string
}

interface CaseFormValues {
  question: string
  expectedAnswer?: string
  expectedDocumentIds?: string
  expectedKeywords?: string
}

const percent = (value?: number) =>
  value === undefined || value === null ? '—' : `${(value * 100).toFixed(1)}%`

function decodeCsvBuffer(buffer: ArrayBuffer): string {
  const bytes = new Uint8Array(buffer)
  if (bytes.length >= 2 && bytes[0] === 0xff && bytes[1] === 0xfe) {
    return new TextDecoder('utf-16le').decode(bytes.subarray(2))
  }
  if (bytes.length >= 2 && bytes[0] === 0xfe && bytes[1] === 0xff) {
    return new TextDecoder('utf-16be').decode(bytes.subarray(2))
  }
  try {
    return new TextDecoder('utf-8', { fatal: true }).decode(bytes)
  } catch {
    return new TextDecoder('gb18030').decode(bytes)
  }
}

function parseCsvRows(source: string): string[][] {
  const text = source.replace(/^\uFEFF/, '')
  const rows: string[][] = []
  let row: string[] = []
  let field = ''
  let quoted = false
  for (let index = 0; index < text.length; index += 1) {
    const char = text[index]
    if (quoted) {
      if (char === '"' && text[index + 1] === '"') {
        field += '"'
        index += 1
      } else if (char === '"') {
        quoted = false
      } else {
        field += char
      }
    } else if (char === '"' && field.length === 0) {
      quoted = true
    } else if (char === ',') {
      row.push(field)
      field = ''
    } else if (char === '\n') {
      row.push(field.replace(/\r$/, ''))
      if (row.some((cell) => cell.trim().length > 0)) rows.push(row)
      row = []
      field = ''
    } else {
      field += char
    }
  }
  if (field.length > 0 || row.length > 0) {
    row.push(field.replace(/\r$/, ''))
    if (row.some((cell) => cell.trim().length > 0)) rows.push(row)
  }
  return rows
}

function comparableSnapshot(snapshot?: string): string {
  if (!snapshot) return ''
  try {
    const config = JSON.parse(snapshot) as Record<string, unknown>
    delete config.retrievalMode
    return JSON.stringify(Object.keys(config).sort().map((key) => [key, config[key]]))
  } catch {
    return snapshot
  }
}

function parseBenchmarkCsv(source: string): Array<{
  question: string
  expectedAnswer?: string
  expectedDocumentIds: number[]
  expectedKeywords: string[]
}> {
  const rows = parseCsvRows(source)
  const headers = rows.shift()?.map((value) => value.trim().toLowerCase()) ?? []
  const questionIndex = headers.indexOf('question')
  if (questionIndex < 0) throw new Error('CSV 缺少 question 列')
  const answerIndex = headers.indexOf('expected_answer')
  const documentIndex = headers.indexOf('expected_document_ids')
  const keywordIndex = headers.indexOf('expected_keywords')
  return rows.map((row) => ({
    question: row[questionIndex]?.trim() ?? '',
    expectedAnswer: answerIndex >= 0 ? row[answerIndex]?.trim() : undefined,
    expectedDocumentIds: documentIndex < 0 ? [] : (row[documentIndex] ?? '').split(/[;，,\s]+/)
      .map((value) => Number(value.trim())).filter((value) => Number.isInteger(value) && value > 0),
    expectedKeywords: keywordIndex < 0 ? [] : (row[keywordIndex] ?? '').split(/[;，,；\n]+/)
      .map((value) => value.trim()).filter(Boolean),
  })).filter((item) => item.question.length > 0)
}

export function EvaluationsPage() {
  const { message } = App.useApp()
  const [datasetForm] = Form.useForm<DatasetFormValues>()
  const [caseForm] = Form.useForm<CaseFormValues>()
  const csvInputRef = useRef<HTMLInputElement>(null)
  const [knowledgeBases, setKnowledgeBases] = useState<KnowledgeBase[]>([])
  const [datasets, setDatasets] = useState<EvalDataset[]>([])
  const [cases, setCases] = useState<EvalCase[]>([])
  const [runHistory, setRunHistory] = useState<EvalRun[]>([])
  const [comparisonRuns, setComparisonRuns] = useState<ComparisonRun[]>([])
  const [selectedDatasetId, setSelectedDatasetId] = useState<number>()
  const [latestRun, setLatestRun] = useState<RunDetail>()
  const [loading, setLoading] = useState(false)
  const [running, setRunning] = useState(false)
  const [activeRunId, setActiveRunId] = useState<number>()
  const [runMode, setRunMode] = useState('HYBRID_RERANKER')
  const [reviewScores, setReviewScores] = useState<Record<number, number>>({})
  const [reviewComments, setReviewComments] = useState<Record<number, string>>({})

  const selectedDataset = useMemo(
    () => datasets.find((item) => item.id === selectedDatasetId),
    [datasets, selectedDatasetId],
  )

  async function loadDatasets(preferredId?: number) {
    const rows = await api<EvalDataset[]>('/api/evaluations/datasets')
    setDatasets(rows)
    const nextId = preferredId ?? selectedDatasetId ?? rows[0]?.id
    if (nextId) setSelectedDatasetId(nextId)
    else {
      setSelectedDatasetId(undefined)
      setCases([])
      setRunHistory([])
    }
  }

  async function loadCases(datasetId: number) {
    const rows = await api<EvalCase[]>(`/api/evaluations/datasets/${datasetId}/cases`)
    setCases(rows)
  }

  async function loadRuns(datasetId: number) {
    const rows = await api<EvalRun[]>(`/api/evaluations/datasets/${datasetId}/runs`)
    setRunHistory(rows)
  }

  async function loadBaseData() {
    setLoading(true)
    try {
      const [kbs] = await Promise.all([
        api<KnowledgeBase[]>('/api/knowledge-bases'),
        loadDatasets(),
      ])
      setKnowledgeBases(kbs)
    } catch (error) {
      message.error(error instanceof Error ? error.message : '加载评测数据失败')
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    void loadBaseData()
    // Initial page load only.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  useEffect(() => {
    if (selectedDatasetId) {
      void Promise.all([loadCases(selectedDatasetId), loadRuns(selectedDatasetId)]).catch((error: unknown) => {
        message.error(error instanceof Error ? error.message : '加载评测数据失败')
      })
      setLatestRun(undefined)
      setComparisonRuns([])
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [selectedDatasetId])

  async function createDataset(values: DatasetFormValues) {
    try {
      const created = await api<EvalDataset>('/api/evaluations/datasets', {
        method: 'POST',
        body: JSON.stringify(values),
      })
      message.success('评测集已创建')
      datasetForm.resetFields()
      await loadDatasets(created.id)
    } catch (error) {
      message.error(error instanceof Error ? error.message : '创建评测集失败')
    }
  }

  async function createCase(values: CaseFormValues) {
    if (!selectedDatasetId) return
    const expectedDocumentIds = (values.expectedDocumentIds ?? '')
      .split(/[，,\s]+/)
      .map((value) => Number(value.trim()))
      .filter((value) => Number.isInteger(value) && value > 0)
    const expectedKeywords = (values.expectedKeywords ?? '')
      .split(/[，,;；\n]+/)
      .map((value) => value.trim())
      .filter(Boolean)
    try {
      await api<EvalCase>(`/api/evaluations/datasets/${selectedDatasetId}/cases`, {
        method: 'POST',
        body: JSON.stringify({
          question: values.question,
          expectedAnswer: values.expectedAnswer,
          expectedDocumentIds,
          expectedKeywords,
        }),
      })
      message.success('测试用例已添加')
      caseForm.resetFields()
      await loadCases(selectedDatasetId)
    } catch (error) {
      message.error(error instanceof Error ? error.message : '添加测试用例失败')
    }
  }

  async function importCasesCsv(file?: File) {
    if (!file || !selectedDatasetId) return
    try {
      const importedCases = parseBenchmarkCsv(decodeCsvBuffer(await file.arrayBuffer()))
      if (importedCases.length === 0) throw new Error('CSV 中没有可导入的问题行')
      if (importedCases.length > 500) throw new Error('单次最多导入 500 条测试用例')
      await api<EvalCase[]>(`/api/evaluations/datasets/${selectedDatasetId}/cases/bulk`, {
        method: 'POST',
        body: JSON.stringify({ cases: importedCases }),
      })
      await loadCases(selectedDatasetId)
      message.success(`成功导入 ${importedCases.length} 条测试用例`)
    } catch (error) {
      message.error(error instanceof Error ? error.message : 'CSV 导入失败')
    } finally {
      if (csvInputRef.current) csvInputRef.current.value = ''
    }
  }

  async function startRun(mode: string): Promise<RunDetail> {
    if (!selectedDatasetId) throw new Error('请先选择评测集')
    const run = await api<EvalRun>(`/api/evaluations/datasets/${selectedDatasetId}/runs`, {
      method: 'POST',
      body: JSON.stringify({ mode }),
    })
    setActiveRunId(run.id)
    let detail = await api<RunDetail>(`/api/evaluations/runs/${run.id}`)
    setLatestRun(detail)
    for (let attempt = 0; detail.run.status === 'RUNNING' && attempt < 1800; attempt += 1) {
      await new Promise((resolve) => window.setTimeout(resolve, 1000))
      detail = await api<RunDetail>(`/api/evaluations/runs/${run.id}`)
      setLatestRun(detail)
      if (selectedDatasetId) await loadRuns(selectedDatasetId)
    }
    if (detail.run.status === 'FAILED') throw new Error(detail.run.errorMessage || `${mode} 评测失败`)
    if (detail.run.status === 'CANCELLED') throw new Error(`${mode} 评测已取消`)
    if (detail.run.status === 'RUNNING') throw new Error(`${mode} 评测超过 30 分钟仍未完成，请检查服务端日志`)
    return detail
  }

  async function executeRun() {
    if (!selectedDatasetId) return
    setRunning(true)
    setLatestRun(undefined)
    setComparisonRuns([])
    try {
      await startRun(runMode)
      await loadRuns(selectedDatasetId)
      message.success(`${runMode} 评测完成`)
    } catch (error) {
      message.error(error instanceof Error ? error.message : '评测运行失败')
    } finally {
      setRunning(false)
      setActiveRunId(undefined)
    }
  }

  async function executeComparison() {
    if (!selectedDatasetId) return
    setRunning(true)
    setLatestRun(undefined)
    setComparisonRuns([])
    const completed: ComparisonRun[] = []
    try {
      // Sequential execution avoids three concurrent bursts against the same model provider.
      for (const mode of ['DENSE_ONLY', 'HYBRID', 'HYBRID_RERANKER']) {
        message.info(`正在运行 ${mode} 对照实验`)
        const detail = await startRun(mode)
        const rerankerApplied = detail.results.some((result) => {
          if (!result.retrievalTrace) return false
          try {
            return (JSON.parse(result.retrievalTrace) as { rerankerApplied?: boolean }).rerankerApplied === true
          } catch {
            return false
          }
        })
        completed.push({ ...detail.run, rerankerApplied })
        setComparisonRuns([...completed])
      }
      await loadRuns(selectedDatasetId)
      message.success('三组检索对照实验全部完成')
    } catch (error) {
      message.error(error instanceof Error ? error.message : '对照实验未完成')
      await loadRuns(selectedDatasetId)
    } finally {
      setRunning(false)
      setActiveRunId(undefined)
    }
  }

  async function cancelRun(runId: number) {
    try {
      await api(`/api/evaluations/runs/${runId}/cancel`, { method: 'POST' })
      message.info('已提交取消请求，当前用例完成后会停止')
    } catch (error) { message.error(error instanceof Error ? error.message : '取消评测失败') }
  }

  async function retryRun(runId: number) {
    try {
      const run = await api<EvalRun>(`/api/evaluations/runs/${runId}/retry`, { method: 'POST' })
      await viewRun(run.id)
      message.success(`已创建重试任务 #${run.id}`)
      if (selectedDatasetId) await loadRuns(selectedDatasetId)
    } catch (error) { message.error(error instanceof Error ? error.message : '重试评测失败') }
  }

  async function saveReview(record: EvalResult) {
    if (!latestRun) return
    const score = reviewScores[record.id] ?? record.humanScore
    if (!score) {
      message.warning('请先选择 1–5 分')
      return
    }
    try {
      await api(`/api/evaluations/runs/${latestRun.run.id}/results/${record.id}/review`, {
        method: 'PATCH',
        body: JSON.stringify({ score, comment: reviewComments[record.id] ?? record.humanComment ?? '' }),
      })
      await viewRun(latestRun.run.id)
      message.success('人工评分已保存')
    } catch (error) {
      message.error(error instanceof Error ? error.message : '保存人工评分失败')
    }
  }

  async function viewRun(runId: number) {
    try {
      const detail = await api<RunDetail>(`/api/evaluations/runs/${runId}`)
      setLatestRun(detail)
    } catch (error) {
      message.error(error instanceof Error ? error.message : '读取评测运行失败')
    }
  }

  const historyColumns = [
    { title: 'Run', dataIndex: 'id', width: 90 },
    { title: '状态', dataIndex: 'status', width: 110, render: (value: string) => <Tag color={value === 'COMPLETED' ? 'success' : value === 'RUNNING' ? 'processing' : value === 'CANCELLED' ? 'warning' : 'error'}>{value}</Tag> },
    { title: '实验模式', dataIndex: 'retrievalMode', width: 150, render: (value?: string) => value ?? '—' },
    { title: 'Recall@K', dataIndex: 'recallAtK', width: 110, render: percent },
    { title: 'MRR', dataIndex: 'mrr', width: 90, render: (value?: number) => value == null ? '—' : value.toFixed(3) },
    { title: 'Precision@K', dataIndex: 'precisionAtK', width: 120, render: percent },
    { title: 'nDCG@K', dataIndex: 'ndcgAtK', width: 100, render: (value?: number) => value == null ? '—' : value.toFixed(3) },
    { title: '关键词覆盖', dataIndex: 'keywordCoverage', width: 120, render: percent },
    { title: 'Faithfulness', dataIndex: 'averageFaithfulness', width: 120, render: percent },
    { title: 'Answer Rel.', dataIndex: 'averageAnswerRelevancy', width: 120, render: percent },
    { title: '检索耗时', dataIndex: 'averageRetrievalLatencyMs', width: 120, render: (value?: number) => value == null ? '—' : `${value.toFixed(0)} ms` },
    { title: '端到端耗时', dataIndex: 'averageLatencyMs', width: 130, render: (value?: number) => value == null ? '—' : `${value.toFixed(0)} ms` },
    { title: '进度', width: 120, render: (_: unknown, record: EvalRun) => `${record.processedCount ?? 0}/${record.caseCount ?? 0}` },
    { title: '操作', width: 170, render: (_: unknown, record: EvalRun) => <Space><Button type="link" onClick={() => void viewRun(record.id)}>查看</Button>{(record.status === 'FAILED' || record.status === 'CANCELLED') && <Button type="link" onClick={() => void retryRun(record.id)}>重试</Button>}{record.status === 'RUNNING' && <Button danger type="link" onClick={() => { setActiveRunId(record.id); void cancelRun(record.id) }}>取消</Button>}</Space> },
  ]

  const comparisonColumns = [
    { title: '实验模式', dataIndex: 'retrievalMode', width: 180 },
    { title: 'Reranker 实际调用', dataIndex: 'rerankerApplied', width: 160,
      render: (value: boolean, record: ComparisonRun) => record.retrievalMode !== 'HYBRID_RERANKER'
        ? <Tag>不适用</Tag>
        : <Tag color={value ? 'success' : 'warning'}>{value ? '已调用' : '未调用 / 回退'}</Tag> },
    { title: 'Recall@K', dataIndex: 'recallAtK', width: 110, render: percent },
    { title: 'MRR', dataIndex: 'mrr', width: 90, render: (value?: number) => value == null ? '—' : value.toFixed(3) },
    { title: 'Precision@K', dataIndex: 'precisionAtK', width: 120, render: percent },
    { title: 'nDCG@K', dataIndex: 'ndcgAtK', width: 100, render: (value?: number) => value == null ? '—' : value.toFixed(3) },
    { title: 'Faithfulness', dataIndex: 'averageFaithfulness', width: 120, render: percent },
    { title: 'Answer Relevancy', dataIndex: 'averageAnswerRelevancy', width: 140, render: percent },
    { title: '平均检索耗时', dataIndex: 'averageRetrievalLatencyMs', width: 130,
      render: (value?: number) => value == null ? '—' : `${value.toFixed(0)} ms` },
    { title: '端到端耗时', dataIndex: 'averageLatencyMs', width: 120,
      render: (value?: number) => value == null ? '—' : `${value.toFixed(0)} ms` },
    { title: '成功用例', render: (_: unknown, record: ComparisonRun) => `${record.successCount}/${record.caseCount}` },
  ]

  const caseColumns = [
    { title: 'ID', dataIndex: 'id', width: 72 },
    { title: '问题', dataIndex: 'question' },
    {
      title: '期望来源文档',
      dataIndex: 'expectedDocumentIds',
      width: 150,
      render: (ids: number[]) => ids.length ? ids.join(', ') : <Tag>未标注</Tag>,
    },
    {
      title: '关键词',
      dataIndex: 'expectedKeywords',
      width: 180,
      render: (items: string[]) => items.length ? items.join('、') : '—',
    },
  ]

  const resultColumns = [
    { title: '用例 ID', dataIndex: 'caseId', width: 90 },
    { title: '模式', dataIndex: 'retrievalMode', width: 150 },
    { title: '召回文档', dataIndex: 'retrievedDocumentIds', render: (ids: number[]) => ids.join(', ') || '—' },
    { title: 'Recall@K', dataIndex: 'recallAtK', width: 110, render: percent },
    { title: 'RR', dataIndex: 'reciprocalRank', width: 90, render: (v?: number) => v == null ? '—' : v.toFixed(3) },
    { title: 'Precision@K', dataIndex: 'precisionAtK', width: 120, render: percent },
    { title: 'nDCG@K', dataIndex: 'ndcgAtK', width: 100, render: (v?: number) => v == null ? '—' : v.toFixed(3) },
    { title: '关键词覆盖', dataIndex: 'keywordCoverage', width: 120, render: percent },
    { title: 'Faithfulness', dataIndex: 'faithfulness', width: 120, render: percent },
    { title: 'Answer Rel.', dataIndex: 'answerRelevancy', width: 120, render: percent },
    { title: '检索耗时', dataIndex: 'retrievalLatencyMs', width: 110, render: (v?: number) => v == null ? '—' : `${v} ms` },
    { title: '端到端', dataIndex: 'latencyMs', width: 100, render: (v: number) => `${v} ms` },
  ]

  const comparisonMismatch = comparisonRuns.length > 1
    && new Set(comparisonRuns.map((run) => comparableSnapshot(run.configSnapshot))).size > 1

  return (
    <div>
      <Space direction="vertical" size={18} style={{ width: '100%' }}>
        <div>
          <Typography.Title level={2}>RAG 评测中心</Typography.Title>
          <Typography.Paragraph type="secondary">
            使用固定测试集评估检索召回和生成结果。Recall@K、MRR 根据人工标注的期望来源文档计算；关键词覆盖率为大小写不敏感的字面匹配，不等同于语义正确率或 Faithfulness。
          </Typography.Paragraph>
        </div>

        <Row gutter={[16, 16]}>
          <Col xs={24} lg={9}>
            <Card title="创建评测集" loading={loading}>
              <Form form={datasetForm} layout="vertical" onFinish={createDataset}>
                <Form.Item name="name" label="评测集名称" rules={[{ required: true, message: '请输入名称' }]}>
                  <Input placeholder="例如：差旅报销制度问答集 v1" maxLength={160} />
                </Form.Item>
                <Form.Item name="knowledgeBaseId" label="关联知识库" rules={[{ required: true, message: '请选择知识库' }]}>
                  <Select
                    placeholder="选择知识库"
                    options={knowledgeBases.map((kb) => ({ label: kb.name, value: kb.id }))}
                  />
                </Form.Item>
                <Form.Item name="description" label="描述">
                  <Input.TextArea rows={2} placeholder="说明测试范围、版本和标注规则" />
                </Form.Item>
                <Button type="primary" htmlType="submit" block>创建评测集</Button>
              </Form>
            </Card>
          </Col>
          <Col xs={24} lg={15}>
            <Card title="评测集与运行">
              <Space direction="vertical" style={{ width: '100%' }}>
                <Select
                  style={{ width: '100%' }}
                  placeholder="选择已有评测集"
                  value={selectedDatasetId}
                  onChange={setSelectedDatasetId}
                  options={datasets.map((item) => ({
                    label: `${item.name}（${item.id}）`,
                    value: item.id,
                  }))}
                />
                {selectedDataset && (
                  <Alert
                    type="info"
                    showIcon
                    message={selectedDataset.name}
                    description={`关联知识库 ID：${selectedDataset.knowledgeBaseId}。${selectedDataset.description ?? ''}`}
                  />
                )}
                <Space wrap>
                  <Tag color="blue">测试用例：{cases.length}</Tag>
                  <Select value={runMode} onChange={setRunMode} style={{ width: 210 }} options={[
                    { label: 'Dense-only', value: 'DENSE_ONLY' },
                    { label: 'Hybrid Search', value: 'HYBRID' },
                    { label: 'Hybrid + Reranker', value: 'HYBRID_RERANKER' },
                  ]} />
                  <Button type="primary" disabled={!selectedDatasetId || cases.length === 0}
                    loading={running} onClick={() => void executeRun()}>
                    运行当前模式
                  </Button>
                  <Button disabled={!selectedDatasetId || cases.length === 0} loading={running}
                    onClick={() => void executeComparison()}>
                    运行三组对照实验
                  </Button>
                  {running && activeRunId && <Button danger onClick={() => void cancelRun(activeRunId)}>取消当前运行</Button>}
                </Space>
                <Typography.Text type="secondary">
                  三组实验使用同一评测集，依次运行 Dense-only、Hybrid、Hybrid + Reranker。若未配置真实 Reranker，第三组会记录为未实际启用重排，不应当作有效的重排对照结果。Faithfulness 和 Answer Relevancy 使用模型评审，成本随用例数量增加。
                </Typography.Text>
              </Space>
            </Card>
          </Col>
        </Row>

        <Card title="添加测试用例" extra={selectedDataset ? <Space>
          <Tag color="processing">{selectedDataset.name}</Tag>
          <input ref={csvInputRef} type="file" accept=".csv,text/csv" style={{ display: 'none' }}
            onChange={(event) => void importCasesCsv(event.target.files?.[0])} />
          <Button disabled={running} onClick={() => csvInputRef.current?.click()}>导入 CSV 测试集</Button>
        </Space> : null}>
          {!selectedDatasetId ? <Empty description="请先创建或选择一个评测集" /> : (
            <Form form={caseForm} layout="vertical" onFinish={createCase}>
              <Form.Item name="question" label="测试问题" rules={[{ required: true, message: '请输入测试问题' }]}>
                <Input.TextArea rows={2} placeholder="例如：员工出差住宿费用的报销上限是多少？" />
              </Form.Item>
              <Row gutter={16}>
                <Col xs={24} md={12}>
                  <Form.Item name="expectedDocumentIds" label="期望来源文档 ID（逗号分隔）">
                    <Input placeholder="例如：12, 18；用于 Recall@K / MRR" />
                  </Form.Item>
                </Col>
                <Col xs={24} md={12}>
                  <Form.Item name="expectedKeywords" label="期望关键词（逗号或换行分隔）">
                    <Input.TextArea rows={1} placeholder="例如：住宿标准，发票，审批" />
                  </Form.Item>
                </Col>
              </Row>
              <Form.Item name="expectedAnswer" label="标准答案（人工参考，不参与自动评分）">
                <Input.TextArea rows={2} placeholder="填写人工标注的参考答案，便于复核模型输出" />
              </Form.Item>
              <Button type="primary" htmlType="submit">添加测试用例</Button>
            </Form>
          )}
        </Card>

        {comparisonRuns.length > 0 && (
          <Card title="三组检索实验对照结果" extra={<Tag color={comparisonRuns.length === 3 ? 'success' : 'processing'}>{comparisonRuns.length}/3 组已完成</Tag>}>
            <Alert
              type={comparisonMismatch ? 'warning' : 'info'}
              showIcon
              message={comparisonMismatch ? '实验配置不一致，结果不可直接比较' : '对照结果解释'}
              description="系统会比较每次运行的语料指纹、测试集指纹、模型、Embedding、Top-K 和检索参数（忽略 retrievalMode）。HYBRID_RERANKER 只有在 Trace 标记 rerankerApplied=true 时才算真正执行了远程重排；否则该组只是 Hybrid 回退结果。"
              style={{ marginBottom: 12 }}
            />
            <Table rowKey="id" size="small" dataSource={comparisonRuns} columns={comparisonColumns} pagination={false} scroll={{ x: 1250 }} />
          </Card>
        )}

        <Card title="测试用例列表">
          <Table rowKey="id" size="small" dataSource={cases} columns={caseColumns} pagination={{ pageSize: 8 }} />
        </Card>

        <Card title="历史评测运行">
          <Table rowKey="id" size="small" dataSource={runHistory} columns={historyColumns} pagination={{ pageSize: 5 }} />
        </Card>

        {latestRun && (
          <Card title={`最近一次评测 · Run #${latestRun.run.id}`}>
            {latestRun.run.status === 'RUNNING' && <div style={{ marginBottom: 16 }}>
              <Progress percent={latestRun.run.caseCount ? Math.round(((latestRun.run.processedCount ?? 0) / latestRun.run.caseCount) * 100) : 0}
                status="active" format={() => `${latestRun.run.processedCount ?? 0}/${latestRun.run.caseCount ?? 0}`} />
              <Button danger size="small" onClick={() => void cancelRun(latestRun.run.id)}>取消当前评测</Button>
            </div>}
            {latestRun.run.status === 'CANCELLED' && <Alert type="warning" showIcon message="评测已取消" style={{ marginBottom: 12 }} />}
            {latestRun.run.status === 'FAILED' && <Alert type="error" showIcon message={latestRun.run.errorMessage || '评测失败'} style={{ marginBottom: 12 }} />}
            <Space style={{ marginBottom: 16 }}>
              <Tag color={latestRun.run.status === 'COMPLETED' ? 'success' : 'error'}>{latestRun.run.status}</Tag>
              <Tag color="blue">{latestRun.run.retrievalMode ?? 'UNKNOWN'}</Tag>
              <Typography.Text type="secondary">成功用例 {latestRun.run.successCount}/{latestRun.run.caseCount}</Typography.Text>
            </Space>
            <Row gutter={[16, 16]}>
              <Col xs={12} md={6}><Statistic title="Recall@K" value={latestRun.run.recallAtK == null ? '—' : percent(latestRun.run.recallAtK)} /></Col>
              <Col xs={12} md={6}><Statistic title="Precision@K" value={latestRun.run.precisionAtK == null ? '—' : percent(latestRun.run.precisionAtK)} /></Col>
              <Col xs={12} md={6}><Statistic title="nDCG@K" value={latestRun.run.ndcgAtK == null ? '—' : latestRun.run.ndcgAtK.toFixed(3)} /></Col>
              <Col xs={12} md={6}><Statistic title="MRR" value={latestRun.run.mrr == null ? '—' : latestRun.run.mrr.toFixed(3)} /></Col>
              <Col xs={12} md={6}><Statistic title="关键词覆盖率" value={latestRun.run.keywordCoverage == null ? '—' : percent(latestRun.run.keywordCoverage)} /></Col>
              <Col xs={12} md={6}><Statistic title="Faithfulness" value={latestRun.run.averageFaithfulness == null ? '—' : percent(latestRun.run.averageFaithfulness)} /></Col>
              <Col xs={12} md={6}><Statistic title="Answer Relevancy" value={latestRun.run.averageAnswerRelevancy == null ? '—' : percent(latestRun.run.averageAnswerRelevancy)} /></Col>
              <Col xs={12} md={6}><Statistic title="平均检索耗时" value={latestRun.run.averageRetrievalLatencyMs == null ? '—' : `${latestRun.run.averageRetrievalLatencyMs.toFixed(0)} ms`} /></Col>
              <Col xs={12} md={6}><Statistic title="端到端耗时" value={latestRun.run.averageLatencyMs == null ? '—' : `${latestRun.run.averageLatencyMs.toFixed(0)} ms`} /></Col>
            </Row>
            {latestRun.run.configSnapshot && (
              <>
                <Divider />
                <Typography.Text strong>本次运行配置快照</Typography.Text>
                <pre style={{ whiteSpace: 'pre-wrap', wordBreak: 'break-word', marginTop: 8 }}>
                  {JSON.stringify(JSON.parse(latestRun.run.configSnapshot), null, 2)}
                </pre>
              </>
            )}
            <Divider />
            <Table rowKey="id" size="small" dataSource={latestRun.results} columns={resultColumns} pagination={false} expandable={{
              expandedRowRender: (record: EvalResult) => (
                <Space direction="vertical" style={{ width: '100%' }}>
                  {record.errorMessage && <Alert type="error" message={record.errorMessage} />}
                  <Typography.Text strong>模型回答</Typography.Text>
                  <Typography.Paragraph style={{ whiteSpace: 'pre-wrap' }}>{record.answer || '无回答'}</Typography.Paragraph>
                  {record.judgeReason && <Typography.Text type="secondary">模型评审：{record.judgeReason}</Typography.Text>}
                  <Divider />
                  <Typography.Text strong>检索阶段耗时</Typography.Text>
                  <Typography.Text type="secondary">检索总耗时 {record.retrievalLatencyMs ?? '—'} ms · Embedding {record.embeddingMs ?? '—'} ms · 向量 {record.vectorSearchMs ?? '—'} ms · 词法 {record.lexicalSearchMs ?? '—'} ms · 融合 {record.fusionMs ?? '—'} ms · 重排 {record.rerankMs ?? '—'} ms</Typography.Text>
                  <Typography.Text strong>人工评分（1–5）</Typography.Text>
                  <Space wrap>
                    <Rate value={reviewScores[record.id] ?? record.humanScore ?? 0} onChange={(value) => setReviewScores((current) => ({ ...current, [record.id]: value }))} />
                    <Input value={reviewComments[record.id] ?? record.humanComment ?? ''} onChange={(event) => setReviewComments((current) => ({ ...current, [record.id]: event.target.value }))} placeholder="人工评语（可选）" style={{ width: 260 }} />
                    <Button size="small" type="primary" onClick={() => void saveReview(record)}>保存评分</Button>
                  </Space>
                  {record.retrievalTrace && <details><summary>查看检索 Trace</summary><pre style={{ whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>{JSON.stringify(JSON.parse(record.retrievalTrace), null, 2)}</pre></details>}
                </Space>
              ),
            }} />
          </Card>
        )}
      </Space>
    </div>
  )
}
