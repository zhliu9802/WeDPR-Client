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
package com.webank.wedpr.components.blockchain;

import com.webank.wedpr.common.config.WeDPRConfig;
import com.webank.wedpr.common.utils.Constant;

public class BlockChainConfig {
    public static final String CHAIN_TYPE_FISCO_BCOS = "fisco-bcos";
    public static final String CHAIN_TYPE_FABRIC2 = "fabric2";

    private static final String CHAIN_TYPE =
            WeDPRConfig.apply("wedpr.chain.type", CHAIN_TYPE_FISCO_BCOS);

    private static final String CHAIN_CONFIG_PATH =
            WeDPRConfig.apply("wedpr.chain.config_path", Constant.CHAIN_CONFIG_FILE);

    public static String getGroupId() {
        return WeDPRConfig.apply("wedpr.chain.group_id", "", Boolean.TRUE);
    }

    public static String getChainType() {
        return CHAIN_TYPE;
    }

    public static boolean isFiscoBcos() {
        return CHAIN_TYPE_FISCO_BCOS.equalsIgnoreCase(CHAIN_TYPE);
    }

    public static boolean isFabric2() {
        return CHAIN_TYPE_FABRIC2.equalsIgnoreCase(CHAIN_TYPE);
    }

    public static String getChainConfigPath() {
        return CHAIN_CONFIG_PATH;
    }
}
