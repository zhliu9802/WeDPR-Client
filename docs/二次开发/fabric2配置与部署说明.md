# Fabric2 配置与部署说明

本文说明 WeDPR 站点端如何通过配置文件接入 Hyperledger Fabric 2。

## 配置入口

`conf/wedpr.properties`：

```properties
wedpr.chain.type=fabric2
wedpr.chain.config_path=fabric2.toml
```

`wedpr.chain.type` 可选值：

- `fisco-bcos`：默认 BCOS3 路径，读取 `config.toml`。
- `fabric2`：Fabric2 路径，读取 `fabric2.toml`。

## fabric2.toml

```toml
[fabric]
channelName = "mychannel"
chaincodeName = "wedpr_resource_sync"
mspId = "Org1MSP"
networkConfigPath = "conf/fabric/connection.yaml"
peerEndpoint = "localhost:7051"
peerHostOverride = "peer0.org1.example.com"

[identity]
identityLabel = "wedpr-fabric-user"
certPath = "conf/fabric/users/User1@org1.example.com/msp/signcerts/cert.pem"
keyPath = "conf/fabric/users/User1@org1.example.com/msp/keystore/key.pem"

[options]
commitTimeoutMs = 30000
```

路径配置请使用 Linux 风格分隔符 `/`。当前站点端使用 `toml4j 0.7.2` 读取 TOML，页面保存会拒绝反斜杠和换行等控制字符，避免生成无法回读或可被注入的 `fabric2.toml`。

## Fabric Test Network 验证流程

1. 启动 Fabric test-network，并创建 channel。
2. 部署链码 `site/wedpr-fabric-chaincode/wedpr_resource_sync`。
3. 将 connection profile、用户证书和私钥复制到 `wedpr-site/conf/fabric/`。
4. 配置 `wedpr.chain.type=fabric2` 与 `fabric2.toml`。
5. 重启 `wedpr-site`。
6. 创建 Dataset/Job/Authorization/Publish 资源，检查 Fabric world state 中的 `record:{index}` 是否保存了 `ResourceActionRecord.serialize()` 原文。

## 运维自检

站点端提供只读自检接口：

```text
GET /api/blockchain/checkOperations
```

接口不会发起 Fabric 交易，也不会修改配置。它用于上线前快速检查本地配置是否具备启动条件：

- 当前链类型。
- `fabric2.toml` 是否存在并可读。
- Fabric channel、chaincode、MSP、identity、commit timeout 是否已配置。
- connection profile、identity cert、identity key 文件是否存在并可读。
- BCOS3 回滚步骤。

Fabric peer、orderer、channel、chaincode、背书策略和事件流需要在 Fabric 网络侧继续验证。上线前至少确认：

- peer endpoint 与 TLS CA 匹配。
- orderer 可提交交易。
- channel 已创建，目标 peer 已加入 channel。
- `wedpr_resource_sync` chaincode 已部署并可被当前身份调用。
- `wedpr_synced_block_number` 持续推进。
- `wedpr_sync_status_table` 没有持续失败记录。

## 灰度上线与回滚

- 新部署环境可直接配置 `wedpr.chain.type=fabric2`。
- 存量 BCOS3 环境不自动迁移，也不支持同一环境 BCOS3/Fabric2 双写。
- 灰度期间保留原 BCOS3 `config.toml` 和合约地址配置，便于快速回滚。

回滚到 BCOS3：

1. 将 `wedpr.chain.type` 切回 `fisco-bcos`。
2. 将 `wedpr.chain.config_path` 切回 `config.toml`。
3. 恢复 BCOS3 `config.toml`、`ResourceLogRecordFactory` 和 `ResourceSequencer` 合约地址。
4. 重启 `wedpr-site`。
5. 确认 BCOS3 事件订阅和 `wedpr_synced_block_number` 恢复推进。

注意：Fabric2 链上历史不会自动迁移回 BCOS3。回滚只切换后续同步路径。

## 常见问题

- Gateway 连接失败：检查 `networkConfigPath`、TLS CA、peer endpoint 和 host override。
- 背书失败：检查 chaincode 名称、channel、MSP ID 和用户身份权限。
- Commit 超时：检查 orderer、peer event service 和 `commitTimeoutMs`。
- 事件不同步：检查 leader 状态、`wedpr_synced_block_number`、chaincode event `addRecordEvent`。
- Index 卡住：检查链码 `latestIndex`、`record:{index}` 是否连续，以及本地 `wedpr_resource_log_index`。
