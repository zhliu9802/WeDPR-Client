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
import java.math.BigInteger;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Consumer;
import org.hyperledger.fabric.gateway.ContractEvent;
import org.hyperledger.fabric.sdk.BlockEvent;

class FabricGatewayContractClient implements FabricContractClient {
    private final FabricGatewayBuilder.FabricGatewayContext fabricGatewayContext;
    private final ConcurrentMap<Consumer<FabricResourceSyncEvent>, Consumer<ContractEvent>>
            contractEventListeners = new ConcurrentHashMap<>();

    FabricGatewayContractClient(FabricGatewayBuilder.FabricGatewayContext fabricGatewayContext) {
        this.fabricGatewayContext = fabricGatewayContext;
    }

    @Override
    public byte[] submitTransaction(String functionName, String... args) throws Exception {
        return this.fabricGatewayContext.getContract().submitTransaction(functionName, args);
    }

    @Override
    public byte[] evaluateTransaction(String functionName, String... args) throws Exception {
        return this.fabricGatewayContext.getContract().evaluateTransaction(functionName, args);
    }

    @Override
    public Consumer<FabricResourceSyncEvent> addContractListener(
            BigInteger startBlock,
            String eventName,
            Consumer<FabricResourceSyncEvent> eventConsumer)
            throws Exception {
        Consumer<ContractEvent> fabricListener =
                contractEvent -> eventConsumer.accept(toFabricResourceSyncEvent(contractEvent));
        Consumer<ContractEvent> registeredListener =
                this.fabricGatewayContext
                        .getContract()
                        .addContractListener(startBlock.longValue(), fabricListener, eventName);
        this.contractEventListeners.put(eventConsumer, registeredListener);
        return eventConsumer;
    }

    @Override
    public void removeContractListener(Consumer<FabricResourceSyncEvent> listener) {
        Consumer<ContractEvent> registeredListener = this.contractEventListeners.remove(listener);
        if (registeredListener != null) {
            this.fabricGatewayContext.getContract().removeContractListener(registeredListener);
        }
    }

    private FabricResourceSyncEvent toFabricResourceSyncEvent(ContractEvent contractEvent) {
        BlockEvent.TransactionEvent transactionEvent = contractEvent.getTransactionEvent();
        Optional<byte[]> payload = contractEvent.getPayload();
        return new FabricResourceSyncEvent(
                contractEvent.getName(),
                payload.orElse(new byte[0]),
                BigInteger.valueOf(transactionEvent.getBlockEvent().getBlockNumber()),
                transactionEvent.getTransactionID());
    }

    @Override
    public void close() {
        this.fabricGatewayContext.close();
    }
}
