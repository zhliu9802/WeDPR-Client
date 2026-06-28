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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.webank.wedpr.common.config.WeDPRConfig;
import com.webank.wedpr.common.utils.WeDPRException;
import com.webank.wedpr.components.sync.core.ResourceActionRecord;
import com.webank.wedpr.components.sync.dao.ResourceActionDO;
import com.webank.wedpr.components.sync.dao.SyncStatusMapper;
import com.webank.wedpr.components.sync.dao.SyncStatusMapperWrapper;
import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.function.Consumer;
import org.junit.BeforeClass;
import org.junit.Test;

public class FabricResourceSyncImplTest {
    @BeforeClass
    public static void setUpClass() {
        WeDPRConfig.setConfig(new Properties());
    }

    @Test
    public void syncShouldSubmitSerializedRecordAndMarkSuccess() throws Exception {
        CapturingFabricContractClient contractClient = new CapturingFabricContractClient();
        CapturingSyncStatusMapper syncStatusMapper = new CapturingSyncStatusMapper();
        FabricResourceSyncWriter syncer =
                newTestWriter(
                        contractClient, new SyncStatusMapperWrapper(syncStatusMapper.proxy()));
        ResourceActionRecord record = buildRecord("dataset-001");

        syncer.sync("alice", record);

        assertEquals("alice", record.getTrigger());
        assertEquals("AddRecord", contractClient.functionName);
        assertEquals(record.serialize(), contractClient.args[0]);
        assertEquals(
                String.valueOf(WeDPRSyncConfig.getResourceRecordContractVersion()),
                contractClient.args[1]);
        assertEquals(3, syncStatusMapper.records.size());
        assertEquals(
                ResourceRecordStatus.WAITING_SUBMIT_TO_CHAIN.getStatus(),
                syncStatusMapper.records.get(0).getStatus());
        assertEquals(
                ResourceRecordStatus.SUBMITTED_TO_CHAIN.getStatus(),
                syncStatusMapper.records.get(1).getStatus());
        assertEquals(
                ResourceRecordStatus.SUBMITTED_TO_CHAIN_SUCCESS.getStatus(),
                syncStatusMapper.records.get(2).getStatus());
    }

    @Test
    public void syncShouldMarkFailedAndRethrowWhenFabricSubmitFails() throws Exception {
        CapturingFabricContractClient contractClient = new CapturingFabricContractClient();
        contractClient.submitError = new Exception("endorsement failed");
        CapturingSyncStatusMapper syncStatusMapper = new CapturingSyncStatusMapper();
        FabricResourceSyncWriter syncer =
                newTestWriter(
                        contractClient, new SyncStatusMapperWrapper(syncStatusMapper.proxy()));
        ResourceActionRecord record = buildRecord("dataset-002");

        try {
            syncer.sync("bob", record);
            fail("expected sync failure");
        } catch (Exception e) {
            assertTrue(e instanceof WeDPRException);
            assertTrue(e.getMessage().contains("dataset-002"));
            assertTrue(e.getMessage().contains("endorsement failed"));
        }

        assertEquals("bob", record.getTrigger());
        assertEquals("AddRecord", contractClient.functionName);
        assertEquals(record.serialize(), contractClient.args[0]);
        assertEquals(2, syncStatusMapper.records.size());
        assertEquals(
                ResourceRecordStatus.WAITING_SUBMIT_TO_CHAIN.getStatus(),
                syncStatusMapper.records.get(0).getStatus());
        assertEquals(
                ResourceRecordStatus.SUBMITTED_TO_CHAIN_FAILED.getStatus(),
                syncStatusMapper.records.get(1).getStatus());
        assertTrue(syncStatusMapper.records.get(1).getStatusMsg().contains("endorsement failed"));
    }

    private static FabricResourceSyncWriter newTestWriter(
            FabricContractClient contractClient, SyncStatusMapperWrapper syncStatusMapper) {
        return new FabricResourceSyncWriter(syncStatusMapper, contractClient);
    }

    private static ResourceActionRecord buildRecord(String resourceID) {
        ResourceActionRecord record = new ResourceActionRecord();
        record.setResourceID(resourceID);
        record.setAgency("agency-a");
        record.setResourceType("Dataset");
        record.setResourceAction("CREATE");
        record.setResourceContent("{\"name\":\"demo\"}");
        return record;
    }

    private static class CapturingFabricContractClient implements FabricContractClient {
        private String functionName;
        private String[] args;
        private Exception submitError;

        @Override
        public byte[] submitTransaction(String functionName, String... args) throws Exception {
            this.functionName = functionName;
            this.args = args;
            if (submitError != null) {
                throw submitError;
            }
            return "1".getBytes();
        }

        @Override
        public byte[] evaluateTransaction(String functionName, String... args) {
            return new byte[0];
        }

        @Override
        public Consumer<FabricResourceSyncEvent> addContractListener(
                BigInteger startBlock,
                String eventName,
                Consumer<FabricResourceSyncEvent> eventConsumer) {
            return eventConsumer;
        }

        @Override
        public void removeContractListener(Consumer<FabricResourceSyncEvent> listener) {}

        @Override
        public void close() {}
    }

    private static class CapturingSyncStatusMapper {
        private final List<ResourceActionDO> records = new ArrayList<>();

        private SyncStatusMapper proxy() {
            return (SyncStatusMapper)
                    Proxy.newProxyInstance(
                            SyncStatusMapper.class.getClassLoader(),
                            new Class[] {SyncStatusMapper.class},
                            (proxy, method, args) -> {
                                if ("queryResourceRecordCount".equals(method.getName())) {
                                    return records.isEmpty() ? 0 : 1;
                                }
                                if ("insertResourceRecordMeta".equals(method.getName())
                                        || "updateResourceRecordMeta".equals(method.getName())) {
                                    records.add(snapshot((ResourceActionDO) args[0]));
                                    return 1;
                                }
                                throw new UnsupportedOperationException(method.getName());
                            });
        }

        private ResourceActionDO snapshot(ResourceActionDO record) {
            ResourceActionDO snapshot = new ResourceActionDO();
            snapshot.setResourceID(record.getResourceID());
            snapshot.setStatus(record.getStatus());
            snapshot.setStatusMsg(record.getStatusMsg());
            snapshot.setAgency(record.getAgency());
            snapshot.setTrigger(record.getTrigger());
            snapshot.setResourceType(record.getResourceType());
            snapshot.setResourceAction(record.getResourceAction());
            snapshot.setIndex(record.getIndex());
            snapshot.setBlockNumber(record.getBlockNumber());
            snapshot.setTransactionHash(record.getTransactionHash());
            return snapshot;
        }
    }
}
