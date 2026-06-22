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

import java.math.BigInteger;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

class FabricResourceSyncEventSubscriber {
    private static final Logger logger =
            LoggerFactory.getLogger(FabricResourceSyncEventSubscriber.class);

    private final FabricContractClient fabricContractClient;
    private final FabricResourceSyncEventHandler eventHandler;
    private Consumer<FabricResourceSyncEvent> listener;

    FabricResourceSyncEventSubscriber(
            FabricContractClient fabricContractClient,
            FabricResourceSyncEventHandler eventHandler) {
        this.fabricContractClient = fabricContractClient;
        this.eventHandler = eventHandler;
    }

    synchronized void start(BigInteger startBlock) throws Exception {
        stop();
        this.listener =
                this.fabricContractClient.addContractListener(
                        startBlock,
                        FabricResourceSyncEventHandler.ADD_RECORD_EVENT_NAME,
                        this::onReceiveEvent);
        logger.info("Start Fabric2 resource sync event subscriber, startBlock: {}", startBlock);
    }

    synchronized void stop() {
        if (this.listener == null) {
            return;
        }
        this.fabricContractClient.removeContractListener(this.listener);
        this.listener = null;
        logger.info("Stop Fabric2 resource sync event subscriber");
    }

    private void onReceiveEvent(FabricResourceSyncEvent event) {
        try {
            this.eventHandler.onReceiveEvent(event);
        } catch (Exception e) {
            logger.warn("Handle Fabric2 resource sync event failed, event: {}, error: ", event, e);
        }
    }
}
