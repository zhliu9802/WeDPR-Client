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
*
*/
package com.webank.wedpr.components.sync.impl;

import com.webank.wedpr.common.config.WeDPRConfig;

public class WeDPRSyncConfig {
    private static final String RESOURCE_LOG_RECORD_FACTORY_CONTRACT_ADDRESS_KEY =
            "wedpr.sync.recorder.factory.contract_address";
    private static final String RESOURCE_SEQUENCER_CONTRACT_ADDRESS_KEY =
            "wedpr.sync.sequencer.contract_address";
    private static final String RESOURCE_RECORD_CONTRACT_VERSION_KEY =
            "wedpr.sync.recorder.contract_version";
    private static final String RESOURCE_SYNC_QUEUE_LIMIT_KEY = "wedpr.sync.queue_limit";
    private static final String WORKER_IDLE_WAIT_MS_KEY = "wedpr.sync.worker_idle_ms";
    private static final String SYNC_PIPLINE_SIZE_KEY = "wedpr.sync.pipline_size";

    public static String getResourceSequencerContractAddress() {
        return WeDPRConfig.apply(RESOURCE_SEQUENCER_CONTRACT_ADDRESS_KEY, null, Boolean.TRUE);
    }

    public static String getResourceLogRecordFactoryContractAddress() {
        return WeDPRConfig.apply(
                RESOURCE_LOG_RECORD_FACTORY_CONTRACT_ADDRESS_KEY, null, Boolean.TRUE);
    }

    public static Integer getResourceRecordContractVersion() {
        return WeDPRConfig.apply(RESOURCE_RECORD_CONTRACT_VERSION_KEY, 1);
    }

    public static Integer getResourceSyncQueueLimit() {
        return WeDPRConfig.apply(RESOURCE_SYNC_QUEUE_LIMIT_KEY, 100000);
    }

    public static Integer getWorkerIdleWaitMs() {
        return WeDPRConfig.apply(WORKER_IDLE_WAIT_MS_KEY, 10);
    }

    public static Integer getSyncPiplineSize() {
        return WeDPRConfig.apply(SYNC_PIPLINE_SIZE_KEY, 50);
    }
}
