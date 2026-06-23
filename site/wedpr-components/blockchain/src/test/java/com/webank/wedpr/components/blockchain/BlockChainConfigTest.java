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
package com.webank.wedpr.components.blockchain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.webank.wedpr.common.config.WeDPRConfig;
import java.util.Properties;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class BlockChainConfigTest {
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
    public void defaultConfigShouldUseBcos3Path() {
        assertEquals(BlockChainConfig.CHAIN_TYPE_FISCO_BCOS, BlockChainConfig.getChainType());
        assertTrue(BlockChainConfig.isFiscoBcos());
        assertFalse(BlockChainConfig.isFabric2());
        assertEquals("config.toml", BlockChainConfig.getChainConfigPath());
    }

    @Test
    public void chainTypeAndConfigPathShouldFollowRuntimeConfigChanges() {
        WeDPRConfig.set("wedpr.chain.type", BlockChainConfig.CHAIN_TYPE_FABRIC2);
        WeDPRConfig.set("wedpr.chain.config_path", "fabric2.toml");

        assertEquals(BlockChainConfig.CHAIN_TYPE_FABRIC2, BlockChainConfig.getChainType());
        assertFalse(BlockChainConfig.isFiscoBcos());
        assertTrue(BlockChainConfig.isFabric2());
        assertEquals("fabric2.toml", BlockChainConfig.getChainConfigPath());

        WeDPRConfig.set("wedpr.chain.type", BlockChainConfig.CHAIN_TYPE_FISCO_BCOS);
        WeDPRConfig.set("wedpr.chain.config_path", "config.toml");

        assertEquals(BlockChainConfig.CHAIN_TYPE_FISCO_BCOS, BlockChainConfig.getChainType());
        assertTrue(BlockChainConfig.isFiscoBcos());
        assertFalse(BlockChainConfig.isFabric2());
        assertEquals("config.toml", BlockChainConfig.getChainConfigPath());
    }
}
