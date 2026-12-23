import { useCallback, useEffect, useState } from 'react'
import {
  Alert, App, Button, Card, Checkbox, Descriptions, Drawer, Empty, Input, Select,
  Space, Table, Tag, Timeline, Typography,
} from 'antd'
import type { ColumnsType } from 'antd/es/table'
import { api } from '../api/client'
import type { KnowledgeBase } from '../types'

interface ToolExecution {
  toolName: string
  status: string
  durationMs: number
  resultExcerpt: string
}
interface AgentResponse {
  runId: number
  status: string
  answer: string
  toolExecutions: ToolExecution[]
  durationMs: number
}
interface AgentRunSummary {
  id: number
  message: string
  status: string
  answer?: string
  provider?: string
  model?: string
  toolCallCount: number
  durationMs: number
  createdAt: string
  finishedAt?: string
  approvalRequired?: boolean
  approvalComment?: string
  reviewedBy?: number
  reviewedAt?: string
}
interface AgentRunStep {
  id: number
  stepNo: number
  stepType: string
  toolName?: string
  modelName?: string
  status: string
  inputSummary?: string
  outputSummary?: string
  inputChars: number
  outputChars: number
  durationMs: number
  createdAt: string
}
interface AgentRunDetail {
  run: AgentRunSummary
  steps: AgentRunStep[]
}

function statusColor(status: string) {
  if (status === 'SUCCEEDED' || status === 'SUCCESS' || status === 'REUSED') return 'success'
  if (status === 'RUNNING') return 'processing'
  if (status === 'LIMIT_REACHED' || status === 'WAITING_APPROVAL') return 'warning'
  if (status === 'REJECTED') return 'error'
  return 'error'
}

function formatDate(value?: string) {
  if (!value) return '-'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString()
}

export function AgentPage() {
  const { message } = App.useApp()
  const [knowledgeBases, setKnowledgeBases] = useState<KnowledgeBase[]>([])
  const [selectedIds, setSelectedIds] = useState<number[]>([])
  const [question, setQuestion] = useState('差旅住宿费用的报销标准是什么？请给出制度依据。')
  const [result, setResult] = useState<AgentResponse>()
  const [history, setHistory] = useState<AgentRunSummary[]>([])
  const [detail, setDetail] = useState<AgentRunDetail>()
  const [detailOpen, setDetailOpen] = useState(false)
  const [loading, setLoading] = useState(false)
  const [historyLoading, setHistoryLoading] = useState(false)
  const [requireApproval, setRequireApproval] = useState(false)

  const refreshHistory = useCallback(async () => {
    setHistoryLoading(true)
    try {
      setHistory(await api<AgentRunSummary[]>('/api/agent/runs?limit=50'))
    } catch (error) {
      message.error(error instanceof Error ? error.message : '加载 Agent 历史失败')
    } finally {
      setHistoryLoading(false)
    }
  }, [message])

  useEffect(() => {
    void api<KnowledgeBase[]>('/api/knowledge-bases').then((rows) => {
      setKnowledgeBases(rows)
      if (rows.length) setSelectedIds([rows[0].id])
    }).catch((error: unknown) => message.error(error instanceof Error ? error.message : '加载知识库失败'))
    void refreshHistory()
  }, [message, refreshHistory])

  async function runAgent() {
    if (!selectedIds.length || !question.trim()) return
    setLoading(true)
    setResult(undefined)
    try {
      const response = await api<AgentResponse>('/api/agent/run', {
        method: 'POST',
        body: JSON.stringify({ knowledgeBaseIds: selectedIds, message: question.trim(), requireApproval }),
      })
      setResult(response)
      await refreshHistory()
    } catch (error) {
      message.error(error instanceof Error ? error.message : 'Agent 执行失败')
      await refreshHistory()
    } finally {
      setLoading(false)
    }
  }

  async function openRun(runId: number) {
    try {
      const response = await api<AgentRunDetail>(`/api/agent/runs/${runId}`)
      setDetail(response)
      setDetailOpen(true)
    } catch (error) {
      message.error(error instanceof Error ? error.message : '读取运行详情失败')
    }
  }

  async function reviewRun(runId: number, decision: 'approve' | 'reject') {
    try {
      await api(`/api/agent/runs/${runId}/${decision}`, {
        method: 'POST', body: JSON.stringify({ comment: decision === 'approve' ? '人工审核通过' : '人工审核驳回' }),
      })
      message.success(decision === 'approve' ? '已批准该回答' : '已驳回该回答')
      await refreshHistory()
      if (detail?.run.id === runId) await openRun(runId)
    } catch (error) { message.error(error instanceof Error ? error.message : '审批操作失败') }
  }

  async function retryRun(runId: number) {
    try {
      const response = await api<AgentResponse>(`/api/agent/runs/${runId}/retry`, { method: 'POST' })
      setResult(response)
      message.success('已重新执行 Agent 任务')
      await refreshHistory()
    } catch (error) { message.error(error instanceof Error ? error.message : '重试失败') }
  }

  const timelineItems = detail?.steps.map((step) => ({
    color: statusColor(step.status) === 'success' ? 'green' : statusColor(step.status) === 'warning' ? 'orange' : statusColor(step.status) === 'processing' ? 'blue' : 'red',
    children: (
      <div>
        <Space wrap>
          <Typography.Text strong>#{step.stepNo} {step.stepType}</Typography.Text>
          {step.toolName && <Tag>{step.toolName}</Tag>}
          {step.modelName && <Tag color="blue">{step.modelName}</Tag>}
          <Tag color={statusColor(step.status)}>{step.status}</Tag>
          <Typography.Text type="secondary">{step.durationMs} ms</Typography.Text>
          <Typography.Text type="secondary">字符 {step.inputChars ?? 0} → {step.outputChars ?? 0}</Typography.Text>
        </Space>
        {step.inputSummary && <Typography.Paragraph type="secondary" style={{ margin: '6px 0 0' }}>输入：{step.inputSummary}</Typography.Paragraph>}
        {step.outputSummary && <Typography.Paragraph style={{ whiteSpace: 'pre-wrap', margin: '4px 0 0' }}>输出：{step.outputSummary}</Typography.Paragraph>}
      </div>
    ),
  }))

  const columns: ColumnsType<AgentRunSummary> = [
    { title: '任务', dataIndex: 'message', key: 'message', ellipsis: true },
    { title: '状态', dataIndex: 'status', key: 'status', width: 120,
      render: (value: string) => <Tag color={statusColor(value)}>{value}</Tag> },
    { title: '模型', dataIndex: 'model', key: 'model', width: 140, ellipsis: true, render: (value?: string) => value || '-' },
    { title: '工具调用', dataIndex: 'toolCallCount', key: 'toolCallCount', width: 100 },
    { title: '耗时', dataIndex: 'durationMs', key: 'durationMs', width: 100, render: (value: number) => `${value ?? 0} ms` },
    { title: '创建时间', dataIndex: 'createdAt', key: 'createdAt', width: 190, render: formatDate },
    { title: '操作', key: 'action', width: 220, render: (_: unknown, row) => (
      <Space wrap>
        <Button type="link" onClick={() => void openRun(row.id)}>执行详情</Button>
        {row.status === 'WAITING_APPROVAL' && <>
          <Button size="small" type="primary" onClick={() => void reviewRun(row.id, 'approve')}>批准</Button>
          <Button size="small" danger onClick={() => void reviewRun(row.id, 'reject')}>驳回</Button>
        </>}
        {(row.status === 'FAILED' || row.status === 'LIMIT_REACHED' || row.status === 'REJECTED') && <Button size="small" onClick={() => void retryRun(row.id)}>重试</Button>}
      </Space>
    ) },
  ]

  return (
    <Space direction="vertical" size={16} style={{ width: '100%' }}>
      <div>
        <Typography.Title level={2}>Agent 工作台</Typography.Title>
        <Typography.Paragraph type="secondary">
          基于 Function Calling 的知识库 Agent。每次运行都会持久化模型调用、工具执行步骤、状态和耗时，可在下方历史记录中回放。
        </Typography.Paragraph>
      </div>
      <Card title="任务输入">
        <Space direction="vertical" style={{ width: '100%' }} size={12}>
          <Select mode="multiple" value={selectedIds} onChange={setSelectedIds} style={{ width: '100%' }}
            placeholder="选择 Agent 可以访问的知识库" options={knowledgeBases.map((kb) => ({ label: kb.name, value: kb.id }))} />
          <Input.TextArea value={question} onChange={(event) => setQuestion(event.target.value)} rows={4}
            maxLength={4000} showCount placeholder="描述你希望 Agent 完成的任务" />
          <Space wrap>
            <Button type="primary" loading={loading} disabled={!selectedIds.length || !question.trim()} onClick={() => void runAgent()}>
              执行 Agent 任务
            </Button>
            <Checkbox checked={requireApproval} onChange={(event) => setRequireApproval(event.target.checked)}>
              最终回答需要人工审批
            </Checkbox>
          </Space>
          <Alert type="info" showIcon message="工具安全边界与人工审批" description="Agent 只能检索本次明确选择且通过 ACL 校验的知识库；单次运行最多四轮、八次工具调用。启用人工审批后，模型生成的最终回答会进入待审批状态，批准后才标记为已通过；这是一道人审发布门，不会触发外部业务写操作。" />
        </Space>
      </Card>
      {result && <Card title={`执行结果 · Run #${result.runId}`} extra={<Tag color={statusColor(result.status)}>{result.status}</Tag>}>
        <Typography.Paragraph style={{ whiteSpace: 'pre-wrap' }}>{result.answer}</Typography.Paragraph>
        <Space wrap>
          <Tag>耗时 {result.durationMs} ms</Tag>
          <Tag>工具调用 {result.toolExecutions.length} 次</Tag>
          <Button type="link" onClick={() => void openRun(result.runId)}>查看完整执行链路</Button>
        </Space>
        {result.toolExecutions.map((tool, index) => (
          <Card size="small" key={`${tool.toolName}-${index}`} style={{ marginTop: 8 }}>
            <Space wrap>
              <Tag color={statusColor(tool.status)}>{tool.status}</Tag>
              <Typography.Text strong>{tool.toolName}</Typography.Text>
              <Typography.Text type="secondary">{tool.durationMs} ms</Typography.Text>
            </Space>
            <Typography.Paragraph style={{ whiteSpace: 'pre-wrap', marginTop: 8, marginBottom: 0 }}>{tool.resultExcerpt}</Typography.Paragraph>
          </Card>
        ))}
      </Card>}
      <Card title="Agent 执行历史" extra={<Button onClick={() => void refreshHistory()} loading={historyLoading}>刷新</Button>}>
        <Table rowKey="id" size="middle" columns={columns} dataSource={history} loading={historyLoading}
          pagination={{ pageSize: 8, showSizeChanger: false }} locale={{ emptyText: <Empty description="暂无 Agent 执行记录" /> }} />
      </Card>
      <Drawer title={detail ? `Agent 执行详情 · Run #${detail.run.id}` : 'Agent 执行详情'} width={720}
        open={detailOpen} onClose={() => setDetailOpen(false)} destroyOnClose>
        {detail && <Space direction="vertical" size={16} style={{ width: '100%' }}>
          <Descriptions bordered size="small" column={2}>
            <Descriptions.Item label="状态"><Tag color={statusColor(detail.run.status)}>{detail.run.status}</Tag></Descriptions.Item>
            <Descriptions.Item label="工具调用">{detail.run.toolCallCount}</Descriptions.Item>
            <Descriptions.Item label="总耗时">{detail.run.durationMs} ms</Descriptions.Item>
            <Descriptions.Item label="模型提供商">{detail.run.provider || '-'}</Descriptions.Item>
            <Descriptions.Item label="模型">{detail.run.model || '-'}</Descriptions.Item>
            <Descriptions.Item label="开始时间" span={2}>{formatDate(detail.run.createdAt)}</Descriptions.Item>
            <Descriptions.Item label="任务" span={2}>{detail.run.message}</Descriptions.Item>
          </Descriptions>
          <Typography.Title level={5}>执行步骤</Typography.Title>
          <Timeline items={timelineItems} />
          {detail.run.status === 'WAITING_APPROVAL' && <Alert type="warning" showIcon message="等待人工审批" description="请检查模型生成的草稿及引用依据，再批准或驳回。" />}
          {detail.run.approvalComment && <Typography.Text type="secondary">审批意见：{detail.run.approvalComment}</Typography.Text>}
          {detail.run.reviewedAt && <Typography.Text type="secondary">审核时间：{formatDate(detail.run.reviewedAt)} · 审核人 ID：{detail.run.reviewedBy ?? '—'}</Typography.Text>}
          <Typography.Title level={5}>最终回答</Typography.Title>
          <Typography.Paragraph style={{ whiteSpace: 'pre-wrap' }}>{detail.run.answer || '暂无最终回答'}</Typography.Paragraph>
        </Space>}
      </Drawer>
    </Space>
  )
}
