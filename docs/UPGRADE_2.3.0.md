# Upgrade notes — KnowFlow 2.3.0

## What changes

- Adds persistent Agent run history and ordered model/tool execution steps.
- Adds Agent run list/detail APIs and an execution timeline in the Agent workspace.
- Adds per-user rate budgets: 10 Agent task starts/minute and 60 Agent/MCP retrieval tool calls/minute.
- Adds stricter Agent/MCP argument validation and MCP error redaction.
- Adds provider/model snapshots and per-step input/output character counts. These are character counts, not token counts.
- Adds Flyway migration V14 only. Existing document chunks, embeddings, knowledge bases, chat messages and RAG evaluation runs are not reindexed or deleted.

## Existing installation

1. Back up PostgreSQL and MinIO volumes before upgrading, as for any database-backed application.
2. Stop the old stack without deleting volumes:

   ```powershell
   docker compose down
   ```

3. Replace the project source with the 2.3.0 release while preserving your private `.env` file. Do not overwrite `.env` with `.env.example` if you already have working secrets.
4. Review `.env.example` for newly added configuration keys. No new mandatory environment variable is introduced by 2.3.0.
5. Start the new version:

   ```powershell
   docker compose up --build -d
   docker compose ps
   docker compose logs --tail=200 backend-api
   ```

6. Confirm Flyway applied V14 and check:

   ```powershell
   Invoke-RestMethod http://localhost:8080/actuator/health
   ```

## New Agent APIs

- `GET /api/agent/runs?limit=30`
- `GET /api/agent/runs/{runId}`

Both endpoints are authenticated and filter by the current tenant and user. The database also enforces that every step's tenant/user scope matches its parent run.

## Operational notes

- Agent run starts and retrieval tool calls use separate Redis counters. Redis unavailability currently fails open, consistent with the existing local-development rate-limit behavior.
- A run can finish with `LIMIT_REACHED` when the model exceeds the configured execution budget. This is a controlled stop, not a server error.
- `FAILED` runs retain a bounded error type rather than raw provider/SQL exception text.
- The full Maven/JUnit, frontend type-check/build, Docker and PostgreSQL migration tests must be executed in the target Windows environment before treating the release as production-ready.
