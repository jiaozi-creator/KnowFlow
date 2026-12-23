# KnowFlow 2.2 — Agent, Function Calling & MCP

## Agent API

`POST /api/agent/run` accepts an authenticated user's selected knowledge base IDs and task:

```json
{
  "knowledgeBaseIds": [12],
  "message": "查询差旅住宿报销标准，并说明制度依据。"
}
```

The model receives one OpenAI-compatible function:

- `search_knowledge_base(query)`: search only the knowledge bases explicitly selected in the request.

The server re-validates every selected knowledge base through `KnowledgeBaseService.require`, which applies tenant visibility and ACL checks. The tool uses the shared retrieval service, records a retrieval trace and writes a tool-execution audit row. The Agent loop is bounded to four tool rounds. It does not expose arbitrary SQL, shell, filesystem or unrestricted HTTP tools.

The provider must support OpenAI Chat Completions Function Calling for model-controlled tool selection. Mock providers use the text-only fallback and will not emit tool calls.

## MCP endpoint

Endpoint: `POST /api/mcp` (JWT authenticated).

The server exposes `search_knowledge_base` through MCP `tools/list` and `tools/call`. It supports:

- modern stateless MCP protocol `2026-07-28`: `server/discover`, per-request protocol metadata, `MCP-Protocol-Version`, `Mcp-Method`, and `Mcp-Name` headers;
- legacy `2025-03-26`, `2025-06-18` and `2025-11-25` initialize-handshake versions for older clients (the legacy transport surface is intentionally limited to JSON POST requests).

Modern discovery request example:

```http
POST /api/mcp
Content-Type: application/json
MCP-Protocol-Version: 2026-07-28
Mcp-Method: server/discover
Authorization: Bearer <access-token>

{"jsonrpc":"2.0","id":1,"method":"server/discover","params":{"_meta":{"io.modelcontextprotocol/protocolVersion":"2026-07-28","io.modelcontextprotocol/clientInfo":{"name":"sample-client","version":"1.0.0"},"io.modelcontextprotocol/clientCapabilities":{}}}}
```

Tool call example:

```http
POST /api/mcp
Content-Type: application/json
MCP-Protocol-Version: 2026-07-28
Mcp-Method: tools/call
Mcp-Name: search_knowledge_base
Authorization: Bearer <access-token>

{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"search_knowledge_base","arguments":{"query":"差旅住宿标准","knowledgeBaseIds":[12]},"_meta":{"io.modelcontextprotocol/protocolVersion":"2026-07-28","io.modelcontextprotocol/clientInfo":{"name":"sample-client","version":"1.0.0"},"io.modelcontextprotocol/clientCapabilities":{}}}}
```

The endpoint is stateless and currently implements the `tools` primitive only. It does not yet implement MCP resources, prompts, subscriptions, progress streaming or server-to-client elicitation. Keep the MCP endpoint behind TLS and JWT authentication; do not expose it anonymously.

## Safety and access control

- Tool arguments are schema-constrained.
- Knowledge base IDs are passed from the caller and re-authorized server-side.
- Search SQL applies tenant, document-version and knowledge-base ACL predicates before ranking.
- Tool calls are audited with status, duration, arguments and a truncated result excerpt.
- No generic database, command execution or external network tool is exposed.

## Official protocol references

- [MCP 2026-07-28 protocol schema](https://github.com/modelcontextprotocol/modelcontextprotocol/blob/main/schema/2026-07-28/schema.ts)
- [MCP 2026-07-28 architecture and discovery flow](https://github.com/modelcontextprotocol/modelcontextprotocol/blob/main/docs/docs/2026-07-28/learn/architecture.mdx)

The Agent loop is bounded to four tool rounds and at most four tool calls per round. The Agent does not execute a fifth round; if the model continues requesting tools after the limit, KnowFlow returns an explicit incomplete-task response rather than presenting a partial tool plan as a completed answer.

For MCP `2026-07-28`, every modern request must include matching `MCP-Protocol-Version` header and `_meta.io.modelcontextprotocol/protocolVersion`, `clientCapabilities`, and `Mcp-Method`. `clientInfo` is accepted when supplied but remains optional. `tools/call` additionally requires `Mcp-Name` to match `params.name`. The removed `initialize`/`initialized` handshake and `ping` method are accepted only for legacy protocol versions. `server/discover` advertises the modern version only; unsupported versions return `UnsupportedProtocolVersionError` (`-32022`) with the supported version list.
