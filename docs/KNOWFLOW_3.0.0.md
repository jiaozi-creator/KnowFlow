# KnowFlow 3.0.0 — LLMOps & Governance Release

## 版本目标

在 2.3.0 的 Java 21 + Spring Boot + React + PostgreSQL/pgvector 基础上补齐运营、评测生命周期和 MCP 互操作能力，不改变既有知识库、文档处理、RAG 检索和组织 ACL 主链路。

## 新增能力

### 1. LLMOps

- `llm_call_event` 持久化 Chat、Embedding、Reranker 调用。
- `/api/llm-ops/dashboard?days=7&limit=30` 提供租户级汇总、每日统计和最近调用。
- Chat Completions 若 Provider 返回 `usage`，Token 来源为 `PROVIDER`；否则按文本长度估算，来源为 `ESTIMATED`。
- Embedding / Reranker 目前没有统一的 Provider usage 结构，故按文本长度估算。
- 价格从 `.env` 的 `KNOWFLOW_LLM_INPUT_PRICE_PER_MILLION`、`KNOWFLOW_LLM_OUTPUT_PRICE_PER_MILLION`、`KNOWFLOW_LLM_EMBEDDING_PRICE_PER_MILLION`、`KNOWFLOW_LLM_RERANKER_PRICE_PER_MILLION` 读取，单位 USD / 1M tokens。默认 0，成本字段为 0 或 null，不代表实际账单。
- 后台文档索引通过 tenant scope 记录租户 ID；user ID 可以为空。

### 2. RAG Evaluation lifecycle

- 每个 case 完成后更新 `processed_count` / `success_count`。
- `POST /api/evaluations/runs/{id}/cancel` 设置协作式取消标志；当前用例完成后停止。
- `POST /api/evaluations/runs/{id}/retry` 为 FAILED / CANCELLED 运行创建新 run，保存 `parent_run_id` 和 `attempt_no`。
- 新增 Precision@K、nDCG@K；分母 K 使用检索配置 `topK`。Recall@K、MRR 仍基于人工标注的期望来源文档。

### 3. Agent approval checkpoint

- `RunRequest.requireApproval=true` 时，生成的最终回答以 `WAITING_APPROVAL` 状态持久化。
- `POST /api/agent/runs/{id}/approve` 将其转为 `SUCCEEDED`；`/reject` 转为 `REJECTED`。
- `checkpoint_json` 保存 final-answer review checkpoint；这不是模型内部 KV cache，也不是可恢复任意中断的多轮推理状态。
- FAILED / LIMIT_REACHED / REJECTED 运行可通过 `/retry` 从原始用户任务重新执行。
- `KNOWFLOW_AGENT_MAX_DURATION_SECONDS` 默认 240 秒，允许 30–900 秒。预算在步骤边界检查；单个在途 HTTP 请求最多可能造成额外的读取超时窗口。

### 4. MCP Resources / Prompts

新增 JSON-RPC methods：

- `resources/list`：列出当前用户可访问的知识库和 READY 文档。
- `resources/read`：读取知识库目录或文档当前版本已索引 chunk，受知识库 ACL 约束。
- `prompts/list`：列出 `enterprise_policy_qa`、`compare_policy_rules`、`document_briefing`。
- `prompts/get`：获取指定 prompt 内容。

文档资源读取最多返回约 30,000 字符，超出后明确截断。该 MCP 实现目前为无状态 HTTP；不包含订阅、资源更新通知或持久化任务会话。

## API 概览

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/llm-ops/dashboard` | 租户模型调用监控 |
| POST | `/api/evaluations/runs/{id}/cancel` | 取消运行中的评测 |
| POST | `/api/evaluations/runs/{id}/retry` | 重试失败/取消评测 |
| POST | `/api/agent/runs/{id}/approve` | 批准 Agent 最终回答 |
| POST | `/api/agent/runs/{id}/reject` | 驳回 Agent 最终回答 |
| POST | `/api/agent/runs/{id}/retry` | 重新执行失败 Agent 任务 |
| POST | `/api/mcp` | MCP JSON-RPC endpoint |

## 数据库

Flyway V15 新增 `llm_call_event`，并扩展 `rag_eval_run`、`rag_eval_result`、`agent_run`。迁移只增加表和列，不删除旧数据。

## 关键限制

- LLM Token / 成本统计不是计费账单；只有 `PROVIDER` 来源的 Token 才是 Provider usage 原值，估算项仅供趋势参考。
- 取消评测是协作式取消，不会终止正在执行的网络请求。
- Agent 人工审批针对生成答案，不会批准任何外部写操作。
- Agent retry 是重新执行原始任务，不是恢复模型隐藏状态。
- MCP 文档资源只读当前索引文本，不提供原始文件二进制下载。
