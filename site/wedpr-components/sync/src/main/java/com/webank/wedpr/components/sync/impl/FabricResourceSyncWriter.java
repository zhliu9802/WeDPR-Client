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

import com.webank.wedpr.common.utils.WeDPRException;
import com.webank.wedpr.components.sync.core.ResourceActionRecord;
import com.webank.wedpr.components.sync.dao.ResourceActionDO;
import com.webank.wedpr.components.sync.dao.ResourceActionDOBuilder;
import com.webank.wedpr.components.sync.dao.SyncStatusMapperWrapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

class FabricResourceSyncWriter {
    private static final Logger logger = LoggerFactory.getLogger(FabricResourceSyncWriter.class);
    private static final String ADD_RECORD_FUNCTION = "AddRecord";

    private final SyncStatusMapperWrapper syncStatusMapper;
    private final FabricContractClient fabricContractClient;

    FabricResourceSyncWriter(
            SyncStatusMapperWrapper syncStatusMapper, FabricContractClient fabricContractClient) {
        this.syncStatusMapper = syncStatusMapper;
        this.fabricContractClient = fabricContractClient;
    }

    void sync(String trigger, ResourceActionRecord record) throws WeDPRException {
        record.setTrigger(trigger);
        ResourceActionDO resourceActionDO =
                ResourceActionDOBuilder.build(
                        ResourceRecordStatus.WAITING_SUBMIT_TO_CHAIN.getStatus(), record);
        try {
            this.syncStatusMapper.setSyncRecordStatus(resourceActionDO);
            this.fabricContractClient.submitTransaction(
                    ADD_RECORD_FUNCTION,
                    record.serialize(),
                    String.valueOf(WeDPRSyncConfig.getResourceRecordContractVersion()));
            resourceActionDO.setStatus(ResourceRecordStatus.SUBMITTED_TO_CHAIN.getStatus());
            this.syncStatusMapper.setSyncRecordStatus(resourceActionDO);
            resourceActionDO.setStatus(ResourceRecordStatus.SUBMITTED_TO_CHAIN_SUCCESS.getStatus());
            this.syncStatusMapper.setSyncRecordStatus(resourceActionDO);
        } catch (Exception e) {
            logger.error(
                    "sync resource meta to Fabric2 failed, resource-meta: {}, error: ",
                    record.toString(),
                    e);
            resourceActionDO.setStatus(ResourceRecordStatus.SUBMITTED_TO_CHAIN_FAILED.getStatus());
            resourceActionDO.setStatusMsg(
                    "sync resource meta to Fabric2 failed, resourceID: "
                            + record.getResourceID()
                            + ", error: "
                            + e.getMessage());
            this.syncStatusMapper.setSyncRecordStatus(resourceActionDO);
            throw new WeDPRException(
                    "Sync resource meta "
                            + record.toString()
                            + " to Fabric2 failed, error: "
                            + e.getMessage(),
                    e);
        }
    }
}
