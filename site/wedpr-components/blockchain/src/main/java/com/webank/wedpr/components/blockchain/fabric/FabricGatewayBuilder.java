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

import com.webank.wedpr.common.utils.WeDPRException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.concurrent.TimeUnit;
import lombok.Data;
import lombok.SneakyThrows;
import org.hyperledger.fabric.gateway.Contract;
import org.hyperledger.fabric.gateway.Gateway;
import org.hyperledger.fabric.gateway.Identities;
import org.hyperledger.fabric.gateway.Network;
import org.hyperledger.fabric.gateway.Wallet;
import org.hyperledger.fabric.gateway.Wallets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class FabricGatewayBuilder {
    private static final Logger logger = LoggerFactory.getLogger(FabricGatewayBuilder.class);

    @Data
    public static class FabricGatewayContext implements AutoCloseable {
        private final FabricChainConfig config;
        private final Gateway gateway;
        private final Network network;
        private final Contract contract;

        @Override
        public void close() {
            if (gateway != null) {
                gateway.close();
            }
        }
    }

    @SneakyThrows(Exception.class)
    public static FabricGatewayContext build() {
        return build(FabricChainConfig.load());
    }

    @SneakyThrows(Exception.class)
    public static FabricGatewayContext build(FabricChainConfig config) {
        Wallet wallet = Wallets.newInMemoryWallet();
        wallet.put(config.getIdentityLabel(), buildIdentity(config));

        Gateway gateway =
                Gateway.createBuilder()
                        .identity(wallet, config.getIdentityLabel())
                        .networkConfig(Paths.get(config.getNetworkConfigPath()))
                        .commitTimeout(config.getCommitTimeoutMs(), TimeUnit.MILLISECONDS)
                        .connect();

        Network network = gateway.getNetwork(config.getChannelName());
        Contract contract = network.getContract(config.getChaincodeName());
        logger.info(
                "Build Fabric2 gateway success, channel: {}, chaincode: {}, identity: {}",
                config.getChannelName(),
                config.getChaincodeName(),
                config.getIdentityLabel());
        return new FabricGatewayContext(config, gateway, network, contract);
    }

    private static org.hyperledger.fabric.gateway.Identity buildIdentity(FabricChainConfig config)
            throws Exception {
        X509Certificate certificate;
        PrivateKey privateKey;
        try (InputStream certStream = openResource(config.getCertPath());
                InputStream keyStream = openResource(config.getKeyPath())) {
            certificate =
                    Identities.readX509Certificate(
                            new InputStreamReader(certStream, StandardCharsets.UTF_8));
            privateKey =
                    Identities.readPrivateKey(
                            new InputStreamReader(keyStream, StandardCharsets.UTF_8));
        }
        return Identities.newX509Identity(config.getMspId(), certificate, privateKey);
    }

    private static InputStream openResource(String path) throws WeDPRException {
        InputStream resourceStream =
                FabricGatewayBuilder.class.getClassLoader().getResourceAsStream(path);
        if (resourceStream == null) {
            throw new WeDPRException("Load Fabric2 resource failed, path: " + path);
        }
        return resourceStream;
    }
}
