# WeDPR 接入 Hyperledger Fabric 2 分阶段实施计划

## 1. 背景与目标

当前 WeDPR 站点端通过 FISCO BCOS 3.x 完成跨机构资源元数据同步。链上同步承载的是资源元数据 JSON，不是原始数据文件。典型资源包括 Dataset、Job、Authorization、Publish。

本计划目标是在保留现有 BCOS3 能力的前提下，新增 Hyperledger Fabric 2 接入能力，使同一套业务同步模型可以选择使用 Fabric2 作为链上元数据同步通道。

核心原则：

- 不改变业务层 `ResourceSyncer` 接口。
- 不改变 `ResourceActionRecord` JSON 结构。
- Fabric2 写链数据必须与当前 BCOS3 写链数据保持一致，即原封不动写入 `ResourceActionRecord.serialize()` 结果。
- 不影响现有 `wedpr.chain.type=fisco-bcos` 或未配置链类型时的 BCOS3 默认行为。
- Fabric2 首版只支持单一 channel + 单一 chaincode，不做 BCOS3/Fabric2 双写。

## 2. 当前 BCOS3 接入链路

### 2.1 主要源码路径

| 模块 | 路径 | 作用 |
|------|------|------|
| 链连接配置 | `site/wedpr-components/blockchain/src/main/java/com/webank/wedpr/components/blockchain/BlockChainConfig.java` | 读取 `wedpr.chain.group_id` 和 `wedpr.chain.config_path` |
| 链连接构建 | `site/wedpr-components/blockchain/src/main/java/com/webank/wedpr/components/blockchain/BlockChainBuilder.java` | 读取 BCOS3 `config.toml`，创建 `BcosSDK`、`Client`、事件订阅器 |
| 同步 Bean 配置 | `site/wedpr-components/sync/src/main/java/com/webank/wedpr/components/sync/config/ResourceSyncerConfig.java` | 当前固定创建 `BlockChainResourceSyncImpl` |
| BCOS3 同步实现 | `site/wedpr-components/sync/src/main/java/com/webank/wedpr/components/sync/impl/BlockChainResourceSyncImpl.java` | 写链、订阅事件、leader 切换 |
| 事件解析 | `site/wedpr-components/sync/src/main/java/com/webank/wedpr/components/sync/impl/ResourceSyncEventHandler.java` | 解析 BCOS event，读取链上 record，推入 `SyncWorker` |
| 同步数据结构 | `site/wedpr-components/sync/src/main/java/com/webank/wedpr/components/sync/core/ResourceActionRecord.java` | 链上同步 JSON 的 Java 模型 |
| 顺序消费 | `site/wedpr-components/sync/src/main/java/com/webank/wedpr/components/sync/impl/SyncWorker.java` | 按 `index` 顺序执行资源落库 |
| Solidity 合约 | `site/wedpr-sol/` | `ResourceSequencer`、`ResourceLogRecordFactory`、`ResourceLogRecord` |
| 说明文档 | `docs/architecture/phase5_blockchain_contract_deploy_and_onchain_data_sync.md` | 当前 BCOS3 合约部署与链上同步说明 |

### 2.2 BCOS3 同步流程

1. 业务模块调用 `ResourceSyncer.sync(trigger, record)`。
2. `BlockChainResourceSyncImpl.sync()` 设置 `trigger`。
3. 将 `ResourceActionRecord` 写入 `wedpr_sync_status_table`，状态为 `WAITING_SUBMIT_TO_CHAIN`。
4. 调用 `ResourceLogRecordFactory.addRecord(record.serialize(), contractVersion)`。
5. Factory 合约分配全局递增 `index`，动态创建 `ResourceLogRecord` 保存 JSON，并发出 `addRecordEvent`。
6. 交易成功后，同步状态更新为 `SUBMITTED_TO_CHAIN_SUCCESS`。
7. leader 实例订阅 `addRecordEvent`。
8. `ResourceSyncEventHandler` 从事件中解析 record 地址和 index，再调用 `ResourceLogRecord.getRecord()` 读取原始 JSON。
9. 反序列化为 `ResourceActionRecord`，补充 `index`、`blockNumber`、`transactionHash`。
10. 推入 `SyncWorker`。
11. `SyncWorker` 按 `index` 顺序调用 Dataset、Job、Authorization、Publish 的 commit handler。

### 2.3 当前链上数据

链上保存的是 `ResourceActionRecord.serialize()` 的结果，字段包括：

- `user`
- `resourceID`
- `agency`
- `resourceType`
- `resourceAction`
- `resourceContent`
- `index`
- `blockNumber`
- `transactionHash`
- `trigger`
- `step`

Fabric2 接入时，`recordContent` 必须继续保存这段 JSON 原文，不允许重组字段或改变语义。

## 3. Fabric2 总体设计

### 3.1 接入方式

新增链类型：

```properties
wedpr.chain.type=fisco-bcos
```

取值：

- `fisco-bcos`：默认值，继续使用当前 BCOS3 逻辑。
- `fabric2`：使用新增 Fabric2 适配实现。

`wedpr.chain.config_path` 继续作为链 SDK 配置入口：

- BCOS3：读取 `config.toml`。
- Fabric2：读取 `fabric2.toml`。

### 3.2 Fabric2 配置文件

新增 `fabric2.toml`，建议首版字段如下：

```toml
[fabric]
channelName = "mychannel"
chaincodeName = "wedpr_resource_sync"
mspId = "Org1MSP"
peerEndpoint = "localhost:7051"
peerHostOverride = "peer0.org1.example.com"

[identity]
tlsCertPath = "conf/fabric/tls/ca.crt"
certPath = "conf/fabric/users/User1@org1.example.com/msp/signcerts/cert.pem"
keyPath = "conf/fabric/users/User1@org1.example.com/msp/keystore/key.pem"

[options]
commitTimeoutMs = 30000
eventStartBlockFallback = "syncedBlockNumber"
```

该配置参考 Hyperledger Fabric Gateway Java Client 的连接方式，同时借鉴 WeCross-Fabric2-Stub 的 Fabric 服务配置组织方式。

### 3.3 Java 适配结构

新增 Fabric2 适配包，建议放在现有 `wedpr-components/blockchain` 和 `wedpr-components/sync` 体系内：

- `FabricChainConfig`
- `FabricGatewayBuilder`
- `FabricResourceSyncImpl`
- `FabricResourceSyncEventHandler`

`ResourceSyncerConfig` 按 `wedpr.chain.type` 创建不同实现：

- `fisco-bcos`：创建 `BlockChainResourceSyncImpl`。
- `fabric2`：创建 `FabricResourceSyncImpl`。

### 3.4 WeCross-Fabric2-Stub 复用边界

WeCross-Fabric2-Stub 可作为参考，但不建议整体嵌入：

- 可参考：
  - `stub.toml` 的 Fabric 配置组织方式。
  - Fabric 账户、证书、endorser、orderer 配置方式。
  - 区块高度、区块查询、交易查询、交易解析实现。
  - Fabric SDK 依赖冲突处理经验。
- 不直接复用：
  - WeCross `Driver` / `Connection` 接口。
  - WeCross Router。
  - WeCrossProxy / WeCrossHub 链码。

原因是 WeDPR 需要的是资源元数据同步链，而 WeCross-Fabric2-Stub 面向跨链路由和 XA 事务，业务语义不同。

## 4. Phase 0：方案确认与基线梳理

目标：确认当前 BCOS3 同步基线和 Fabric2 接入边界。

状态：已完成。

### 4.1 已确认的 BCOS3 调用链

当前站点端启动链路如下：

1. `SiteServiceApplication.main()` 启动 Spring 上下文。
2. 从上下文获取 `ResourceSyncer` Bean。
3. 先调用 `resourceSyncer.start()`。
4. 再启动 `LeaderElection`。
5. leader 竞选成功后触发 `BlockChainResourceSyncImpl.onLeaderSwitch(true, leaderID)`。
6. `BlockChainResourceSyncImpl` 从 `wedpr_synced_block_number` 恢复订阅起点，订阅 BCOS3 `addRecordEvent`。

当前写链链路如下：

1. 业务 Syncer 构造 `ResourceActionRecord`。
2. 调用 `ResourceSyncer.sync(trigger, record)`。
3. `BlockChainResourceSyncImpl.sync()` 设置 `record.trigger`。
4. 将同步状态写为 `WAITING_SUBMIT_TO_CHAIN`。
5. 调用 `ResourceLogRecordFactory.addRecord(record.serialize(), recorderContractVersion)`。
6. 交易提交后更新为 `SUBMITTED_TO_CHAIN`，回执成功后更新为 `SUBMITTED_TO_CHAIN_SUCCESS`，失败则更新为 `SUBMITTED_TO_CHAIN_FAILED`。

当前消费链路如下：

1. `ResourceSyncEventHandler` 接收 BCOS3 事件。
2. 解析 `recordAddress`、`recordIndex`、`contractVersion`。
3. 调用 `ResourceLogRecord.getRecord()` 读取链上 JSON。
4. 调用 `ResourceActionRecord.deserialize(recordJson)`。
5. 补充 `index`、`blockNumber`、`transactionHash`。
6. 推入 `SyncWorker`。
7. `SyncWorker` 按 `index` 顺序消费，调用对应资源类型的 commit handler。
8. `ResourceExecutor.finalizeResource()` 更新 `wedpr_resource_log_index` 与 `wedpr_synced_block_number`。

### 4.2 已确认的资源类型与注册点

四类跨机构同步资源均通过同一个 `ResourceSyncer` 接入，Fabric2 后续只需要替换链适配实现，不应修改业务 commit handler。

| 资源类型 | 触发/注册源码 | 结论 |
|----------|---------------|------|
| Dataset | `DatasetSyncerConfig` 注入 `resourceSyncer`，`DatasetSyncer.sync()` 调用 `resourceSyncer.sync(user, record)` | 通过 `ResourceSyncer` 触发，commit handler 为 `DatasetSyncerCommitHandler` |
| Job | `JobSyncerConfig` 注入 `resourceSyncer`，`JobSyncer.syncJobResource()` 调用 `resourceSyncer.sync(trigger, record)` | 通过 `ResourceSyncer` 触发，commit handler 为 `JobSyncer.JobCommitHandler` |
| Authorization | `AuthSyncConfig` 注入 `resourceSyncer`，`AuthSyncer.sync()` 调用 `resourceSyncer.sync(trigger, record)` | 通过 `ResourceSyncer` 触发，commit handler 为 `AuthSyncer.AuthCommitHandler` |
| Publish | `ServicePublisherLoader` 注入 `resourceSyncer`，`PublishSyncer.sync()` 调用 `resourceSyncer.sync(Constant.SYS_USER, record)` | 通过 `ResourceSyncer` 触发，commit handler 为 `PublishSyncerCommitHandler` |

### 4.3 已确认的链上数据不变性

`ResourceActionRecorderBuilder.build(resourceID, resourceAction, content)` 只负责设置：

- `agency`
- `resourceType`
- `resourceAction`
- `resourceID`
- `resourceContent`

`BlockChainResourceSyncImpl.sync()` 写链时传入的是：

```java
record.serialize()
```

因此 Fabric2 必须原封不动保存该序列化 JSON。后续 Fabric2 链码和 Java 适配器不得：

- 修改 `ResourceActionRecord` 字段名。
- 解析后重新组装 `resourceContent`。
- 丢弃 `trigger`、`step` 等字段。
- 将业务内容拆成 Fabric 私有状态或多个状态字段。

Fabric2 消费端只允许在反序列化后补充链侧元信息：

- `index`
- `blockNumber`
- `transactionHash`

### 4.4 已确认的同步进度约束

当前同步进度由 `ResourceSyncStatus` 管理：

- `wedpr_resource_log_index`：已完成 commit 的最大资源同步 index。
- `wedpr_synced_block_number`：已完成 commit 的最大链上 block number。
- `expectedResourceLogIndex = wedpr_resource_log_index + 1`。

`SyncWorker` 只消费等于 `expectedResourceLogIndex` 的记录；小于期望值的记录会跳过，大于期望值的记录会等待缺失 index 到达。

Fabric2 后续必须满足：

- 链码分配全局严格递增 `index`。
- 事件或区块扫描必须能恢复每条记录的 `index`。
- 事件重复投递不能破坏 `SyncWorker` 的顺序消费。
- Fabric block number 应写入 `ResourceActionRecord.blockNumber`。
- Fabric transaction ID 应写入 `ResourceActionRecord.transactionHash`。

### 4.5 已确认的 Fabric2 首版边界

- 首版只支持单一 Fabric channel。
- 首版只支持单一 Fabric chaincode：`wedpr_resource_sync`。
- 首版不做 BCOS3 与 Fabric2 双写。
- 首版不做 BCOS3 历史数据自动迁移到 Fabric2。
- 首版不修改 Dataset、Job、Authorization、Publish 的业务落库逻辑。
- WeCross-Fabric2-Stub 只作为配置、SDK 调用、区块解析参考，不直接引入 WeCross Router、WeCrossProxy、WeCrossHub。

### 4.6 Phase 0 验收结果

- 已输出当前 BCOS3 同步链路说明。
- 已确认四类资源均通过 `ResourceSyncer` 触发同步。
- 已确认 Fabric2 不修改业务 commit handler。
- 已确认 Fabric2 链上保存数据必须与 BCOS3 一致。
- 已确认 Phase1 可以进入链类型配置与适配框架开发。

## 5. Phase 1：链类型配置与适配框架

目标：为多链适配建立最小框架，保证 BCOS3 兼容。

状态：已完成。

### 5.1 已实现内容

- 已新增配置项：

```properties
wedpr.chain.type=fisco-bcos
```

- 已扩展链类型常量：
  - `fisco-bcos`
  - `fabric2`
- 已修改 `ResourceSyncerConfig`：
  - 默认创建 `BlockChainResourceSyncImpl`。
  - 当 `wedpr.chain.type=fabric2` 时创建 `FabricResourceSyncImpl`。
- 已新增 `FabricChainConfig`：
  - 读取 `wedpr.chain.config_path`。
  - 解析 `fabric2.toml`。
- 已新增 `FabricGatewayBuilder`：
  - 使用 `networkConfigPath` 加载 Fabric connection profile。
  - 加载 X.509 identity。
  - 加载私钥 signer。
  - 创建 Fabric Gateway、Network、Contract。
- 已新增 `FabricResourceSyncImpl` 骨架：
  - 继承 `ResourceSyncerImpl`。
  - 构造阶段初始化 Fabric Gateway、Network、Contract。
  - `sync()` 写链路径暂按 Phase3 边界显式抛错，避免误以为 Phase1 已支持 Fabric2 写链。
- 已新增默认配置和样例：
  - `site/wedpr-site/conf/wedpr.properties` 增加 `wedpr.chain.type=fisco-bcos`。
  - `site/wedpr-builder/wedpr_builder/tpl/site/conf/wedpr.properties` 增加 `wedpr.chain.type=fisco-bcos`。
  - `site/wedpr-site/conf/fabric2.toml`。
  - `site/wedpr-builder/wedpr_builder/tpl/site/conf/fabric2.toml`。

### 5.2 已实现源码清单

| 文件 | 说明 |
|------|------|
| `site/build.gradle` | 增加 `fabricGatewayJavaVersion = "2.2.9"` |
| `site/wedpr-components/blockchain/build.gradle` | 增加 `org.hyperledger.fabric:fabric-gateway-java` 依赖 |
| `site/wedpr-components/blockchain/src/main/java/com/webank/wedpr/components/blockchain/BlockChainConfig.java` | 增加链类型读取和判断 |
| `site/wedpr-components/blockchain/src/main/java/com/webank/wedpr/components/blockchain/fabric/FabricChainConfig.java` | Fabric2 TOML 配置模型 |
| `site/wedpr-components/blockchain/src/main/java/com/webank/wedpr/components/blockchain/fabric/FabricGatewayBuilder.java` | Fabric Gateway 构建器 |
| `site/wedpr-components/sync/src/main/java/com/webank/wedpr/components/sync/impl/FabricResourceSyncImpl.java` | Fabric2 同步实现骨架 |
| `site/wedpr-components/sync/src/main/java/com/webank/wedpr/components/sync/config/ResourceSyncerConfig.java` | 按链类型选择 ResourceSyncer |

### 5.3 配置说明

Fabric Gateway Java 2.2.x 通过 connection profile 初始化网络连接，因此 `fabric2.toml` 在原计划字段基础上增加了必填项：

```toml
[fabric]
networkConfigPath = "conf/fabric/connection.yaml"
```

`peerEndpoint` 与 `peerHostOverride` 仍保留在 `fabric2.toml` 中，供部署模板、页面展示和后续切换到新版 Gateway API 时使用；当前 Phase1 的实际连接入口是 `networkConfigPath`。

### 5.4 Phase 1 验收结果

- 不配置 `wedpr.chain.type` 时，默认值为 `fisco-bcos`，现有 BCOS3 行为不变。
- 配置 `wedpr.chain.type=fisco-bcos` 时，继续创建 `BlockChainResourceSyncImpl`。
- 配置 `wedpr.chain.type=fabric2` 时，创建 `FabricResourceSyncImpl` 并初始化 Fabric Gateway 连接对象。
- 编译验证已通过：

```bash
./gradlew :wedpr-components-blockchain:compileJava :wedpr-components-sync:compileJava
```

## 6. Phase 2：Fabric2 链码实现

目标：在 Fabric2 上实现 BCOS3 三个 Solidity 合约的等价语义。

状态：已完成。

新增链码：`wedpr_resource_sync`

实现路径：`site/wedpr-fabric-chaincode/wedpr_resource_sync`

实现语言：Go。

链码方法：

```text
AddRecord(recordContent string, contractVersion int) returns index
GetRecord(index string) returns recordContent
GetLatestIndex() returns index
```

状态设计：

| Key | Value | 说明 |
|-----|-------|------|
| `latestIndex` | 递增数字字符串 | 当前最新同步序号 |
| `record:{index}` | 原始 `ResourceActionRecord` JSON | 链上资源同步数据 |
| `record_meta:{index}` | version、txId、timestamp 等 | 可选，便于排障 |

事件设计：

事件名固定为：

```text
addRecordEvent
```

事件 payload：

```json
{"recordIndex":"1","contractVersion":1,"recordKey":"record:1"}
```

注意事项：

- `recordContent` 必须完整保存 Java 侧传入的 JSON 字符串。
- 不要在链码中解析或重写业务 JSON。
- `latestIndex` 的递增必须与保存 record 在同一笔交易中完成。
- Fabric 交易本身有 txId，Java 消费端使用该 txId 填充 `ResourceActionRecord.transactionHash`。

验收标准：

- 连续调用 `AddRecord` 返回严格递增 index。
- `GetRecord(index)` 返回写入时的原始 JSON。
- `GetLatestIndex()` 返回最新 index。
- 区块或链码事件中能定位 `addRecordEvent`。

### 6.1 已实现内容

- 已新增 Fabric2 Go 链码 `wedpr_resource_sync`。
- 已实现 `AddRecord(recordContent, contractVersion)`：
  - 读取 `latestIndex`。
  - 分配 `latestIndex + 1` 作为全局同步序号。
  - 将 `recordContent` 原文保存到 `record:{index}`。
  - 将 `latestIndex` 更新为当前 index。
  - 将 `contractVersion`、Fabric txId、timestamp 保存到 `record_meta:{index}`。
  - 发出 `addRecordEvent`。
- 已实现 `GetRecord(index)`：
  - 读取并返回 `record:{index}` 原文。
  - 不存在或非法 index 返回错误。
- 已实现 `GetLatestIndex()`：
  - 未写入任何记录时返回 `0`。
  - 已写入记录时返回最新 index。
- 已补充链码 README：
  - `site/wedpr-fabric-chaincode/wedpr_resource_sync/README.md`
- 已补充链码单元测试：
  - 连续写入 index 严格递增。
  - `GetRecord` 返回写入时的原始 JSON。
  - `GetLatestIndex` 返回最新 index。
  - `addRecordEvent` payload 包含 `recordIndex`、`contractVersion`、`recordKey`。
  - 空 `recordContent`、非法 `contractVersion`、非法或不存在 index 返回错误。

### 6.2 链码源码清单

| 文件 | 说明 |
|------|------|
| `site/wedpr-fabric-chaincode/wedpr_resource_sync/go.mod` | Fabric2 链码 Go module |
| `site/wedpr-fabric-chaincode/wedpr_resource_sync/resource_sync.go` | `wedpr_resource_sync` 链码实现 |
| `site/wedpr-fabric-chaincode/wedpr_resource_sync/resource_sync_test.go` | 链码功能测试 |
| `site/wedpr-fabric-chaincode/wedpr_resource_sync/README.md` | 链码接口、状态与事件说明 |

### 6.3 与 BCOS3 合约语义对齐

BCOS3 当前由三个 Solidity 合约共同完成链上记录：

- `ResourceSequencer.allocateIndex()` 负责分配递增 index。
- `ResourceLogRecordFactory.addRecord()` 负责创建记录合约并发出 `addRecordEvent`。
- `ResourceLogRecord.getRecord()` 负责返回 index 和原始资源 JSON。

Fabric2 链码使用 Fabric world state 等价承载上述语义：

- `latestIndex` 等价于 `ResourceSequencer.latestIndex`。
- `record:{index}` 等价于单个 `ResourceLogRecord` 合约中的 `resourceRecord`。
- `AddRecord` 在同一 Fabric 交易中完成 index 分配、record 保存、latestIndex 更新和事件发送。

因此 Java 侧 Phase3 写链时仍只需要提交：

```java
contract.submitTransaction(
        "AddRecord",
        record.serialize(),
        String.valueOf(WeDPRSyncConfig.getResourceRecordContractVersion()));
```

后续 Phase4 消费端根据 `addRecordEvent` 中的 `recordIndex` 调用 `GetRecord(index)`，即可拿回与 BCOS3 相同的 `ResourceActionRecord.serialize()` 原文。

### 6.4 功能测试命令

进入链码目录后执行：

```bash
go test ./...
```

本阶段测试目标：

- 链码可以初始化。
- `AddRecord` 连续调用返回 `1`、`2`。
- `GetRecord("1")` 和 `GetRecord("2")` 返回原始输入字符串。
- `GetLatestIndex()` 返回 `2`。
- `addRecordEvent` payload 为 JSON，并包含可供 Phase4 事件消费使用的 index 与 record key。
- 非法输入会返回 Fabric chaincode error response。

## 7. Phase 3：Fabric2 写链适配

目标：实现 `ResourceSyncer.sync()` 到 Fabric2 链码的写入。

状态：已完成。

新增类：`FabricResourceSyncImpl`

核心逻辑：

1. 继承 `ResourceSyncerImpl`。
2. 构造函数初始化 Fabric Gateway、Network、Contract。
3. `sync(trigger, record)` 中执行：
   - `record.setTrigger(trigger)`。
   - 构造 `ResourceActionDO`，状态为 `WAITING_SUBMIT_TO_CHAIN`。
   - 调用 `contract.submitTransaction("AddRecord", record.serialize(), version)`。
   - 成功后更新状态为 `SUBMITTED_TO_CHAIN_SUCCESS`。
   - 失败后更新状态为 `SUBMITTED_TO_CHAIN_FAILED`，记录错误信息。

与 BCOS3 对齐要求：

- 写入链码的第一个参数必须是 `record.serialize()`。
- `version` 使用 `wedpr.sync.recorder.contract_version`。
- 本地同步状态表的状态流转与 BCOS3 保持一致。
- 不改 Dataset、Job、Authorization、Publish 的 sync 触发逻辑。

验收标准：

- 创建资源后，Fabric 链码状态中存在对应 `record:{index}`。
- `record:{index}` 内容与 `ResourceActionRecord.serialize()` 一致。
- `wedpr_sync_status_table` 状态正确流转。

### 7.1 已实现内容

- 已实现 Fabric2 写链适配：
  - `FabricResourceSyncImpl.sync(trigger, record)` 委托 Fabric2 writer 执行写链。
  - 写链前调用 `record.setTrigger(trigger)`。
  - 写链参数固定为 `AddRecord(record.serialize(), contractVersion)`。
  - `contractVersion` 读取 `wedpr.sync.recorder.contract_version`，默认值保持为 `1`。
- 已新增 Fabric2 写链协作者：
  - `FabricContractClient`：隔离 Fabric Gateway SDK 的最小链码提交接口。
  - `FabricGatewayContractClient`：生产环境适配 `FabricGatewayContext.getContract().submitTransaction()`。
  - `FabricResourceSyncWriter`：负责状态流转、链码调用和异常处理。
- 已对齐 BCOS3 本地状态流转：
  - 写链前：`WAITING_SUBMIT_TO_CHAIN`。
  - 提交成功后：`SUBMITTED_TO_CHAIN`。
  - Fabric Gateway 返回成功后：`SUBMITTED_TO_CHAIN_SUCCESS`。
  - Fabric Gateway 抛错后：`SUBMITTED_TO_CHAIN_FAILED`，并写入失败原因。
- 已调整 `WeDPRSyncConfig` 为 getter 懒加载：
  - Fabric2 写链不再因缺少 BCOS3 `wedpr.sync.recorder.factory.contract_address` 或 `wedpr.sync.sequencer.contract_address` 而启动失败。
  - BCOS3 路径调用对应 getter 时仍保持必填校验。

### 7.2 已实现源码清单

| 文件 | 说明 |
|------|------|
| `site/wedpr-components/sync/src/main/java/com/webank/wedpr/components/sync/impl/FabricResourceSyncImpl.java` | Fabric2 `ResourceSyncer` 写链入口 |
| `site/wedpr-components/sync/src/main/java/com/webank/wedpr/components/sync/impl/FabricResourceSyncWriter.java` | Fabric2 写链状态流转与链码调用 |
| `site/wedpr-components/sync/src/main/java/com/webank/wedpr/components/sync/impl/FabricContractClient.java` | Fabric 链码调用抽象 |
| `site/wedpr-components/sync/src/main/java/com/webank/wedpr/components/sync/impl/FabricGatewayContractClient.java` | Fabric Gateway Java SDK 适配器 |
| `site/wedpr-components/sync/src/main/java/com/webank/wedpr/components/sync/impl/WeDPRSyncConfig.java` | 同步配置改为 getter 懒加载，兼容 Fabric-only 配置 |
| `site/wedpr-components/sync/src/test/java/com/webank/wedpr/components/sync/impl/FabricResourceSyncImplTest.java` | Fabric2 写链功能测试 |

### 7.3 功能测试覆盖

已补充单元测试验证：

- 成功路径会提交 Fabric 链码方法 `AddRecord`。
- 写入链码的第一个参数等于 `record.serialize()`。
- 写入链码的第二个参数等于 `wedpr.sync.recorder.contract_version`。
- 成功路径状态流转为：
  - `WAITING_SUBMIT_TO_CHAIN`
  - `SUBMITTED_TO_CHAIN`
  - `SUBMITTED_TO_CHAIN_SUCCESS`
- 失败路径状态流转为：
  - `WAITING_SUBMIT_TO_CHAIN`
  - `SUBMITTED_TO_CHAIN_FAILED`
- 失败路径会记录 Fabric Gateway 异常原因并向上抛出 `WeDPRException`。
- 测试在不配置 BCOS3 合约地址的空 `WeDPRConfig` 下运行，验证 Fabric2 写链不依赖 BCOS3 地址配置。

测试命令：

```bash
./gradlew :wedpr-components-sync:test --tests com.webank.wedpr.components.sync.impl.FabricResourceSyncImplTest
```

### 7.4 Phase 3 边界

本阶段只完成 Java 侧写链适配。Fabric 链上事件消费、从 block number 恢复、`addRecordEvent` 解析和 `SyncWorker.push(record)` 属于 Phase4。

## 8. Phase 4：Fabric2 事件消费与恢复

目标：实现 Fabric2 链上事件消费，并恢复到 WeDPR 现有 `SyncWorker`。

状态：已完成。

新增类：`FabricResourceSyncEventHandler`

leader 行为：

- follower 不消费链上事件。
- leader 从已同步 block 后继续消费。
- leader 切换为 follower 时停止事件消费并清理未处理队列。

事件消费策略：

1. 优先使用 Fabric Gateway chaincode events。
2. 如果 Gateway 事件 API 无法稳定从指定 block 恢复，则使用 block service 扫描区块并解析交易/事件。
3. 起始位置来自 `wedpr_synced_block_number`。

消费流程：

1. 接收 `addRecordEvent`。
2. 从事件 payload 解析 `recordIndex` 和 `recordKey`。
3. 调用链码 `GetRecord(index)` 读取原始 JSON。
4. `ResourceActionRecord.deserialize(recordContent)`。
5. 设置：
   - `index = recordIndex`
   - `blockNumber = Fabric block number`
   - `transactionHash = Fabric transaction ID`
6. 推入 `SyncWorker.push(record)`。

恢复与幂等：

- `SyncWorker` 已按 `index` 顺序消费，并会跳过小于当前期望 index 的记录。
- Fabric2 消费端应避免无限重复推送同一区块事件。
- 若事件消费中断，重启后从 `wedpr_synced_block_number` 恢复。

验收标准：

- leader 能消费 Fabric2 事件并推入 `SyncWorker`。
- 资源按 index 顺序落库。
- 重启后能从已同步 block/index 恢复。
- 重复事件不会导致重复落库。

### 8.1 已实现内容

- 已新增 Fabric2 事件模型与监听适配：
  - `FabricResourceSyncEvent`：屏蔽 Fabric Gateway SDK 事件对象，保留事件名、payload、block number、transaction id。
  - `FabricResourceSyncEventHandler`：解析 `addRecordEvent`，调用链码 `GetRecord(index)` 读取原始 JSON，反序列化为 `ResourceActionRecord` 并补齐链侧元信息。
  - `FabricResourceSyncEventSubscriber`：基于 `Contract.addContractListener(startBlock, listener, "addRecordEvent")` 从恢复 block 开始订阅 Fabric 链码事件。
  - `FabricResourceRecordSink`：隔离 `SyncWorker.push(record)`，便于事件处理单元测试。
- 已扩展 `FabricContractClient`：
  - `evaluateTransaction()`：用于 `GetRecord(index)` 查询链上原始记录。
  - `addContractListener()`：用于从指定 Fabric block 订阅链码事件。
  - `removeContractListener()`：用于 leader 退位时取消事件监听。
- 已扩展 `FabricGatewayContractClient`：
  - 将 Fabric Gateway `ContractEvent` 转换为内部 `FabricResourceSyncEvent`。
  - 从 Fabric `TransactionEvent` 读取 block number 与 transaction id。
  - 保存 listener 映射，停止订阅时调用 Fabric Gateway `removeContractListener()`。
- 已接入 `FabricResourceSyncImpl.onLeaderSwitch()`：
  - 切换为 leader 时，从 `syncWorker.getResourceSyncStatus().getBlockNumber()` 恢复监听。
  - 切换为 follower 时停止 Fabric 事件监听。
  - 保留 `super.onLeaderSwitch()`，继续复用 `SyncWorker` 的队列清理与恢复逻辑。

### 8.2 已实现源码清单

| 文件 | 说明 |
|------|------|
| `site/wedpr-components/sync/src/main/java/com/webank/wedpr/components/sync/impl/FabricResourceSyncEvent.java` | Fabric2 内部事件值对象 |
| `site/wedpr-components/sync/src/main/java/com/webank/wedpr/components/sync/impl/FabricResourceSyncEventHandler.java` | Fabric2 事件 payload 解析、链上 record 查询与 `ResourceActionRecord` 构造 |
| `site/wedpr-components/sync/src/main/java/com/webank/wedpr/components/sync/impl/FabricResourceSyncEventSubscriber.java` | Fabric2 链码事件订阅与取消订阅 |
| `site/wedpr-components/sync/src/main/java/com/webank/wedpr/components/sync/impl/FabricResourceRecordSink.java` | 事件处理到 `SyncWorker` 的推送抽象 |
| `site/wedpr-components/sync/src/main/java/com/webank/wedpr/components/sync/impl/FabricContractClient.java` | 扩展 Fabric 链码查询与事件监听接口 |
| `site/wedpr-components/sync/src/main/java/com/webank/wedpr/components/sync/impl/FabricGatewayContractClient.java` | Fabric Gateway 事件 API 适配 |
| `site/wedpr-components/sync/src/main/java/com/webank/wedpr/components/sync/impl/FabricResourceSyncImpl.java` | leader/follower 切换时启动或停止 Fabric 事件订阅 |
| `site/wedpr-components/sync/src/test/java/com/webank/wedpr/components/sync/impl/FabricResourceSyncEventHandlerTest.java` | Fabric2 事件消费与 leader 切换测试 |

### 8.3 功能测试覆盖

已补充单元测试验证：

- 收到 `addRecordEvent` 后，会从 payload 中解析 `recordIndex`。
- 事件处理器会调用 `GetRecord(index)` 读取链上原始 JSON。
- `GetRecord(index)` 返回内容会按 `ResourceActionRecord.deserialize()` 反序列化，不改写业务 JSON。
- 推入 `SyncWorker` 前会补齐：
  - `index`
  - `blockNumber`
  - `transactionHash`
- 订阅器会从恢复的 block number 调用 `addContractListener(startBlock, "addRecordEvent", listener)`。
- 订阅器停止时会调用 `removeContractListener(listener)`。
- `FabricResourceSyncImpl` 切换为 leader 时启动 Fabric 事件订阅，切换为 follower 时停止订阅。

测试命令：

```bash
./gradlew :wedpr-components-sync:test --tests com.webank.wedpr.components.sync.impl.FabricResourceSyncEventHandlerTest
```

### 8.4 Phase 4 边界

本阶段完成 Fabric Gateway 事件订阅和事件恢复到 `SyncWorker`。页面配置、部署模板、Fabric test-network 部署说明和运维排障文档仍属于 Phase5 及后续阶段。

## 9. Phase 5：配置页面、部署模板与文档

目标：让 Fabric2 配置具备可部署、可维护能力。

状态：已完成。

后端配置接口：

- 扩展 `BlockchainConfigDTO`：
  - `chainType`
  - `fabricChannelName`
  - `fabricChaincodeName`
  - `fabricMspId`
  - `fabricNetworkConfigPath`
  - `fabricPeerEndpoint`
  - `fabricPeerHostOverride`
  - `fabricCertPath`
  - `fabricKeyPath`
- 扩展 `BlockchainConfigService`：
  - 按链类型读取配置。
  - BCOS3 继续读写 `config.toml`。
  - Fabric2 读写 `fabric2.toml`。

前端配置页面：

- 增加链类型选择：
  - FISCO BCOS 3
  - Hyperledger Fabric 2
- BCOS3 表单保持现状。
- Fabric2 表单展示 channel、chaincode、MSP、peer、证书和私钥路径。

部署模板：

- 扩展 `wedpr-builder`。
- 支持生成：
  - `wedpr.chain.type=fabric2`
  - `wedpr.chain.config_path=fabric2.toml`
  - `fabric2.toml`

文档：

- 新增 Fabric2 链码部署说明。
- 新增 Fabric2 配置说明。
- 新增 Fabric2 与 BCOS3 同步链路差异说明。
- 新增 Fabric2 常见问题排查。

验收标准：

- 用户可通过配置文件完成 Fabric2 接入。
- 用户可通过页面查看和保存 Fabric2 配置。
- 文档覆盖从 Fabric test-network 到 WeDPR 启动验证的完整流程。

### 9.1 已实现内容

- 已扩展 `BlockchainConfigDTO`，增加：
  - `chainType`
  - `chainConfigPath`
  - Fabric channel、chaincode、MSP、connection profile、peer、identity、cert/key、commit timeout 字段。
- 已扩展 `BlockchainConfigService`：
  - `fisco-bcos` 继续读写 `config.toml`。
  - `fabric2` 读写 `fabric2.toml`。
  - 保存 Fabric2 时写入 `wedpr.chain.type=fabric2` 和 `wedpr.chain.config_path=fabric2.toml`。
- 已扩展 WebUI 区块链配置页面：
  - 增加链类型选择。
  - BCOS3 表单保持原有字段。
  - Fabric2 表单展示 channel、chaincode、MSP、connection profile、peer、identity、cert/key。
- 已扩展 `wedpr-builder`：
  - 站点配置列表加入 `fabric2.toml`。
  - `config-example.toml` 增加 Fabric2 配置示例。
  - `wedpr.properties` 模板支持 `wedpr.chain.type` 和 `wedpr.chain.config_path` 参数化。
  - `fabric2.toml` 模板支持 Fabric 字段参数化。
- 已新增部署说明：
  - `docs/二次开发/fabric2配置与部署说明.md`

### 9.2 功能测试覆盖

已新增 `BlockchainConfigServiceTest`：

- 保存 Fabric2 配置后，`wedpr.properties` 包含：
  - `wedpr.chain.type=fabric2`
  - `wedpr.chain.config_path=fabric2.toml`
- 保存 Fabric2 配置后，会生成 `fabric2.toml` 并可重新加载 Fabric 字段。
- 保存 Fabric2 配置会拒绝反斜杠和换行等当前 TOML 解析器无法安全回读的字符。
- 保存 BCOS3 配置后，仍使用 `config.toml`，并保持 `wedpr.chain.type=fisco-bcos`。

测试命令：

```bash
./gradlew :wedpr-site:test --tests com.webank.wedpr.site.service.BlockchainConfigServiceTest
```

## 10. Phase 6：测试与回归

目标：验证 Fabric2 新路径可用，同时确保 BCOS3 不回退。

状态：已完成本地自动化测试覆盖；真实 Fabric test-network 多站点集成验证需在具备 Fabric 网络的环境执行。

单元测试：

- `ResourceActionRecord.serialize()/deserialize()` 兼容性。
- `FabricChainConfig` 解析 `fabric2.toml`。
- `FabricGatewayBuilder` 配置缺失和路径错误提示。
- `FabricResourceSyncImpl` 状态流转。

链码测试：

- `AddRecord` index 递增。
- `GetRecord(index)` 返回原文。
- `GetLatestIndex()` 返回最新 index。
- `addRecordEvent` payload 正确。

集成测试：

- 使用 Fabric test-network 部署 `wedpr_resource_sync`。
- 单站点创建 Dataset，验证链上保存 JSON。
- 多站点共享同一 channel/chaincode，验证资源同步。
- 覆盖 Dataset、Job、Authorization、Publish 四类资源。
- leader 切换后恢复同步。

BCOS3 回归：

- 默认配置仍走 BCOS3。
- 现有 `config.toml`、合约地址、事件订阅不受影响。
- 当前 Phase5 文档中的 BCOS3 验证流程继续通过。

验收标准：

- Fabric2 下四类资源同步通过。
- BCOS3 原有路径通过回归。
- Fabric2 异常配置不会影响 BCOS3 部署。

### 10.1 已实现自动化覆盖

- `ResourceActionRecordTest`：
  - 覆盖 Dataset、Job、Authorization、Publish 四类资源的 `serialize()/deserialize()` 原文兼容。
  - 覆盖未知字段兼容，确保链上旧/新版本 JSON 不影响当前字段解析。
- `BlockChainConfigTest`：
  - 覆盖未配置链类型时默认使用 `fisco-bcos` 和 `config.toml`。
  - 覆盖同一 JVM 内 `wedpr.chain.type` 和 `wedpr.chain.config_path` 切换后可立即生效，避免 Fabric2 异常配置污染 BCOS3 回归。
- `FabricChainConfigTest`：
  - 覆盖 `fabric2.toml` 中 channel、chaincode、MSP、connection profile、peer、identity、cert/key、commit timeout 的解析。
  - 覆盖缺失必填字段和非法 `commitTimeoutMs` 的错误提示。
- `FabricGatewayBuilderTest`：
  - 覆盖 Fabric identity 证书/私钥路径缺失时的可定位错误。
- `FabricResourceSyncImplTest`：
  - 覆盖 Fabric2 写链时提交 `ResourceActionRecord.serialize()` 原文。
  - 覆盖提交成功/失败的状态流转。
- `FabricResourceSyncEventHandlerTest`：
  - 覆盖 `addRecordEvent` 后按 index 读取链上原文并推入 `SyncWorker`。
  - 覆盖 leader/follower 切换时订阅和取消订阅。
- Fabric 链码 Go 测试：
  - 覆盖 `AddRecord` index 递增。
  - 覆盖 `GetRecord(index)` 返回原文。
  - 覆盖 `GetLatestIndex()` 返回最新 index。
  - 覆盖 `addRecordEvent` payload 中 `recordIndex`、`contractVersion`、`recordKey`。

### 10.2 已执行测试命令

```bash
./gradlew :wedpr-components-blockchain:test \
  --tests com.webank.wedpr.components.blockchain.BlockChainConfigTest \
  --tests com.webank.wedpr.components.blockchain.fabric.FabricChainConfigTest \
  --tests com.webank.wedpr.components.blockchain.fabric.FabricGatewayBuilderTest

./gradlew :wedpr-components-sync:test \
  --tests com.webank.wedpr.components.sync.core.ResourceActionRecordTest \
  --tests com.webank.wedpr.components.sync.impl.FabricResourceSyncImplTest \
  --tests com.webank.wedpr.components.sync.impl.FabricResourceSyncEventHandlerTest

./gradlew :wedpr-site:test --tests com.webank.wedpr.site.service.BlockchainConfigServiceTest

docker run --rm -e GOPROXY=https://goproxy.cn,direct \
  -v /root/WeDPR/WeDPR-Client/site/wedpr-fabric-chaincode/wedpr_resource_sync:/workspace \
  -w /workspace golang:1.20 go test ./...
```

### 10.3 外部集成验证项

以下验证依赖运行中的 Fabric test-network、已部署的 `wedpr_resource_sync` 链码，以及多站点 WeDPR 环境，当前本地单元测试不直接启动这些外部组件：

- 使用 Fabric test-network 部署 `wedpr_resource_sync`。
- 单站点创建 Dataset，验证链上保存的 JSON 等于 `ResourceActionRecord.serialize()` 原文。
- 多站点共享同一 channel/chaincode，验证 Dataset、Job、Authorization、Publish 四类资源同步。
- leader 切换后，从 `wedpr_synced_block_number` 恢复订阅并继续同步。

## 11. Phase 7：灰度上线与运维补充

目标：补齐上线、排障和回滚说明。

状态：已完成站点端只读运维自检接口、自动化测试和部署文档补充。

上线策略：

- 新部署环境可直接选择 Fabric2。
- 存量 BCOS3 环境不自动迁移。
- 同一环境不支持 BCOS3/Fabric2 双写。

运维检查项：

- Fabric peer 连通性。
- Fabric orderer 连通性。
- channel 是否存在。
- chaincode 是否已部署。
- MSP ID 是否正确。
- TLS 证书是否匹配。
- identity cert/key 是否可用。
- `wedpr_synced_block_number` 是否持续推进。
- `wedpr_sync_status_table` 是否存在失败记录。

常见问题：

- Fabric Gateway 连接失败：检查 peer endpoint、TLS CA、host override。
- 交易背书失败：检查 chaincode、endorsement policy、用户身份。
- commit 超时：检查 orderer、peer event 服务、commit timeout。
- 事件消费中断：检查 leader 状态、block number、Gateway event stream。
- index 卡住：检查是否缺失某个 index 对应事件或记录。

回滚策略：

- 切回 `wedpr.chain.type=fisco-bcos`。
- 恢复 BCOS3 `config.toml` 和合约地址配置。
- 重启 `wedpr-site`。
- 注意：Fabric2 链上历史不会自动迁移回 BCOS3。

验收标准：

- 运维人员可定位 Fabric 连接失败、链码调用失败、事件消费中断、同步 index 卡住等问题。
- 回滚 BCOS3 路径可执行。

### 11.1 已实现内容

- `BlockchainConfigService.checkOperations()`：
  - 返回当前链类型、ready 状态、已通过检查、警告、错误和回滚步骤。
  - Fabric2 路径检查 `fabric2.toml`、channel、chaincode、MSP、connection profile、identity cert/key、commit timeout。
  - BCOS3 路径检查 `config.toml`、group id、合约地址和 peers，并提示当前 Fabric2 灰度配置不会生效。
- `GET /api/blockchain/checkOperations`：
  - 只读接口，不发起 Fabric 交易，不修改配置。
  - 可供 WebUI、脚本或上线检查流程调用。
- `docs/二次开发/fabric2配置与部署说明.md`：
  - 补充运维自检接口说明。
  - 补充 Fabric peer/orderer/channel/chaincode/事件同步检查项。
  - 补充 BCOS3 回滚步骤和 Fabric2 历史不自动迁移说明。

### 11.2 已实现自动化覆盖

- `BlockchainConfigServiceTest.checkFabric2OperationsShouldReportLocalReadinessAndRollbackSteps`：
  - 覆盖 Fabric2 本地配置完整时 ready=true。
  - 覆盖 connection profile、identity cert/key、回滚步骤和外部 Fabric 网络侧检查提示。
- `BlockchainConfigServiceTest.checkFabric2OperationsShouldReportMissingIdentityFiles`：
  - 覆盖 identity cert/key 缺失时 ready=false，并保留已通过的 connection profile 检查。
- `BlockchainConfigServiceTest.checkBcosOperationsShouldReportRollbackTargetReady`：
  - 覆盖 BCOS3 路径的回滚目标状态和 Fabric2 灰度不生效提示。

### 11.3 已执行测试命令

```bash
./gradlew :wedpr-site:test --tests com.webank.wedpr.site.service.BlockchainConfigServiceTest
```

## 12. 参考资料

- Hyperledger Fabric 官方文档：https://hyperledger-fabric.readthedocs.io/
- Hyperledger Fabric 应用接入文档：https://hyperledger-fabric.readthedocs.io/en/latest/write_first_app.html
- Hyperledger Fabric 事件服务文档：https://hyperledger-fabric.readthedocs.io/en/latest/peer_event_services.html
- Fabric Gateway Java API：https://hyperledger.github.io/fabric-gateway/main/api/java/
- WeCross-Fabric2-Stub：https://github.com/WeBankBlockchain/WeCross-Fabric2-Stub
- 当前 BCOS3 链上同步文档：`docs/architecture/phase5_blockchain_contract_deploy_and_onchain_data_sync.md`
- 当前站点端部署文档：`docs/站点端本地构建与服务器部署指南.md`
