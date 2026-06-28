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
package com.webank.wedpr.components.blockchain.fabric;

import com.moandjiezana.toml.Toml;
import com.webank.wedpr.common.utils.WeDPRException;
import com.webank.wedpr.components.blockchain.BlockChainConfig;
import java.io.InputStream;
import lombok.Data;
import org.apache.commons.lang3.StringUtils;

@Data
public class FabricChainConfig {
    public static final String DEFAULT_FABRIC_CONFIG_FILE = "fabric2.toml";
    public static final String DEFAULT_IDENTITY_LABEL = "wedpr-fabric-user";
    public static final String DEFAULT_CHAINCODE_NAME = "wedpr_resource_sync";

    private String channelName;
    private String chaincodeName = DEFAULT_CHAINCODE_NAME;
    private String mspId;
    private String networkConfigPath;

    // Kept for deployment templates and UI compatibility. Legacy Fabric Gateway Java 2.2.x
    // connects through networkConfigPath, where these endpoints are usually declared.
    private String peerEndpoint;
    private String peerHostOverride;

    private String certPath;
    private String keyPath;
    private String identityLabel = DEFAULT_IDENTITY_LABEL;

    private Long commitTimeoutMs = 30000L;

    public static FabricChainConfig load() throws WeDPRException {
        return load(BlockChainConfig.getChainConfigPath());
    }

    public static FabricChainConfig load(String configPath) throws WeDPRException {
        String resolvedConfigPath =
                StringUtils.isBlank(configPath) ? DEFAULT_FABRIC_CONFIG_FILE : configPath;
        try (InputStream configStream =
                FabricChainConfig.class.getClassLoader().getResourceAsStream(resolvedConfigPath)) {
            if (configStream == null) {
                throw new WeDPRException(
                        "Load Fabric2 config for empty config! configFile: " + resolvedConfigPath);
            }
            Toml toml = new Toml().read(configStream);
            FabricChainConfig config = new FabricChainConfig();
            loadFabricSection(toml.getTable("fabric"), config);
            loadIdentitySection(toml.getTable("identity"), config);
            loadOptionsSection(toml.getTable("options"), config);
            config.validate(resolvedConfigPath);
            return config;
        } catch (WeDPRException e) {
            throw e;
        } catch (Exception e) {
            throw new WeDPRException(
                    "Load Fabric2 config failed, configFile: "
                            + resolvedConfigPath
                            + ", error: "
                            + e.getMessage(),
                    e);
        }
    }

    private static void loadFabricSection(Toml fabric, FabricChainConfig config) {
        if (fabric == null) {
            return;
        }
        config.channelName = fabric.getString("channelName", config.channelName);
        config.chaincodeName = fabric.getString("chaincodeName", config.chaincodeName);
        config.mspId = fabric.getString("mspId", config.mspId);
        config.networkConfigPath = fabric.getString("networkConfigPath", config.networkConfigPath);
        config.peerEndpoint = fabric.getString("peerEndpoint", config.peerEndpoint);
        config.peerHostOverride = fabric.getString("peerHostOverride", config.peerHostOverride);
    }

    private static void loadIdentitySection(Toml identity, FabricChainConfig config) {
        if (identity == null) {
            return;
        }
        config.certPath = identity.getString("certPath", config.certPath);
        config.keyPath = identity.getString("keyPath", config.keyPath);
        config.identityLabel = identity.getString("identityLabel", config.identityLabel);
    }

    private static void loadOptionsSection(Toml options, FabricChainConfig config) {
        if (options == null) {
            return;
        }
        config.commitTimeoutMs = options.getLong("commitTimeoutMs", config.commitTimeoutMs);
    }

    private void validate(String configPath) throws WeDPRException {
        requireNotBlank(channelName, configPath, "fabric.channelName");
        requireNotBlank(chaincodeName, configPath, "fabric.chaincodeName");
        requireNotBlank(mspId, configPath, "fabric.mspId");
        requireNotBlank(networkConfigPath, configPath, "fabric.networkConfigPath");
        requireNotBlank(certPath, configPath, "identity.certPath");
        requireNotBlank(keyPath, configPath, "identity.keyPath");
        requireNotBlank(identityLabel, configPath, "identity.identityLabel");
        if (commitTimeoutMs == null || commitTimeoutMs <= 0) {
            throw new WeDPRException(
                    "Invalid Fabric2 config "
                            + configPath
                            + ": options.commitTimeoutMs must be positive");
        }
    }

    private static void requireNotBlank(String value, String configPath, String key)
            throws WeDPRException {
        if (StringUtils.isBlank(value)) {
            throw new WeDPRException(
                    "Invalid Fabric2 config " + configPath + ": " + key + " is required");
        }
    }
}
