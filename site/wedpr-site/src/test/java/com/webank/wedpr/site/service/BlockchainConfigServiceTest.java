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
 */
package com.webank.wedpr.site.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.webank.wedpr.common.config.WeDPRConfig;
import com.webank.wedpr.common.utils.WeDPRException;
import com.webank.wedpr.components.blockchain.BlockChainConfig;
import com.webank.wedpr.site.service.model.BlockchainConfigDTO;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Properties;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class BlockchainConfigServiceTest {
    @Rule public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private String oldServiceConfigPath;

    @Before
    public void setUp() {
        this.oldServiceConfigPath = System.getProperty("serviceConfigPath");
        WeDPRConfig.setConfig(new Properties());
    }

    @After
    public void tearDown() {
        if (this.oldServiceConfigPath == null) {
            System.clearProperty("serviceConfigPath");
        } else {
            System.setProperty("serviceConfigPath", this.oldServiceConfigPath);
        }
    }

    @Test
    public void saveAndLoadFabric2ConfigShouldUseFabricToml() throws Exception {
        Path configDir = temporaryFolder.newFolder("conf").toPath();
        System.setProperty("serviceConfigPath", configDir.toString());
        BlockchainConfigService service = new BlockchainConfigService();
        BlockchainConfigDTO request = buildFabric2Config();
        request.setFabricCertPath("conf/fabric/users/User1/quoted\"cert.pem");

        service.saveConfig(request);
        BlockchainConfigDTO loaded = service.loadConfig();

        assertEquals(BlockChainConfig.CHAIN_TYPE_FABRIC2, loaded.getChainType());
        assertEquals("fabric2.toml", loaded.getChainConfigPath());
        assertEquals("mychannel", loaded.getFabricChannelName());
        assertEquals("wedpr_resource_sync", loaded.getFabricChaincodeName());
        assertEquals("Org1MSP", loaded.getFabricMspId());
        assertEquals("conf/fabric/connection.yaml", loaded.getFabricNetworkConfigPath());
        assertEquals("conf/fabric/users/User1/quoted\"cert.pem", loaded.getFabricCertPath());

        String propertiesContent =
                new String(
                        Files.readAllBytes(configDir.resolve("wedpr.properties")),
                        StandardCharsets.UTF_8);
        assertTrue(propertiesContent.contains("wedpr.chain.type=fabric2"));
        assertTrue(propertiesContent.contains("wedpr.chain.config_path=fabric2.toml"));

        String fabricTomlContent =
                new String(
                        Files.readAllBytes(configDir.resolve("fabric2.toml")),
                        StandardCharsets.UTF_8);
        assertTrue(fabricTomlContent.contains("channelName = \"mychannel\""));
        assertTrue(fabricTomlContent.contains("chaincodeName = \"wedpr_resource_sync\""));
        assertTrue(
                fabricTomlContent.contains(
                        "certPath = \"conf/fabric/users/User1/quoted\\\"cert.pem\""));
    }

    @Test
    public void saveFabric2ConfigShouldRejectTomlUnsafePathCharacters() throws Exception {
        Path configDir = temporaryFolder.newFolder("conf").toPath();
        System.setProperty("serviceConfigPath", configDir.toString());
        BlockchainConfigService service = new BlockchainConfigService();
        BlockchainConfigDTO request = buildFabric2Config();
        request.setFabricKeyPath("conf\\fabric\\users\\User1\\key.pem");

        try {
            service.saveConfig(request);
            fail("Expected WeDPRException for unsafe Fabric key path");
        } catch (WeDPRException e) {
            assertTrue(e.getMessage().contains("Fabric keyPath 不支持反斜杠"));
        }
    }

    @Test
    public void saveBcosConfigShouldKeepConfigTomlPath() throws Exception {
        Path configDir = temporaryFolder.newFolder("conf").toPath();
        System.setProperty("serviceConfigPath", configDir.toString());
        BlockchainConfigService service = new BlockchainConfigService();
        BlockchainConfigDTO request = buildBcosConfig();

        service.saveConfig(request);
        BlockchainConfigDTO loaded = service.loadConfig();

        assertEquals(BlockChainConfig.CHAIN_TYPE_FISCO_BCOS, loaded.getChainType());
        assertEquals("config.toml", loaded.getChainConfigPath());
        assertTrue(Files.exists(configDir.resolve("config.toml")));
        String propertiesContent =
                new String(
                        Files.readAllBytes(configDir.resolve("wedpr.properties")),
                        StandardCharsets.UTF_8);
        assertTrue(propertiesContent.contains("wedpr.chain.type=fisco-bcos"));
        assertTrue(propertiesContent.contains("wedpr.chain.config_path=config.toml"));
    }

    @Test
    public void checkFabric2OperationsShouldReportLocalReadinessAndRollbackSteps()
            throws Exception {
        Path configDir = temporaryFolder.newFolder("conf").toPath();
        Files.createDirectories(configDir.resolve("fabric/users/User1"));
        Files.write(configDir.resolve("fabric/connection.yaml"), Arrays.asList("name: test"));
        Files.write(configDir.resolve("fabric/users/User1/cert.pem"), Arrays.asList("cert"));
        Files.write(configDir.resolve("fabric/users/User1/key.pem"), Arrays.asList("key"));
        System.setProperty("serviceConfigPath", configDir.toString());
        BlockchainConfigService service = new BlockchainConfigService();
        BlockchainConfigDTO request = buildFabric2Config();

        service.saveConfig(request);
        BlockchainConfigDTO.OperationsCheckResult result = service.checkOperations();

        assertEquals(BlockChainConfig.CHAIN_TYPE_FABRIC2, result.getChainType());
        assertTrue(result.isReady());
        assertTrue(result.getErrors().isEmpty());
        assertTrue(result.getPassedChecks().contains("fabric2.toml 已存在并可读取"));
        assertTrue(result.getPassedChecks().contains("Fabric connection profile 文件存在"));
        assertTrue(result.getPassedChecks().contains("Fabric identity cert/key 文件存在"));
        assertTrue(result.getWarnings().contains("请在 Fabric 网络中确认 channel 已存在并已加入 peer"));
        assertTrue(result.getRollbackSteps().contains("将 wedpr.chain.type 切回 fisco-bcos"));
        assertTrue(result.getRollbackSteps().contains("将 wedpr.chain.config_path 切回 config.toml"));
    }

    @Test
    public void checkFabric2OperationsShouldReportMissingIdentityFiles() throws Exception {
        Path configDir = temporaryFolder.newFolder("conf").toPath();
        Files.createDirectories(configDir.resolve("fabric"));
        Files.write(configDir.resolve("fabric/connection.yaml"), Arrays.asList("name: test"));
        System.setProperty("serviceConfigPath", configDir.toString());
        BlockchainConfigService service = new BlockchainConfigService();
        BlockchainConfigDTO request = buildFabric2Config();

        service.saveConfig(request);
        BlockchainConfigDTO.OperationsCheckResult result = service.checkOperations();

        assertEquals(BlockChainConfig.CHAIN_TYPE_FABRIC2, result.getChainType());
        assertFalse(result.isReady());
        assertTrue(
                result.getErrors()
                        .contains("Fabric certPath 文件不存在: conf/fabric/users/User1/cert.pem"));
        assertTrue(
                result.getErrors()
                        .contains("Fabric keyPath 文件不存在: conf/fabric/users/User1/key.pem"));
        assertTrue(result.getPassedChecks().contains("Fabric connection profile 文件存在"));
    }

    @Test
    public void checkBcosOperationsShouldReportRollbackTargetReady() throws Exception {
        Path configDir = temporaryFolder.newFolder("conf").toPath();
        System.setProperty("serviceConfigPath", configDir.toString());
        BlockchainConfigService service = new BlockchainConfigService();
        BlockchainConfigDTO request = buildBcosConfig();

        service.saveConfig(request);
        BlockchainConfigDTO.OperationsCheckResult result = service.checkOperations();

        assertEquals(BlockChainConfig.CHAIN_TYPE_FISCO_BCOS, result.getChainType());
        assertTrue(result.isReady());
        assertTrue(result.getPassedChecks().contains("BCOS3 config.toml 已存在"));
        assertTrue(result.getWarnings().contains("当前为 BCOS3 路径，Fabric2 灰度配置不会生效"));
        assertTrue(result.getRollbackSteps().contains("当前已处于 BCOS3 路径，无需回滚链类型"));
    }

    private BlockchainConfigDTO buildBcosConfig() {
        BlockchainConfigDTO request = new BlockchainConfigDTO();
        request.setChainType(BlockChainConfig.CHAIN_TYPE_FISCO_BCOS);
        request.setChainGroupId("group0");
        request.setRecorderFactoryContractAddress("0x1234");
        request.setSequencerContractAddress("0x5678");
        request.setNetworkPeers(Arrays.asList("127.0.0.1:20200"));
        request.setNetworkDefaultGroup("group0");
        return request;
    }

    private BlockchainConfigDTO buildFabric2Config() {
        BlockchainConfigDTO request = new BlockchainConfigDTO();
        request.setChainType(BlockChainConfig.CHAIN_TYPE_FABRIC2);
        request.setFabricChannelName("mychannel");
        request.setFabricChaincodeName("wedpr_resource_sync");
        request.setFabricMspId("Org1MSP");
        request.setFabricNetworkConfigPath("conf/fabric/connection.yaml");
        request.setFabricPeerEndpoint("localhost:7051");
        request.setFabricPeerHostOverride("peer0.org1.example.com");
        request.setFabricIdentityLabel("wedpr-fabric-user");
        request.setFabricCertPath("conf/fabric/users/User1/cert.pem");
        request.setFabricKeyPath("conf/fabric/users/User1/key.pem");
        request.setFabricCommitTimeoutMs(30000L);
        return request;
    }
}
