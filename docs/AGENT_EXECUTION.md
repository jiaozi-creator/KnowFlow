# Agent execution model (3.0.0)

## Runtime flow

```text
Authenticated request
  -> validate request and selected knowledge-base ACLs
  -> apply per-user Agent-run rate limit (10 starts/minute)
  -> insert agent_run (RUNNING)
  -> model completion (persist MODEL_CALL step)
  -> bounded tool loop
       -> validate tool name and JSON arguments
       -> normalize query and reuse prior identical query when possible
       -> apply shared Agent/MCP tool-call budget (60 calls/minute)
       -> search only the selected knowledge bases (ACL checked again by retrieval)
       -> persist TOOL_CALL step and retrieval/tool audit trace
       -> send tool result to model
  -> persist SUCCEEDED or LIMIT_REACHED
```

## Budgets

- At most four model/tool rounds per run.
- At most four tool calls returned by the model in one round are executed.
- At most eight retrieval tool calls are executed in total.
- Agent task starts are limited to 10/minute per user; Agent/MCP retrieval tool calls share a separate 60/minute per-user budget.
- Queries must be non-empty, at most 2,000 characters and contain no ISO control characters.
- An identical normalized query in the same run reuses its first result instead of repeating retrieval.

## Persistence

`agent_run` stores the user-owned task and terminal state. `agent_run_step` stores ordered model and tool steps, including the configured provider/model name, input/output character counts and latency. Both tables include tenant and user scope. The list/detail queries always filter by both values. Step summaries are bounded and do not store API keys or full model prompts. Character counts are not token counts; provider token usage is not yet captured.

## API

- `POST /api/agent/run` — execute a bounded Agent run; returns `runId`, status, answer, tool summaries and duration.
- `GET /api/agent/runs?limit=30` — list current user's runs (limit is clamped to 1–100).
- `GET /api/agent/runs/{runId}` — retrieve one run and ordered execution steps.

## Security notes

- The caller cannot provide knowledge-base IDs through model-generated tool arguments. The IDs come from the authenticated user's request and are validated before execution.
- Retrieval still applies the knowledge-base ACL checks inside the retrieval service.
- Agent task starts and Agent/MCP retrieval tool calls use separate Redis-backed per-user budgets (10 task starts/minute and 60 retrieval tool calls/minute by default).
- MCP errors do not expose internal ACL, SQL, provider or persistence exception details.
- Redis rate limiting currently fails open when Redis is unavailable, matching the existing local-development behavior; production deployments should alert on Redis outages.
