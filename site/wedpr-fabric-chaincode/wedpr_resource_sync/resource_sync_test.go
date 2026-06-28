package main

import (
	"encoding/json"
	"testing"

	"github.com/hyperledger/fabric-chaincode-go/shim"
	"github.com/hyperledger/fabric-chaincode-go/shimtest"
	"github.com/hyperledger/fabric-protos-go/peer"
)

func newTestStub(t *testing.T) *shimtest.MockStub {
	t.Helper()

	stub := shimtest.NewMockStub("wedpr_resource_sync", new(ResourceSyncChaincode))
	response := stub.MockInit("init-tx", nil)
	requireOK(t, response)
	return stub
}

func invoke(t *testing.T, stub *shimtest.MockStub, txID string, function string, args ...string) peer.Response {
	t.Helper()

	chaincodeArgs := [][]byte{[]byte(function)}
	for _, arg := range args {
		chaincodeArgs = append(chaincodeArgs, []byte(arg))
	}
	return stub.MockInvoke(txID, chaincodeArgs)
}

func requireOK(t *testing.T, response peer.Response) {
	t.Helper()

	if response.Status != shim.OK {
		t.Fatalf("expected OK response, got status=%d message=%s", response.Status, response.Message)
	}
}

func requireError(t *testing.T, response peer.Response) {
	t.Helper()

	if response.Status == shim.OK {
		t.Fatalf("expected error response, got OK payload=%s", string(response.Payload))
	}
}

func TestAddRecordStoresOriginalContentAndAllocatesSequentialIndex(t *testing.T) {
	stub := newTestStub(t)
	record1 := `{"resourceID":"dataset-1","resourceContent":{"name":"raw value"},"trigger":"alice"}`
	record2 := `{"resourceID":"dataset-2","resourceContent":"{\"inner\":true}","step":"created"}`

	response := invoke(t, stub, "tx-1", "AddRecord", record1, "1")
	requireOK(t, response)
	if string(response.Payload) != "1" {
		t.Fatalf("expected first index 1, got %s", string(response.Payload))
	}

	response = invoke(t, stub, "tx-2", "AddRecord", record2, "1")
	requireOK(t, response)
	if string(response.Payload) != "2" {
		t.Fatalf("expected second index 2, got %s", string(response.Payload))
	}

	response = invoke(t, stub, "query-1", "GetRecord", "1")
	requireOK(t, response)
	if string(response.Payload) != record1 {
		t.Fatalf("record 1 content changed, got %s", string(response.Payload))
	}

	response = invoke(t, stub, "query-2", "GetRecord", "2")
	requireOK(t, response)
	if string(response.Payload) != record2 {
		t.Fatalf("record 2 content changed, got %s", string(response.Payload))
	}

	response = invoke(t, stub, "query-latest", "GetLatestIndex")
	requireOK(t, response)
	if string(response.Payload) != "2" {
		t.Fatalf("expected latest index 2, got %s", string(response.Payload))
	}
}

func TestAddRecordEmitsAddRecordEventWithIndexVersionAndRecordKey(t *testing.T) {
	stub := newTestStub(t)
	record := `{"resourceID":"dataset-1","resourceAction":"CREATE"}`

	response := invoke(t, stub, "tx-event", "AddRecord", record, "7")
	requireOK(t, response)

	if stub.ChaincodeEventsChannel == nil {
		t.Fatal("expected chaincode events channel to be initialized")
	}
	event := <-stub.ChaincodeEventsChannel
	if event.EventName != addRecordEventName {
		t.Fatalf("expected event name %s, got %s", addRecordEventName, event.EventName)
	}

	var payload AddRecordEvent
	if err := json.Unmarshal(event.Payload, &payload); err != nil {
		t.Fatalf("unmarshal event payload failed: %v", err)
	}
	if payload.RecordIndex != "1" {
		t.Fatalf("expected recordIndex 1, got %s", payload.RecordIndex)
	}
	if payload.ContractVersion != 7 {
		t.Fatalf("expected contractVersion 7, got %d", payload.ContractVersion)
	}
	if payload.RecordKey != "record:1" {
		t.Fatalf("expected recordKey record:1, got %s", payload.RecordKey)
	}
}

func TestRejectsInvalidInputAndMissingRecord(t *testing.T) {
	stub := newTestStub(t)

	requireError(t, invoke(t, stub, "empty-record", "AddRecord", "", "1"))
	requireError(t, invoke(t, stub, "bad-version", "AddRecord", "{}", "not-a-number"))
	requireError(t, invoke(t, stub, "missing-index", "GetRecord", "99"))
	requireError(t, invoke(t, stub, "bad-index", "GetRecord", "abc"))
}
