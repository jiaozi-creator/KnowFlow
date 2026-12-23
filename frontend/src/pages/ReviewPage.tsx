import { useEffect, useRef, useState } from 'react'
import { Alert, Button, Card, Collapse, Input, Select, Space, Tag, Timeline, Typography } from 'antd'
import { api } from '../api/client'
import type { KnowledgeBase } from '../types'

type Source = { id:number; name:string; page:number|null; text:string }
type Run = {
  id:string; kb:number; goal:string; rev:number; attempts:number; busy:boolean; mode:string
  ticket:boolean; resolution:string|null; failure:string|null
  state:{phase:string; finding:string; evidence:Source[]; quotes:{id:number;text:string}[]
    events:{action:string;detail:string;added:number}[]}
}
type Usage = {tenantCalls:number;dailyLimit:number;active:number;pending:number;retries:number;reportedTokens:number}
type Span = {attempt:number;tool:string|null;outcome:string;tokens:number|null;millis:number}
type Precedent = {id:string;resolution:string;sharedSources:number}
type History = {id:string; phase:string; updated:string}
const labels:Record<string,string> = {
  VERIFYING:'核验证据', RESOLVED:'已结案', BLOCKED:'权限或版本已变更',
  hybrid_search:'混合检索', confirm_sources:'核验通过', request_evidence:'需要补证',
  ACTIVE:'核查中', REVIEW:'等待确认', CANCELLED:'已取消', INSUFFICIENT:'未形成提案',
  APPROVED:'已建单', REJECTED:'已驳回', EXHAUSTED:'预算耗尽',
  literal_search:'精确查找', semantic_search:'语义查找', propose_review:'提交复核建议',
  abstain:'停止核查', approve:'确认', reject:'驳回', cancel:'取消', limit:'停止'
}
const path='/api/reviews'
const example='销售能否承诺 7 天交付？核对合同与销售手册的适用范围、起算时间和例外条件。'
const post=(suffix:string,data:unknown)=>api<Run>(path+suffix,{method:'POST',body:JSON.stringify(data)})

export function ReviewPage() {
  const [bases,setBases]=useState<KnowledgeBase[]>([])
  const [kb,setKb]=useState<number>()
  const [history,setHistory]=useState<History[]>([])
  const [run,setRun]=useState<Run>()
  const [goal,setGoal]=useState(example)
  const [mode,setMode]=useState('demo')
  const [pending,setPending]=useState(false)
  const [err,setErr]=useState('')
  const [seedStatus,setSeedStatus]=useState('')
  const [resolution,setResolution]=useState('')
  const [usage,setUsage]=useState<Usage>()
  const [spans,setSpans]=useState<Span[]>([])
  const [cases,setCases]=useState<Precedent[]>([])
  const key=useRef('')
  const lock=useRef(false)
  const [refresh,setRefresh]=useState(0)
  useEffect(()=>{
    let live=true
    api<KnowledgeBase[]>('/api/knowledge-bases').then(data=>{
      if(live){setBases(data);setKb(data[0]?.id)}
    }).catch(e=>{if(live)setErr(String(e))})
    return ()=>{live=false}
  },[])
  useEffect(()=>{
    if(!kb)return
    let live=true
    api<Usage>(path+'/usage?kb='+kb).then(u=>{if(live)setUsage(u)}).catch(()=>{if(live)setUsage(undefined)})
    api<History[]>(path+'?kb='+kb).then(h=>{if(live)setHistory(h)})
      .catch(e=>{if(live)setErr(String(e))})
    return ()=>{live=false}
  },[kb,refresh,run?.rev])

  const id=run?.id
  const active=run?.state.phase==='ACTIVE'||run?.state.phase==='VERIFYING'
  useEffect(()=>{
    if(!id||pending)return
    let live=true
    let timer:number|undefined
    const update=async()=>{
      try{
        const current=await api<Run>(path+'/'+id)
        if(!live)return
        setRun(current)
        const trace=await api<Span[]>(path+'/'+id+'/trace')
        if(!live)return
        setSpans(trace)
        if(current.state.phase==='ACTIVE'||current.state.phase==='VERIFYING'){
          timer=window.setTimeout(update,1500)
        }else{
          const prior=await api<Precedent[]>(path+'/'+id+'/precedents')
          if(live){setCases(prior);setRefresh(v=>v+1)}
        }
      }catch(e){if(live){setErr(String(e));setRun(undefined)}}
    }
    void update()
    return ()=>{live=false;window.clearTimeout(timer)}
  },[id,pending])
  async function perform(start:()=>Promise<Run>) {
    if(lock.current)return
    lock.current=true
    setPending(true);setErr('');setResolution('')
    try{
      setCases([]);setSpans([])
      setRun(await start())
    }catch(e){setErr(String(e));setRun(undefined)}
    finally{setPending(false);lock.current=false;setRefresh(v=>v+1)}
  }
  function seed() {
    perform(async()=>{
      setSeedStatus('正在建立示例库…')
      try{
        const base=await api<KnowledgeBase>('/api/knowledge-bases',{method:'POST',body:JSON.stringify({
          name:'交付复核示例 · '+new Date().toLocaleString(),visibility:'PRIVATE',departmentIds:[],memberIds:[]})})
        setBases(old=>[base,...old]);setKb(base.id);setHistory([]);setRun(undefined)
        setMode('demo');key.current=''
        const url='/api/knowledge-bases/'+base.id+'/documents'
        const data=[
          ['销售手册.md','标准版产品可在下单后 7 天交付。定制订单须先咨询交付团队。'],
          ['合同条款.md','标准版产品自收到首付款后 15 个工作日内交付。更短时限需另签补充协议。']
        ]
        for(const [name,text] of data){
          const form=new FormData()
          form.append('file',new Blob([text],{type:'text/markdown'}),name)
          await api(url,{method:'POST',body:form})
        }
        setSeedStatus('正在等待两份文档完成索引…')
        for(let attempt=0;attempt<60;attempt++){
          const rows=await api<{status:string}[]>(url)
          if(rows.some(r=>r.status==='FAILED'))throw new Error('文档索引失败，请在知识库检查任务。')
          if(rows.filter(r=>r.status==='READY').length===2){
            return await post('',{kb:base.id,goal:example,mode:'demo',requestId:crypto.randomUUID()})
          }
          await new Promise(resolve=>window.setTimeout(resolve,1500))
        }
        throw new Error('入库仍在进行，请等待文档就绪后再点开始核查。')
      } finally {setSeedStatus('')}
    })
  }
  function create() {
    if(!kb)return
    perform(async()=>{
      key.current ||= crypto.randomUUID()
      const r=await post('',{requestId:key.current,kb,mode,goal:mode==='demo'?example:goal})
      key.current=''
      return r
    })
  }
  const s=run?.state
  function decision(value:string){
    if(run)perform(()=>post('/'+run.id+'/decision',{rev:run.rev,decision:value}))
  }
  return <div style={{maxWidth:1060,margin:'auto',padding:16}}>
    <Typography.Title level={2}>承诺核查</Typography.Title>
    <Space direction="vertical" size="large" style={{width:'100%'}}>
      {usage&&<div style={{display:'grid',gridTemplateColumns:'repeat(auto-fit,minmax(150px,1fr))',gap:12}}>
        {[
          ['组织今日调用 · UTC',usage.tenantCalls+' / '+usage.dailyLimit],
          ['本库执行中',usage.active],['本库待确认',usage.pending],
          ['今日异常尝试',usage.retries],['今日已上报 tokens',usage.reportedTokens]
        ].map(([title,value])=><Card key={title} size="small">
          <Typography.Text type="secondary">{title}</Typography.Text>
          <div style={{fontSize:24,fontWeight:600}}>{value}</div>
        </Card>)}
      </div>}
      <Card title="新建核查">
        <Alert style={{marginBottom:16}} type="info"
          message={seedStatus||'首次体验可新建私有示例库，导入两份虚构文档并启动规则核查。入库使用当前嵌入服务。'}
          action={<Button disabled={pending} onClick={seed}>创建并运行示例</Button>}/>
        <Space direction="vertical" style={{width:'100%'}}>
          <Space wrap>
            <Select aria-label="知识库" style={{minWidth:180}} disabled={pending} value={kb}
              placeholder="先创建知识库" options={bases.map(b=>({label:b.name,value:b.id}))}
              onChange={v=>{setKb(v);setUsage(undefined);setHistory([]);setRun(undefined);key.current=''}}/>
            <Select aria-label="模式" value={mode} disabled={pending} style={{width:180}}
              options={[{value:'demo',label:'交付时限规则示例'},{value:'model',label:'Agent · 模型核查'}]}
              onChange={v=>{setMode(v);key.current=''}}/>
          </Space>
          <Input.TextArea value={mode==='demo'?example:goal} disabled={pending||mode==='demo'} rows={3}
            maxLength={500} onChange={e=>{setGoal(e.target.value);key.current=''}}/>
          <Typography.Text type="secondary">{mode==='demo'
            ? '示例只比较含“交付”的片段中首次出现的时限，不调用对话模型。请先导入两份示例文档。'
            : '启动后会将任务和命中的原文发给系统配置的模型服务，最多 8 步，含独立核验。仅处理获准外发的内容。'}</Typography.Text>
          <Button type="primary" loading={pending} disabled={!kb||(mode==='model'&&!goal.trim())}
            onClick={create}>开始核查</Button>
        </Space>
      </Card>
      {err&&<Alert type="error" message={err} description="从下方历史记录重新读取最新状态。"/>}
      {run&&s&&<Card title={run.goal} extra={<Tag color="blue">{run.resolution?'已结案':labels[s.phase]}</Tag>}>
        <Space direction="vertical" size="middle" style={{width:'100%'}}>
          <Typography.Text type="secondary">{run.mode==='demo'?'规则示例':'模型核查'} · 已消耗 {run.attempts}/8 步 · {run.id}</Typography.Text>
          {run.failure&&<Alert type="warning" message={run.failure}/>}
          {active&&<Alert type="info" message="后台执行中，可关闭页面。回到历史记录即可查看进度。"/>}
          {!!spans.length&&<Collapse items={[{key:'trace',label:'执行记录 · '+spans.length+' 次尝试 · 已上报 '+spans.reduce((n,x)=>n+(x.tokens||0),0)+' tokens',
            children:spans.map(x=><p key={x.attempt}>#{x.attempt}　{labels[x.tool||'']||x.tool||'等待结果'}　<Tag>{x.outcome}</Tag> {x.millis} ms　{x.tokens??'—'} tokens</p>)}]}/>}
          {!!cases.length&&<Card size="small" title="我的历史结论 · 仅供参考，不回传模型">
            {cases.map(x=><p key={x.id}>共同引用 {x.sharedSources} 条 · {x.resolution}</p>)}
          </Card>}
          <Timeline items={s.events.map(e=>({children:(labels[e.action]||e.action)+' · '+e.detail+(e.added?' · 新增 '+e.added+' 条':'')}))}/>
          {s.finding&&<Alert type="info" message={s.finding} description="引文可核验，是否构成冲突仍需人工判断。"/>}
          {s.quotes.map((q,i)=>{
            const src=s.evidence.find(row=>row.id===q.id)
            return <Card size="small" key={i} title={src?.name+' · #'+q.id+(src?.page?' · 第 '+src.page+' 页':'')}>{q.text}</Card>
          })}
          {!!s.evidence.length&&<Collapse items={s.evidence.map(row=>({key:String(row.id),label:row.name+' · #'+row.id,children:row.text}))}/>}
          <Space wrap>
            {!active&&<Button onClick={()=>{
              const report={runId:run.id,goal:run.goal,mode:run.mode,phase:s.phase,finding:s.finding,
                citations:s.quotes.map(q=>({source:s.evidence.find(e=>e.id===q.id)?.name,...q})),
                resolution:run.resolution,spans}
              const href=URL.createObjectURL(new Blob([JSON.stringify(report,null,2)],{type:'application/json'}))
              const link=document.createElement('a')
              link.href=href;link.download='review-'+run.id+'.json';link.click()
              setTimeout(()=>URL.revokeObjectURL(href),1000)
            }}>导出含引文的核查记录</Button>}
            {active&&<Button disabled={pending} onClick={()=>decision('cancel')}>取消任务</Button>}
            {s.phase==='REVIEW'&&<>
              <Button disabled={pending} type="primary" onClick={()=>decision('approve')}>确认并创建个人复核工单</Button>
              <Button disabled={pending} onClick={()=>decision('reject')}>驳回</Button>
            </>}
          </Space>
          {run.ticket&&(run.resolution?<Alert type="success" message={run.resolution}/>:<>
            <Input.TextArea maxLength={500} value={resolution} onChange={e=>setResolution(e.target.value)} placeholder="记录核查后的处理结论"/>
            <Button disabled={pending||!resolution.trim()} onClick={()=>perform(()=>post('/'+run.id+'/resolve',{text:resolution}))}>结案</Button>
          </>)}
        </Space>
      </Card>}
      <Card title="最近 30 次核查">
        {!history.length&&'暂无记录'}
        {history.map(h=><div key={h.id}><Button type="link" disabled={pending}
          onClick={()=>perform(()=>api<Run>(path+'/'+h.id))}>{labels[h.phase]} · {h.updated.slice(0,19)} · {h.id.slice(0,8)}</Button></div>)}
      </Card>
    </Space>
  </div>
}
