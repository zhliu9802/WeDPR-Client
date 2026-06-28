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
package com.webank.wedpr.components.blockchain.fabric;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.webank.wedpr.common.config.WeDPRConfig;
import com.webank.wedpr.common.utils.WeDPRException;
import com.webank.wedpr.components.blockchain.BlockChainConfig;
import java.util.Properties;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class FabricChainConfigTest {
    private Properties oldConfig;

    @Before
    public void setUp() {
        oldConfig = WeDPRConfig.getConfig();
        WeDPRConfig.setConfig(new Properties());
    }

    @After
    public void tearDown() {
        WeDPRConfig.setConfig(oldConfig);
    }

    @Test
    public void loadShouldParseFabricTomlFromClasspath() throws Exception {
        FabricChainConfig config = FabricChainConfig.load("fabric-test/valid-fabric2.toml");

        assertEquals("mychannel", config.getChannelName());
        assertEquals("wedpr_resource_sync", config.getChaincodeName());
        assertEquals("Org1MSP", config.getMspId());
        assertEquals("fabric-test/connection.yaml", config.getNetworkConfigPath());
        assertEquals("localhost:7051", config.getPeerEndpoint());
        assertEquals("peer0.org1.example.com", config.getPeerHostOverride());
        assertEquals("wedpr-fabric-user", config.getIdentityLabel());
        assertEquals("fabric-test/cert.pem", config.getCertPath());
        assertEquals("fabric-test/key.pem", config.getKeyPath());
        assertEquals(Long.valueOf(30000), config.getCommitTimeoutMs());
    }

    @Test
    public void loadShouldUseConfiguredChainConfigPath() throws Exception {
        WeDPRConfig.set("wedpr.chain.type", BlockChainConfig.CHAIN_TYPE_FABRIC2);
        WeDPRConfig.set("wedpr.chain.config_path", "fabric-test/valid-fabric2.toml");

        FabricChainConfig config = FabricChainConfig.load();

        assertEquals("mychannel", config.getChannelName());
        assertEquals("fabric-test/connection.yaml", config.getNetworkConfigPath());
    }

    @Test
    public void loadShouldRejectMissingRequiredConfig() {
        try {
            FabricChainConfig.load("fabric-test/missing-channel-fabric2.toml");
            fail("expected missing channel validation error");
        } catch (WeDPRException e) {
            assertTrue(e.getMessage().contains("fabric.channelName is required"));
        }
    }

    @Test
    public void loadShouldRejectInvalidCommitTimeout() {
        try {
            FabricChainConfig.load("fabric-test/invalid-timeout-fabric2.toml");
            fail("expected invalid timeout validation error");
        } catch (WeDPRException e) {
            assertTrue(e.getMessage().contains("options.commitTimeoutMs must be positive"));
        }
    }
}
