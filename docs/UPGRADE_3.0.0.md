# Upgrade notes — KnowFlow 3.0.0

## Upgrade from 2.3.0

1. Back up PostgreSQL and MinIO data before upgrading.
2. Preserve the existing `.env`; do not replace working credentials with `.env.example`.
3. Replace the source tree with 3.0.0 while retaining `.env` and any local deployment overrides.
4. Review new optional settings in `.env.example`:
   - `KNOWFLOW_LLM_INPUT_PRICE_PER_MILLION`
   - `KNOWFLOW_LLM_OUTPUT_PRICE_PER_MILLION`
   - `KNOWFLOW_LLM_EMBEDDING_PRICE_PER_MILLION`
   - `KNOWFLOW_LLM_RERANKER_PRICE_PER_MILLION`
   - `KNOWFLOW_AGENT_MAX_DURATION_SECONDS`
5. Price defaults are zero. Configure rates in USD per 1M tokens using the actual provider/model price sheet. Token estimates remain estimates.
6. Start with `docker compose config`, then `docker compose up --build -d`.
7. Flyway automatically applies V15. It adds tables and columns; it does not drop existing documents, chunks, conversations or evaluation results.
8. Confirm `/actuator/health`, sign in, and check LLMOps, Agent, MCP and Evaluation pages.

## Important behavior

- Chat usage is `PROVIDER` only when the upstream Chat Completions response includes token usage. Embedding and Reranker usage is currently `ESTIMATED`.
- Agent `requireApproval=true` saves the final answer as `WAITING_APPROVAL`. Approve marks it `SUCCEEDED`; reject marks it `REJECTED`. This is a final-answer review gate, not approval for arbitrary external side effects.
- Agent retry re-executes the original request (for FAILED, LIMIT_REACHED and REJECTED runs). It does not restore model KV cache or an arbitrary interrupted hidden reasoning state.
- Evaluation cancellation is cooperative and stops after the current case finishes. Retry creates a new run linked to the previous run.
- MCP Resources return current indexed text only, subject to the same knowledge-base ACL as the web application.
