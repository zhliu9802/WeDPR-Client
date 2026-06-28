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

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.webank.wedpr.common.utils.WeDPRException;
import org.junit.Test;

public class FabricGatewayBuilderTest {
    @Test
    public void buildShouldReportMissingIdentityResourcePath() {
        FabricChainConfig config = new FabricChainConfig();
        config.setChannelName("mychannel");
        config.setChaincodeName("wedpr_resource_sync");
        config.setMspId("Org1MSP");
        config.setNetworkConfigPath("fabric-test/connection.yaml");
        config.setIdentityLabel("wedpr-fabric-user");
        config.setCertPath("fabric-test/missing-cert.pem");
        config.setKeyPath("fabric-test/missing-key.pem");
        config.setCommitTimeoutMs(30000L);

        try {
            FabricGatewayBuilder.build(config);
            fail("expected missing cert path error");
        } catch (Exception e) {
            assertTrue(e instanceof WeDPRException);
            assertTrue(e.getMessage().contains("fabric-test/missing-cert.pem"));
        }
    }
}
