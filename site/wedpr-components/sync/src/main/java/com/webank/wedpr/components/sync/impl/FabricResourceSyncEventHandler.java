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

import com.webank.wedpr.common.utils.ObjectMapperFactory;
import com.webank.wedpr.components.sync.core.ResourceActionRecord;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import lombok.Data;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

class FabricResourceSyncEventHandler {
    static final String ADD_RECORD_EVENT_NAME = "addRecordEvent";
    private static final String GET_RECORD_FUNCTION = "GetRecord";
    private static final Logger logger =
            LoggerFactory.getLogger(FabricResourceSyncEventHandler.class);

    private final FabricContractClient fabricContractClient;
    private final FabricResourceRecordSink recordSink;

    FabricResourceSyncEventHandler(
            FabricContractClient fabricContractClient, FabricResourceRecordSink recordSink) {
        this.fabricContractClient = fabricContractClient;
        this.recordSink = recordSink;
    }

    void onReceiveEvent(FabricResourceSyncEvent event) throws Exception {
        if (!ADD_RECORD_EVENT_NAME.equals(event.getName())) {
            logger.debug("Ignore Fabric2 event, eventName: {}", event.getName());
            return;
        }
        AddRecordEventPayload payload =
                ObjectMapperFactory.getObjectMapper()
                        .readValue(event.getPayload(), AddRecordEventPayload.class);
        byte[] recordContent =
                this.fabricContractClient.evaluateTransaction(
                        GET_RECORD_FUNCTION, payload.getRecordIndex());
        ResourceActionRecord record =
                ResourceActionRecord.deserialize(new String(recordContent, StandardCharsets.UTF_8));
        record.setIndex(new BigInteger(payload.getRecordIndex()));
        record.setBlockNumber(event.getBlockNumber());
        record.setTransactionHash(event.getTransactionId());
        this.recordSink.push(record);
    }

    @Data
    private static class AddRecordEventPayload {
        private String recordIndex;
        private Integer contractVersion;
        private String recordKey;
    }
}
