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

import com.webank.wedpr.common.utils.ThreadPoolService;
import com.webank.wedpr.components.blockchain.fabric.FabricGatewayBuilder;
import com.webank.wedpr.components.leader.election.LeaderElection;
import com.webank.wedpr.components.meta.sys.config.WeDPRSysConfig;
import com.webank.wedpr.components.sync.ResourceSyncer;
import com.webank.wedpr.components.sync.core.ResourceActionRecord;
import com.webank.wedpr.components.sync.dao.SyncStatusMapperWrapper;
import java.math.BigInteger;
import lombok.SneakyThrows;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class FabricResourceSyncImpl extends ResourceSyncerImpl implements ResourceSyncer {
    private static final Logger logger = LoggerFactory.getLogger(FabricResourceSyncImpl.class);

    private final FabricContractClient fabricContractClient;
    private final FabricResourceSyncWriter fabricResourceSyncWriter;
    private final FabricResourceSyncEventSubscriber fabricResourceSyncEventSubscriber;

    public FabricResourceSyncImpl(
            WeDPRSysConfig weDPRSysConfig,
            LeaderElection leaderElection,
            SyncStatusMapperWrapper syncStatusMapper,
            ThreadPoolService threadPoolService) {
        super(weDPRSysConfig, leaderElection, syncStatusMapper, threadPoolService);
        FabricGatewayBuilder.FabricGatewayContext fabricGatewayContext =
                FabricGatewayBuilder.build();
        this.fabricContractClient = new FabricGatewayContractClient(fabricGatewayContext);
        this.fabricResourceSyncWriter =
                new FabricResourceSyncWriter(syncStatusMapper, this.fabricContractClient);
        this.fabricResourceSyncEventSubscriber =
                new FabricResourceSyncEventSubscriber(
                        this.fabricContractClient,
                        new FabricResourceSyncEventHandler(
                                this.fabricContractClient, this.syncWorker::push));
        logger.info(
                "Init FabricResourceSyncImpl success, channel: {}, chaincode: {}",
                fabricGatewayContext.getConfig().getChannelName(),
                fabricGatewayContext.getConfig().getChaincodeName());
    }

    FabricResourceSyncImpl(
            WeDPRSysConfig weDPRSysConfig,
            LeaderElection leaderElection,
            SyncStatusMapperWrapper syncStatusMapper,
            ThreadPoolService threadPoolService,
            FabricContractClient fabricContractClient) {
        super(weDPRSysConfig, leaderElection, syncStatusMapper, threadPoolService);
        this.fabricContractClient = fabricContractClient;
        this.fabricResourceSyncWriter =
                new FabricResourceSyncWriter(syncStatusMapper, this.fabricContractClient);
        this.fabricResourceSyncEventSubscriber =
                new FabricResourceSyncEventSubscriber(
                        this.fabricContractClient,
                        new FabricResourceSyncEventHandler(
                                this.fabricContractClient, this.syncWorker::push));
    }

    @SneakyThrows(Exception.class)
    @Override
    public void sync(String trigger, ResourceActionRecord record) {
        this.fabricResourceSyncWriter.sync(trigger, record);
    }

    @Override
    public void start() {
        super.start();
        logger.info("Start FabricResourceSyncImpl success");
    }

    @Override
    public void onLeaderSwitch(boolean isLeader, String leaderID) {
        if (!isLeader) {
            logger.info("onLeaderSwitch, Fabric2 switch to follower, leaderID: {}", leaderID);
            this.fabricResourceSyncEventSubscriber.stop();
        } else {
            switchToLeader(leaderID);
        }
        super.onLeaderSwitch(isLeader, leaderID);
    }

    @SneakyThrows(Exception.class)
    private void switchToLeader(String leaderID) {
        BigInteger syncedBlockNumber = this.syncWorker.getResourceSyncStatus().getBlockNumber();
        logger.info(
                "onLeaderSwitch, Fabric2 switch to leader, leaderID: {}, startBlock: {}",
                StringUtils.defaultString(leaderID),
                syncedBlockNumber);
        this.fabricResourceSyncEventSubscriber.start(syncedBlockNumber);
    }

    @Override
    public void stop() {
        super.stop();
        this.fabricResourceSyncEventSubscriber.stop();
        this.fabricContractClient.close();
    }
}
