# KnowFlow · Evidence Review

**核对一项交付承诺，留下可以复核的证据。**

销售手册写着“下单后 7 天交付”，合同写着“收到首付款后 15 个工作日内交付”。即使两个数字相同，起算点也可能不同。KnowFlow 把两份文件中能找到的原句交给复核人，保留检索、补证、确认和结案记录。

Java 21 · Spring Boot · PostgreSQL / pgvector · RabbitMQ · MinIO · Redis · React / TypeScript

基于 [jiaozi-creator/KnowFlow](https://github.com/jiaozi-creator/KnowFlow/tree/eff6321ded3a0ed9c49f76d307c37af1ec26b24e) 的完整开发版源码。包含原企业知识库、权限管理、文档解析、问答和本次新增的后台核查流程。无需再下载原仓库或叠加旧补丁。状态为待全栈联调，验证范围见 [VALIDATION.md](VALIDATION.md)。

## 三种体验方式

| 方式 | 入口 | 实际运行内容 |
| --- | --- | --- |
| 离线核心验证 | JDK 21，Windows 双击 demo.cmd，其他平台运行 sh demo.sh | 状态机、证据规则、检索排序和合成数据基准，无需 Docker |
| 完整本地应用 | Docker Desktop Linux 容器与 Compose V2，Windows 双击 start.cmd | 全栈应用。默认本地模拟嵌入和规则核查，无需付费密钥 |
| 模型协议演示 | [本地测试服务](VALIDATION.md) 或兼容 tools 的真实模型 | 模型提出工具请求、独立核验、补证、人工审批、运行轨迹 |

首次完整启动需要联网拉取镜像、Maven 依赖和 npm 包。请使用新开发数据卷。原仓库 V2 迁移会清理旧的 384 维向量，后续签名变更会触发重建标记。已有数据库请先备份，并在副本上验证迁移。不要复用包含重要数据的旧环境。

### 本地应用

在当前目录运行以下命令，与 Windows 启动脚本使用同一项目名。

```sh
docker compose -p knowflow-agent-dev up -d --build
docker compose -p knowflow-agent-dev ps
```

打开 [本地应用](http://127.0.0.1:3000)，注册一个测试账号，登录后进入 **承诺核查 → 创建并运行示例**。系统新建一个私有示例库，上传两份虚构文档，等待索引就绪后启动规则任务。每点一次会新建一组数据。上传仍使用当前配置的嵌入服务。

1. 打开执行记录，查看每一步的耗时、结果和模型返回的 token 数。
2. 对照两份来源，确认起算日、时限单位和补充协议要求。规则演示只比较第一处时限，不理解合同法律效力。
3. 点击确认并创建个人复核工单，输入“按签署合同回复，缩短时限需另行确认”，结案。
4. 对同一库再次开始核查，核对关联历史。历史结论只显示给当前用户，不自动发给模型。导出 JSON 含原文，请按资料权限保管。

后台任务在创建成功后由服务端推进。示例导入阶段由前端等待两份文档就绪，请在看到任务编号后再离开页面。Windows 使用 stop.cmd 停止，数据卷保留。

```sh
docker compose -p knowflow-agent-dev logs --tail 80 backend-api
docker compose -p knowflow-agent-dev stop
```

### 真实模型

将 .env.example 复制为 .env，仅在本地配置 AI_PROVIDER=openai-compatible、AI_API_KEY、AI_BASE_URL、AI_CHAT_MODEL、AI_EMBEDDING_MODEL。模型须支持兼容的 chat/completions 工具调用及 1024 维嵌入。重建后端，重新索引演示文档，再选择“Agent · 模型核查”。不同模型对工具调用、上下文长度、参数格式的支持需要实测。模型模式会外发查询及命中内容，可能收费。先用无敏感信息的测试库。勿把密钥提交到仓库。

默认配额为每组织每天 UTC 300 次 Agent 对话尝试，可通过 AGENT_DAILY_CALLS 调整。它不覆盖普通问答、文件入库和向量查询，不是费用上限。真实模型失败和重试也会消耗次数。

## 系统设计

```mermaid
flowchart TD
  A[资料上传] --> B[事务写入任务和 Outbox]
  B --> C[RabbitMQ 投递]
  C --> D[Worker 分批嵌入]
  D --> E[(pgvector 索引)]
  F[用户发起核查] --> G[(任务快照和租约)]
  G --> H[检索角色]
  H --> E
  H --> I[来源校验]
  I --> J[核验角色]
  J -->|要求补证| H
  J -->|核验通过| K[人工决策]
  K --> L[个人工单与结案]
```

| 面试中可以验证的问题 | 实现 |
| --- | --- |
| 两台 Worker 同时发现任务怎么办 | [AgentDispatcher](backend/src/main/java/com/knowflow/agent/AgentDispatcher.java) 用 SKIP LOCKED 分配，执行前再检查版本 |
| 旧模型响应晚到能否覆盖新结果 | [ReviewService](backend/src/main/java/com/knowflow/agent/ReviewService.java) 用版本与租约双重条件提交 |
| 模型能否自己批准建议 | [ReviewEngine](backend/src/main/java/com/knowflow/agent/ReviewEngine.java) 区分提案、证据核验与人工确认 |
| 数据提交后消息没发出去怎么办 | [IngestRelay](backend/src/main/java/com/knowflow/document/IngestRelay.java) 持久化投递意图，确认与超时补发 |
| 第 8 批嵌入时发生中断怎么办 | [EmbeddingStage](backend/src/main/java/com/knowflow/document/EmbeddingStage.java) 校验已完成批次，完整后事务切换 |
| 能否从外部 AI 助手查询记录 | [只读 MCP 桥](tools/mcp_server.py) 只读取本人范围内的摘要、历史和执行轨迹 |

## 阅读顺序

- [架构、不变量与接口](AGENT.md)
- [验证清单与全链路测试](VALIDATION.md)
- [五分钟演示与面试追问](docs/interview.md)
- [实测日志](docs/verification.txt)

当前为本地开发配置。默认数据库、存储、消息队列及 JWT 配置只适合隔离的本地测试。公开部署前请更换凭证、配置 TLS、限制服务暴露并评估审计记录保留期限。原仓库没有随此版本提供明确的开源许可，本包不代替仓库所有者选择许可证。

