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

import com.webank.wedpr.common.utils.ThreadPoolService;
import com.webank.wedpr.components.leader.election.LeaderElection;
import com.webank.wedpr.components.meta.sys.config.WeDPRSysConfig;
import com.webank.wedpr.components.meta.sys.config.dao.SysConfigDO;
import com.webank.wedpr.components.meta.sys.config.dao.SysConfigMapper;
import com.webank.wedpr.components.sync.core.ResourceActionRecord;
import com.webank.wedpr.components.sync.dao.ResourceActionDO;
import com.webank.wedpr.components.sync.dao.SyncStatusMapper;
import com.webank.wedpr.components.sync.dao.SyncStatusMapperWrapper;
import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.Test;

public class FabricResourceSyncEventHandlerTest {
    @Test
    public void onReceiveEventShouldFetchRecordAndPushResourceActionRecord() throws Exception {
        CapturingFabricContractClient contractClient = new CapturingFabricContractClient();
        CapturingResourceRecordSink recordSink = new CapturingResourceRecordSink();
        FabricResourceSyncEventHandler eventHandler =
                new FabricResourceSyncEventHandler(contractClient, recordSink);
        ResourceActionRecord record = buildRecord("dataset-event-001");
        contractClient.recordContent = record.serialize();
        String payload = "{\"recordIndex\":\"7\",\"contractVersion\":1,\"recordKey\":\"record:7\"}";

        eventHandler.onReceiveEvent(
                new FabricResourceSyncEvent(
                        "addRecordEvent",
                        payload.getBytes(StandardCharsets.UTF_8),
                        BigInteger.valueOf(42),
                        "tx-fabric-001"));

        assertEquals("GetRecord", contractClient.evaluateFunctionName);
        assertEquals("7", contractClient.evaluateArgs[0]);
        assertEquals(1, recordSink.records.size());
        ResourceActionRecord pushedRecord = recordSink.records.get(0);
        assertEquals("dataset-event-001", pushedRecord.getResourceID());
        assertEquals(BigInteger.valueOf(7), pushedRecord.getIndex());
        assertEquals(BigInteger.valueOf(42), pushedRecord.getBlockNumber());
        assertEquals("tx-fabric-001", pushedRecord.getTransactionHash());
    }

    @Test
    public void subscriberShouldStartFromRecoveredBlockAndRemoveListenerOnStop() throws Exception {
        CapturingFabricContractClient contractClient = new CapturingFabricContractClient();
        CapturingResourceRecordSink recordSink = new CapturingResourceRecordSink();
        FabricResourceSyncEventHandler eventHandler =
                new FabricResourceSyncEventHandler(contractClient, recordSink);
        FabricResourceSyncEventSubscriber subscriber =
                new FabricResourceSyncEventSubscriber(contractClient, eventHandler);

        subscriber.start(BigInteger.valueOf(9));
        subscriber.stop();

        assertEquals(BigInteger.valueOf(9), contractClient.listenerStartBlock);
        assertEquals("addRecordEvent", contractClient.listenerEventName);
        assertEquals(1, contractClient.removeListenerCount);
    }

    @Test
    public void resourceSyncerShouldSubscribeAsLeaderAndUnsubscribeAsFollower() throws Exception {
        CapturingFabricContractClient contractClient = new CapturingFabricContractClient();
        ThreadPoolService threadPoolService = new ThreadPoolService("fabric-event-test", 1, 10);
        FabricResourceSyncImpl syncer =
                new FabricResourceSyncImpl(
                        new WeDPRSysConfig(newTestSysConfigMapper()),
                        new TestLeaderElection(),
                        new SyncStatusMapperWrapper(newTestSyncStatusMapper()),
                        threadPoolService,
                        contractClient);

        syncer.onLeaderSwitch(true, "leader-1");
        syncer.onLeaderSwitch(false, "leader-1");
        threadPoolService.stop();

        assertEquals(BigInteger.ONE, contractClient.listenerStartBlock);
        assertEquals("addRecordEvent", contractClient.listenerEventName);
        assertEquals(1, contractClient.removeListenerCount);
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
        private String recordContent;
        private String evaluateFunctionName;
        private String[] evaluateArgs;
        private BigInteger listenerStartBlock;
        private String listenerEventName;
        private int removeListenerCount;

        @Override
        public byte[] submitTransaction(String functionName, String... args) {
            return new byte[0];
        }

        @Override
        public byte[] evaluateTransaction(String functionName, String... args) {
            this.evaluateFunctionName = functionName;
            this.evaluateArgs = args;
            return recordContent.getBytes(StandardCharsets.UTF_8);
        }

        @Override
        public Consumer<FabricResourceSyncEvent> addContractListener(
                BigInteger startBlock,
                String eventName,
                Consumer<FabricResourceSyncEvent> eventConsumer) {
            this.listenerStartBlock = startBlock;
            this.listenerEventName = eventName;
            return eventConsumer;
        }

        @Override
        public void removeContractListener(Consumer<FabricResourceSyncEvent> listener) {
            removeListenerCount++;
        }

        @Override
        public void close() {}
    }

    private static class CapturingResourceRecordSink implements FabricResourceRecordSink {
        private final List<ResourceActionRecord> records = new ArrayList<>();

        @Override
        public void push(ResourceActionRecord record) {
            records.add(record);
        }
    }

    private static SysConfigMapper newTestSysConfigMapper() {
        Map<String, SysConfigDO> configs = new HashMap<>();
        return (SysConfigMapper)
                Proxy.newProxyInstance(
                        SysConfigMapper.class.getClassLoader(),
                        new Class[] {SysConfigMapper.class},
                        (proxy, method, args) -> {
                            if ("queryConfig".equals(method.getName())) {
                                return configs.get((String) args[0]);
                            }
                            if ("insertConfig".equals(method.getName())) {
                                SysConfigDO config = (SysConfigDO) args[0];
                                configs.put(config.getConfigKey(), config);
                                return null;
                            }
                            if ("updateConfig".equals(method.getName())) {
                                SysConfigDO config = (SysConfigDO) args[0];
                                configs.put(config.getConfigKey(), config);
                                return null;
                            }
                            throw new UnsupportedOperationException(method.getName());
                        });
    }

    private static SyncStatusMapper newTestSyncStatusMapper() {
        return (SyncStatusMapper)
                Proxy.newProxyInstance(
                        SyncStatusMapper.class.getClassLoader(),
                        new Class[] {SyncStatusMapper.class},
                        (proxy, method, args) -> {
                            if ("queryResourceRecordCount".equals(method.getName())) {
                                return 0;
                            }
                            if ("insertResourceRecordMeta".equals(method.getName())
                                    || "updateResourceRecordMeta".equals(method.getName())) {
                                return 1;
                            }
                            if ("queryResourceRecordMeta".equals(method.getName())) {
                                return new ArrayList<ResourceActionDO>();
                            }
                            throw new UnsupportedOperationException(method.getName());
                        });
    }

    private static class TestLeaderElection implements LeaderElection {
        @Override
        public void registerOnCampaignHandler(CampaignHandler handler) {}

        @Override
        public void start() {}

        @Override
        public void stop() {}

        @Override
        public Boolean isLeader() {
            return false;
        }

        @Override
        public String leaderID() {
            return "leader-1";
        }
    }
}
