# 从文档到复核结论

## 执行边界

核查只在发起人指定的单一知识库运行。浏览器提交目标和请求 UUID，随后只读轮询。后台调度器按数据库身份建立短期安全上下文，每次执行重新校验成员状态、当前角色和库访问权，结束时恢复原上下文。文档版本、归属或片段变化会导致旧证据拒绝显示。撤权不能撤回已发送给模型或已下载的内容。

任务执行过程只存储工具事件、已选证据、建议和状态，不要求或记录模型的隐式推理。模型模式使用同一个模型配置、两套独立提示及工具白名单。核验角色独立调用，不是不同供应商交叉验证。规则模式不经过模型核验。

| 阶段 | 允许操作 | 后继状态 |
| --- | --- | --- |
| ACTIVE | literal_search / semantic_search / hybrid_search | ACTIVE |
| ACTIVE | propose_review，逐字校验 2–4 条引文且覆盖两份文档 | VERIFYING，规则示例直接 REVIEW |
| VERIFYING | confirm_sources / request_evidence / abstain | REVIEW / ACTIVE / INSUFFICIENT |
| REVIEW | 发起人 approve 或 reject | APPROVED / REJECTED |
| ACTIVE、VERIFYING | 用户取消，或调用预算耗尽 | CANCELLED / EXHAUSTED |
| APPROVED | 对工单写入一次结论 | 任务保持 APPROVED，历史显示 RESOLVED |

证据不足可直接停止。精确命中只验证引用存在，不能证明模型的解释正确，也不能证明不同文档来源独立。核验角色不能创建工单。当前工单属于个人，尚未实现独立审批人制度。

## 一致性

1. 新建请求以租户、用户、请求 UUID 唯一。同键异参返回 409。调度器每 600ms 尝试领取任务，默认每进程最多 4 个并行槽，使用 Java 21 虚拟线程。
2. PostgreSQL 短事务用 FOR UPDATE SKIP LOCKED 选择候选并设置 10 秒分配窗口。执行时在一个短事务内扣减租户预算、检查 rev、取得 90 秒租约、增加尝试次数、建立追踪记录。丢失竞争的事务整体回滚。模型 HTTP 期间不持有数据库事务。
3. 结果落库检查 run_id、用户、租户、rev 和未到期租约。过期尝试可被新执行者取代。恢复可能重复调用外部服务，成功提交的结果受版本约束。中断导致的重复费用无法完全消除。
4. 临时错误延迟 2、4 秒重试，连续 3 次停止。每个任务总计最多 8 次尝试，包含核验、失败和被中断的步骤。模型配置错误直接停止。模型请求超时 35 秒。当前 Agent 没有无限续期；超时工作可能被重算。
5. 确认审批、创建工单同事务，工单主键为任务 ID。旧版本返回冲突。结案仅允许在 resolved_at 为空时写入。后台队列、模型尝试与租户预算均落在 PostgreSQL，避免引入第二个 Agent 消息源。
6. 业务快照内含文档摘要及引用，删除源文档会阻止经接口再次读取，但不会自动抹去所有历史快照。需按企业政策增加加密、过期清理和删除审计后再接入真实企业资料。

## 文档索引

上传对象后，同一数据库事务创建文档、版本、任务和 Outbox。Relay 批量预留到期事件，用 RabbitMQ publisher confirms 和 mandatory returns 判断确认结果。未确认按退避时间重投，已确认但长期无人完成也会复查。消费者只信任消息中的任务编号，其他对象和租户字段从数据库解析。

消费者通过 generation 抢占 3 分钟处理权，分批更新进度并续期。每 10 段一个向量批次。中断后重新解析，按任务、分片位置、内容、标题、页码和索引签名检查可复用结果。完整签名匹配后在一个事务里删除旧切片、提升暂存结果、删除投递意图、更新业务状态。代次失效不能覆盖新代次。失败重试间隔为 10、20、40 秒，异常终止也占代次。连续异常后转人工处理。旧索引签名仍匹配时，失败可恢复 READY。处理过程中不保证旧文档持续可查。

仍使用原项目的整文件解析，文件上限 30MB，向量分批不等于 PDF 流式解析。对象存储和业务数据库之间没有跨系统事务，异常中断时仍需清理孤立对象。RabbitMQ 与数据库间提供至少一次投递语义，不能宣称消息只发送一次。

## 检索与记忆

中文双字词与英文数字词项。混合检索从当前知识库取最近最多 150 条候选，按候选集 BM25 打分，向量通道最多 18 条，使用 RRF 合并，每路贡献 1/(60+排名)。先覆盖不同文档，再补齐最多 6 个片段。当前文本查询只看每段前 900 个码点，累计最多 16 条证据。短语匹配仍可能扫描数据，不能视为全库倒排检索。历史参考只读当前用户、同库、近期 12 张已结案工单，复验来源并返回最多 3 条有共同证据的结论，不作为模型事实输入。

## 接口

沿用原有 Bearer 登录和 ApiResponse。所有路径以 /api/reviews 开头。

| 方法与路径 | 参数 |
| --- | --- |
| POST /api/reviews | requestId 为 UUID，kb 为库 ID，goal 最长 500 字，mode 为 demo 或 model |
| GET /api/reviews?kb=1 | 本人近期 30 次核查 |
| GET /api/reviews/usage?kb=1 | 组织当日模型尝试额度，个人库内任务与当日异常及已上报 token |
| GET /api/reviews/{id} | 读取进度、最新 rev、来源及工单 |
| GET /api/reviews/{id}/trace | 耗时、工具、结果、模型上报用量 |
| GET /api/reviews/{id}/precedents | 相关结案记录 |
| POST /api/reviews/{id}/decision | rev 使用最新响应，decision 可取 approve、reject、cancel |
| POST /api/reviews/{id}/resolve | text 为 1–500 字结论 |

原来的浏览器 step 入口已移除。调用量不代表实际费用，模型未上报的 tokens 不计入总数。关闭页面后可通过历史记录查询。

## 只读 MCP

Python 3.10+，客户端启动命令为 python，参数为 tools/mcp_server.py 的绝对路径。通过客户端进程环境配置 KF_URL（默认 http://127.0.0.1:3000）与 KF_ACCESS_TOKEN（登录后的短期访问令牌，不带 Bearer 前缀）。令牌过期后重新登录，不要将令牌写入仓库。协议版本 2025-06-18，stdio，支持 initialize、ping、tools/list、tools/call。暴露 review_history、review_trace、review_summary 三个只读工具。该进程供外部 MCP 客户端读取 KnowFlow，不允许远端工具修改应用。返回的摘要和人工结论可能含敏感内容，仅连接可信客户端。

设计参考 [LangGraph interrupts](https://docs.langchain.com/oss/python/langgraph/interrupts)、[Dify retry generation](https://github.com/langgenius/dify/blob/main/api/tasks/retry_document_indexing_task.py)、[千问工具调用](https://help.aliyun.com/zh/model-studio/qwen-function-calling)、[MCP stdio](https://modelcontextprotocol.io/specification/2025-06-18/basic/transports)。
