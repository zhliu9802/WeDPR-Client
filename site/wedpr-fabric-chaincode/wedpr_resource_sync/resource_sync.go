package main

import (
	"encoding/json"
	"fmt"
	"strconv"
	"strings"

	"github.com/hyperledger/fabric-chaincode-go/shim"
	"github.com/hyperledger/fabric-protos-go/peer"
)

const (
	latestIndexKey     = "latestIndex"
	recordKeyPrefix    = "record:"
	recordMetaPrefix   = "record_meta:"
	addRecordEventName = "addRecordEvent"
)

type ResourceSyncChaincode struct{}

type AddRecordEvent struct {
	RecordIndex     string `json:"recordIndex"`
	ContractVersion int64  `json:"contractVersion"`
	RecordKey       string `json:"recordKey"`
}

type RecordMeta struct {
	ContractVersion int64  `json:"contractVersion"`
	TxID            string `json:"txId"`
	Timestamp       string `json:"timestamp,omitempty"`
}

func main() {
	if err := shim.Start(new(ResourceSyncChaincode)); err != nil {
		fmt.Printf("start wedpr_resource_sync chaincode failed: %s", err)
	}
}

func (c *ResourceSyncChaincode) Init(stub shim.ChaincodeStubInterface) peer.Response {
	return shim.Success(nil)
}

func (c *ResourceSyncChaincode) Invoke(stub shim.ChaincodeStubInterface) peer.Response {
	function, args := stub.GetFunctionAndParameters()
	switch function {
	case "AddRecord":
		return c.AddRecord(stub, args)
	case "GetRecord":
		return c.GetRecord(stub, args)
	case "GetLatestIndex":
		return c.GetLatestIndex(stub, args)
	default:
		return shim.Error(fmt.Sprintf("unsupported function: %s", function))
	}
}

func (c *ResourceSyncChaincode) AddRecord(stub shim.ChaincodeStubInterface, args []string) peer.Response {
	if len(args) != 2 {
		return shim.Error("AddRecord requires 2 arguments: recordContent, contractVersion")
	}

	recordContent := args[0]
	if strings.TrimSpace(recordContent) == "" {
		return shim.Error("recordContent must not be empty")
	}

	contractVersion, err := strconv.ParseInt(args[1], 10, 64)
	if err != nil {
		return shim.Error(fmt.Sprintf("contractVersion must be an integer: %s", err))
	}

	latestIndex, err := getLatestIndex(stub)
	if err != nil {
		return shim.Error(err.Error())
	}

	nextIndex := latestIndex + 1
	indexString := strconv.FormatInt(nextIndex, 10)
	recordKey := buildRecordKey(indexString)
	if err := stub.PutState(recordKey, []byte(recordContent)); err != nil {
		return shim.Error(fmt.Sprintf("put record failed, key=%s, error=%s", recordKey, err))
	}
	if err := stub.PutState(latestIndexKey, []byte(indexString)); err != nil {
		return shim.Error(fmt.Sprintf("put latest index failed, index=%s, error=%s", indexString, err))
	}

	if err := putRecordMeta(stub, indexString, contractVersion); err != nil {
		return shim.Error(err.Error())
	}
	if err := setAddRecordEvent(stub, indexString, contractVersion, recordKey); err != nil {
		return shim.Error(err.Error())
	}

	return shim.Success([]byte(indexString))
}

func (c *ResourceSyncChaincode) GetRecord(stub shim.ChaincodeStubInterface, args []string) peer.Response {
	if len(args) != 1 {
		return shim.Error("GetRecord requires 1 argument: index")
	}

	indexString, err := normalizeIndex(args[0])
	if err != nil {
		return shim.Error(err.Error())
	}

	recordContent, err := stub.GetState(buildRecordKey(indexString))
	if err != nil {
		return shim.Error(fmt.Sprintf("get record failed, index=%s, error=%s", indexString, err))
	}
	if len(recordContent) == 0 {
		return shim.Error(fmt.Sprintf("record not found, index=%s", indexString))
	}
	return shim.Success(recordContent)
}

func (c *ResourceSyncChaincode) GetLatestIndex(stub shim.ChaincodeStubInterface, args []string) peer.Response {
	if len(args) != 0 {
		return shim.Error("GetLatestIndex requires no arguments")
	}

	latestIndex, err := getLatestIndex(stub)
	if err != nil {
		return shim.Error(err.Error())
	}
	return shim.Success([]byte(strconv.FormatInt(latestIndex, 10)))
}

func getLatestIndex(stub shim.ChaincodeStubInterface) (int64, error) {
	value, err := stub.GetState(latestIndexKey)
	if err != nil {
		return 0, fmt.Errorf("get latest index failed: %w", err)
	}
	if len(value) == 0 {
		return 0, nil
	}

	latestIndex, err := strconv.ParseInt(string(value), 10, 64)
	if err != nil {
		return 0, fmt.Errorf("invalid latest index state %q: %w", string(value), err)
	}
	if latestIndex < 0 {
		return 0, fmt.Errorf("invalid latest index state %d: must not be negative", latestIndex)
	}
	return latestIndex, nil
}

func normalizeIndex(index string) (string, error) {
	parsedIndex, err := strconv.ParseInt(index, 10, 64)
	if err != nil {
		return "", fmt.Errorf("index must be a positive integer: %w", err)
	}
	if parsedIndex <= 0 {
		return "", fmt.Errorf("index must be a positive integer")
	}
	return strconv.FormatInt(parsedIndex, 10), nil
}

func buildRecordKey(index string) string {
	return recordKeyPrefix + index
}

func buildRecordMetaKey(index string) string {
	return recordMetaPrefix + index
}

func putRecordMeta(stub shim.ChaincodeStubInterface, index string, contractVersion int64) error {
	txTimestamp, err := stub.GetTxTimestamp()
	if err != nil {
		return fmt.Errorf("get tx timestamp failed, index=%s, error=%w", index, err)
	}

	meta := RecordMeta{
		ContractVersion: contractVersion,
		TxID:            stub.GetTxID(),
	}
	if txTimestamp != nil {
		meta.Timestamp = strconv.FormatInt(txTimestamp.Seconds, 10)
	}

	payload, err := json.Marshal(meta)
	if err != nil {
		return fmt.Errorf("marshal record meta failed, index=%s, error=%w", index, err)
	}
	if err := stub.PutState(buildRecordMetaKey(index), payload); err != nil {
		return fmt.Errorf("put record meta failed, index=%s, error=%w", index, err)
	}
	return nil
}

func setAddRecordEvent(stub shim.ChaincodeStubInterface, index string, contractVersion int64, recordKey string) error {
	payload, err := json.Marshal(
		AddRecordEvent{
			RecordIndex:     index,
			ContractVersion: contractVersion,
			RecordKey:       recordKey,
		})
	if err != nil {
		return fmt.Errorf("marshal add record event failed, index=%s, error=%w", index, err)
	}
	if err := stub.SetEvent(addRecordEventName, payload); err != nil {
		return fmt.Errorf("set add record event failed, index=%s, error=%w", index, err)
	}
	return nil
}
