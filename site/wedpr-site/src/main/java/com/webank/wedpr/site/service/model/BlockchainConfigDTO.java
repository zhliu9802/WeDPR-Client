/*
 * Copyright 2017-2025  [webank-wedpr]
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License
 * is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express
 * or implied. See the License for the specific language governing permissions and limitations under
 * the License.
 *
 */
package com.webank.wedpr.site.service.model;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** 区块链在线配置 DTO，对应 wedpr.properties 与 config.toml 中的链相关字段 */
@Data
public class BlockchainConfigDTO {
    // wedpr.properties
    private String chainType = "fisco-bcos";
    private String chainConfigPath = "config.toml";
    private String chainGroupId = "group0";
    private String recorderFactoryContractAddress = "";
    private String sequencerContractAddress = "";
    private Integer recorderContractVersion = 1;
    private Integer syncQueueLimit = 100000;
    private Integer syncWorkerIdleMs = 10;
    private Integer leaderElectionKeepAliveSeconds = 30;
    private Integer leaderElectionExpireSeconds = 60;

    // config.toml [network]
    private String networkDefaultGroup = "group0";
    private List<String> networkPeers = new ArrayList<>();
    private String networkMessageTimeout = "10000";

    // config.toml [cryptoMaterial]
    private String cryptoCertPath = "conf";
    private String cryptoDisableSsl = "false";
    private String cryptoUseSmCrypto = "false";

    // fabric2.toml [fabric]
    private String fabricChannelName = "mychannel";
    private String fabricChaincodeName = "wedpr_resource_sync";
    private String fabricMspId = "Org1MSP";
    private String fabricNetworkConfigPath = "conf/fabric/connection.yaml";
    private String fabricPeerEndpoint = "localhost:7051";
    private String fabricPeerHostOverride = "peer0.org1.example.com";

    // fabric2.toml [identity]
    private String fabricIdentityLabel = "wedpr-fabric-user";
    private String fabricCertPath =
            "conf/fabric/users/User1@org1.example.com/msp/signcerts/cert.pem";
    private String fabricKeyPath = "conf/fabric/users/User1@org1.example.com/msp/keystore/key.pem";

    // fabric2.toml [options]
    private Long fabricCommitTimeoutMs = 30000L;

    // 配置文件路径（只读，供前端展示）
    private String configDir = "";
    private String propertiesFile = "";
    private String tomlFile = "";
    private String fabricTomlFile = "";

    /** 保存后是否自动重启 wedpr-site（仅请求参数，不写入配置文件） */
    private Boolean restartSite = false;

    /** Fabric2/BCOS3 运维上线前只读自检结果 */
    @Data
    public static class OperationsCheckResult {
        private String chainType = "fisco-bcos";
        private boolean ready = true;
        private List<String> passedChecks = new ArrayList<>();
        private List<String> warnings = new ArrayList<>();
        private List<String> errors = new ArrayList<>();
        private List<String> rollbackSteps = new ArrayList<>();
    }
}
