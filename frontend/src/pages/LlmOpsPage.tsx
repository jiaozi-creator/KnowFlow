import { useCallback, useEffect, useState } from 'react'
import { App, Button, Card, Col, Row, Select, Space, Statistic, Table, Tag, Typography } from 'antd'
import type { ColumnsType } from 'antd/es/table'
import { api } from '../api/client'

interface Summary {
  totalCalls: number
  successfulCalls: number
  failedCalls: number
  totalTokens: number
  estimatedCostUsd: number
  averageLatencyMs: number
  p95LatencyMs: number
}
interface DailyUsage { day: string; calls: number; tokens: number; estimatedCostUsd: number }
interface RecentCall {
  id: number; operation: string; provider?: string; model?: string; status: string
  promptTokens: number; completionTokens: number; totalTokens: number; tokenSource: string
  durationMs: number; estimatedCostUsd?: number; errorType?: string; createdAt: string
}
interface Dashboard { summary: Summary; daily: DailyUsage[]; recent: RecentCall[] }

const number = (value?: number) => (value ?? 0).toLocaleString()

export function LlmOpsPage() {
  const { message } = App.useApp()
  const [days, setDays] = useState(7)
  const [data, setData] = useState<Dashboard>()
  const [loading, setLoading] = useState(false)
  const load = useCallback(async () => {
    setLoading(true)
    try { setData(await api<Dashboard>(`/api/llm-ops/dashboard?days=${days}&limit=50`)) }
    catch (error) { message.error(error instanceof Error ? error.message : '加载 LLMOps 数据失败') }
    finally { setLoading(false) }
  }, [days, message])
  useEffect(() => { void load() }, [load])

  const columns: ColumnsType<RecentCall> = [
    { title: '时间', dataIndex: 'createdAt', width: 190, render: (v: string) => new Date(v).toLocaleString() },
    { title: '操作', dataIndex: 'operation', width: 110 },
    { title: 'Provider', dataIndex: 'provider', width: 130, render: (v?: string) => v || '—' },
    { title: '模型', dataIndex: 'model', width: 180, ellipsis: true, render: (v?: string) => v || '—' },
    { title: '状态', dataIndex: 'status', width: 100, render: (v: string) => <Tag color={v === 'SUCCESS' ? 'success' : 'error'}>{v}</Tag> },
    { title: '输入 Token', dataIndex: 'promptTokens', width: 110, render: number },
    { title: '输出 Token', dataIndex: 'completionTokens', width: 110, render: number },
    { title: 'Token 来源', dataIndex: 'tokenSource', width: 110, render: (v: string) => <Tag color={v === 'PROVIDER' ? 'green' : 'gold'}>{v}</Tag> },
    { title: '耗时', dataIndex: 'durationMs', width: 100, render: (v: number) => `${number(v)} ms` },
    { title: '估算成本', dataIndex: 'estimatedCostUsd', width: 120, render: (v?: number) => v == null ? '未配置价格' : `$${v.toFixed(6)}` },
  ]

  return <Space direction="vertical" size={16} style={{ width: '100%' }}>
    <div>
      <Typography.Title level={2}>LLMOps 监控</Typography.Title>
      <Typography.Paragraph type="secondary">统一查看 Chat、Embedding、Reranker 调用量、Token、延迟、错误和估算成本。模型返回真实 usage 时使用 PROVIDER；否则按字符数估算并标记 ESTIMATED。</Typography.Paragraph>
    </div>
    <Card extra={<Space><Select value={days} onChange={setDays} options={[{label:'最近 7 天',value:7},{label:'最近 14 天',value:14},{label:'最近 30 天',value:30},{label:'最近 90 天',value:90}]} /><Button onClick={() => void load()} loading={loading}>刷新</Button></Space>}>
      <Row gutter={[16,16]}>
        <Col xs={12} md={8} xl={4}><Statistic title="调用总数" value={data?.summary.totalCalls ?? 0} loading={loading}/></Col>
        <Col xs={12} md={8} xl={4}><Statistic title="成功调用" value={data?.summary.successfulCalls ?? 0} loading={loading}/></Col>
        <Col xs={12} md={8} xl={4}><Statistic title="失败调用" value={data?.summary.failedCalls ?? 0} loading={loading}/></Col>
        <Col xs={12} md={8} xl={4}><Statistic title="Token 总量" value={data?.summary.totalTokens ?? 0} loading={loading}/></Col>
        <Col xs={12} md={8} xl={4}><Statistic title="平均延迟" value={data?.summary.averageLatencyMs ?? 0} suffix="ms" precision={0} loading={loading}/></Col>
        <Col xs={12} md={8} xl={4}><Statistic title="P95 延迟" value={data?.summary.p95LatencyMs ?? 0} suffix="ms" precision={0} loading={loading}/></Col>
        <Col xs={12} md={8} xl={4}><Statistic title="失败率" value={data?.summary.totalCalls ? data.summary.failedCalls / data.summary.totalCalls * 100 : 0} suffix="%" precision={1} loading={loading}/></Col>
        <Col xs={12} md={8} xl={4}><Statistic title="估算成本" value={data?.summary.estimatedCostUsd ?? 0} prefix="$" precision={6} loading={loading}/></Col>
      </Row>
    </Card>
    <Card title="每日用量">
      <Table rowKey="day" size="small" pagination={false} loading={loading} dataSource={data?.daily ?? []} columns={[
        {title:'日期',dataIndex:'day'}, {title:'调用量',dataIndex:'calls',render:number}, {title:'Token',dataIndex:'tokens',render:number},
        {title:'估算成本（USD）',dataIndex:'estimatedCostUsd',render:(v:number)=>`$${(v??0).toFixed(6)}`},
      ]}/>
    </Card>
    <Card title="最近模型调用">
      <Table rowKey="id" size="small" loading={loading} dataSource={data?.recent ?? []} columns={columns} scroll={{x:1450}} pagination={{pageSize:10}}/>
    </Card>
    <Card size="small"><Typography.Text type="secondary">成本估算仅在 .env 配置对应模型的每百万 Token 单价后启用。Embedding 和 Reranker 的 Token 当前按文本长度估算；不要将其作为账单结算数据。</Typography.Text></Card>
  </Space>
}
