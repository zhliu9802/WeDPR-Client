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
package com.webank.wedpr.components.sync.impl;

import com.webank.wedpr.components.blockchain.fabric.FabricGatewayBuilder;

class FabricGatewayContractClient implements FabricContractClient {
    private final FabricGatewayBuilder.FabricGatewayContext fabricGatewayContext;

    FabricGatewayContractClient(FabricGatewayBuilder.FabricGatewayContext fabricGatewayContext) {
        this.fabricGatewayContext = fabricGatewayContext;
    }

    @Override
    public byte[] submitTransaction(String functionName, String... args) throws Exception {
        return this.fabricGatewayContext.getContract().submitTransaction(functionName, args);
    }

    @Override
    public void close() {
        this.fabricGatewayContext.close();
    }
}
