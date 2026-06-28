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
package com.webank.wedpr.components.sync.core;

import static org.junit.Assert.assertEquals;

import java.math.BigInteger;
import org.junit.Test;

public class ResourceActionRecordTest {
    @Test
    public void serializeAndDeserializeShouldKeepResourcePayloadForAllSyncTypes() {
        assertRoundTrip("Dataset", "dataset-001", "{\"name\":\"dataset\",\"columns\":[\"id\"]}");
        assertRoundTrip("Job", "job-001", "{\"jobType\":\"XGB\",\"args\":{\"round\":3}}");
        assertRoundTrip("Authorization", "auth-001", "{\"scope\":\"project\",\"expire\":0}");
        assertRoundTrip("Publish", "publish-001", "{\"service\":\"predict\",\"version\":\"v1\"}");
    }

    @Test
    public void deserializeShouldIgnoreUnknownFieldsFromOlderOrNewerRecords() {
        String serialized =
                "{"
                        + "\"resourceID\":\"compat-001\","
                        + "\"agency\":\"agency-a\","
                        + "\"resourceType\":\"Dataset\","
                        + "\"resourceAction\":\"CREATE\","
                        + "\"resourceContent\":\"{\\\"name\\\":\\\"demo\\\"}\","
                        + "\"index\":9,"
                        + "\"blockNumber\":12,"
                        + "\"transactionHash\":\"tx-001\","
                        + "\"unknownFutureField\":\"ignored\""
                        + "}";

        ResourceActionRecord record = ResourceActionRecord.deserialize(serialized);

        assertEquals("compat-001", record.getResourceID());
        assertEquals("agency-a", record.getAgency());
        assertEquals("Dataset", record.getResourceType());
        assertEquals("CREATE", record.getResourceAction());
        assertEquals("{\"name\":\"demo\"}", record.getResourceContent());
        assertEquals(BigInteger.valueOf(9), record.getIndex());
        assertEquals(BigInteger.valueOf(12), record.getBlockNumber());
        assertEquals("tx-001", record.getTransactionHash());
    }

    private static void assertRoundTrip(String resourceType, String resourceID, String content) {
        ResourceActionRecord record = new ResourceActionRecord();
        record.setResourceID(resourceID);
        record.setAgency("agency-a");
        record.setResourceType(resourceType);
        record.setResourceAction("CREATE");
        record.setResourceContent(content);
        record.setIndex(BigInteger.valueOf(7));
        record.setBlockNumber(BigInteger.valueOf(11));
        record.setTransactionHash("tx-" + resourceID);
        record.setTrigger("tester");

        ResourceActionRecord loaded = ResourceActionRecord.deserialize(record.serialize());

        assertEquals(resourceID, loaded.getResourceID());
        assertEquals("agency-a", loaded.getAgency());
        assertEquals(resourceType, loaded.getResourceType());
        assertEquals("CREATE", loaded.getResourceAction());
        assertEquals(content, loaded.getResourceContent());
        assertEquals(BigInteger.valueOf(7), loaded.getIndex());
        assertEquals(BigInteger.valueOf(11), loaded.getBlockNumber());
        assertEquals("tx-" + resourceID, loaded.getTransactionHash());
        assertEquals("tester", loaded.getTrigger());
    }
}
