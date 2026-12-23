# 验证与复现

## 已在交付环境执行

- JDK 21 编译 ReviewEngine、RuntimePolicy、Fusion、Scenario、RankBench。33 项检查通过，详见 docs/verification.txt。
- 4 个线程、80 次预热、400 次正式调用。每次处理 150 条合成文本候选和 18 条预设向量排名。每次验证相同顺序及六份不同文档。耗时仅覆盖内存排序，未执行 pgvector、模型、数据库或网络。重新运行会随机器变化。
- python tools/test_bridge.py 运行真正的 stdio 子进程和本地 HTTP 模拟服务，检查握手、工具列表、摘要、拒绝写入与越界参数。python tools/test_fixture.py 检查模拟模型协议的五种响应行为。
- 全量 Java 源码通过 JDK 语法解析。18 个 TS / TSX 文件通过 Babel 转译。XML、JSON、YAML 和 Python 语法检查通过。这些检查不能取代 Spring 工程编译、类型检查和前端交互测试。

## 已编写，尚未实跑

交付环境缺少 Maven、Docker、可用 Chromium 及项目依赖，未连接真实模型。请勿将下列验收条件写成已通过的成果。CI 位于 .github/workflows/agent-review.yml，代码未推送到 GitHub。

### 后端、前端和数据库

```sh
mvn -B -f backend/pom.xml test
cd frontend
npm ci
npm run build
```

JDK 21、Maven、Node 22、Docker 可用时执行。ReviewPostgresTest 使用 PostgreSQL 测试请求幂等、撤权、双审批竞争、旧响应覆盖、租户配额、回滚和后台接管。上游知识库权限服务使用模拟对象。IngestRelayTest 使用 pgvector 与 Flyway 执行真实迁移，检查意图回滚、代次过期、分批复用和不完整提升回滚。ToolPlannerTest 使用协议样本，不连接真实模型。

### 完整离线协议验收

首次需联网下载镜像和依赖，无需模型密钥。先停止开发栈以释放端口。此流程使用独立项目名和新数据卷，模拟模型服务仅在容器内部可见。测试会创建用户、测试库和工单，仅用于隔离测试环境，不要在已有业务实例执行。

```sh
docker compose -p knowflow-agent-dev stop
docker compose -p knowflow-agent-test -f docker-compose.yml -f compose.fixture.yml up -d --build
python tools/acceptance.py
docker compose -p knowflow-agent-test -f docker-compose.yml -f compose.fixture.yml stop
```

验收脚本经过 Nginx 注册测试用户、建立私有库、上传两份资料、等待索引、重复发起同键任务、观察后台推进、核对三次模拟调用与用量，再发起 16 次审批请求。期望 1 次成功、15 次冲突。fixture 返回固定向量和规则工具指令，只验证工程链路，不能评价真实回答质量。默认保留数据卷用于排查。

### 故障演练

| 操作 | 应观察的结果 |
| --- | --- |
| 任务创建后关闭网页 | 后台继续，历史记录可查 |
| Worker 取得执行权后终止进程，重启后等待租约到期 | 下一代领取任务，过期响应不能提交 |
| 暂停 RabbitMQ 后上传文档，随后恢复 | 数据库保存投递意图，恢复后重新发送 |
| 多批文档索引时终止后端 | 已完成批次仍保留，重新解析后签名和原文一致的批次可复用 |
| 两个标签页对同一版本同时确认 | 一次成功，另一端重新读取版本 |
| 更新已引用文档或撤销知识库权限 | 历史证据不得再次读取或通过审批 |

排查时先检查 docker compose ps、backend-api 日志和 PostgreSQL 表 kf_review_span、kf_ingest_outbox。避免输出含原文的 snapshot、对象存储密钥、JWT 和 Authorization 请求头。
