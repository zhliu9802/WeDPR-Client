# WeDPR Fabric2 Resource Sync Chaincode

`wedpr_resource_sync` is the Hyperledger Fabric 2 chaincode counterpart of the
BCOS3 `ResourceSequencer`, `ResourceLogRecordFactory`, and `ResourceLogRecord`
contracts.

It stores the exact `ResourceActionRecord.serialize()` JSON string submitted by
the Java adapter. The chaincode must not parse, rewrite, or split the business
payload.

## Functions

```text
AddRecord(recordContent string, contractVersion int) returns index
GetRecord(index string) returns recordContent
GetLatestIndex() returns index
```

## State

| Key | Value |
|-----|-------|
| `latestIndex` | Latest allocated resource sync index |
| `record:{index}` | Original resource action JSON string |
| `record_meta:{index}` | Contract version, tx ID, and timestamp metadata |

## Event

`AddRecord` emits one chaincode event:

```text
addRecordEvent
```

Payload:

```json
{"recordIndex":"1","contractVersion":1,"recordKey":"record:1"}
```

## Test

```bash
go test ./...
```

