// SPDX-License-Identifier: MIT
pragma solidity ^0.8.20;

contract EventLogAnchor {
    error NotOwner();
    error BadPrevHash(uint256 index, bytes32 expected, bytes32 provided);
    error IndexOutOfBounds(uint256 index, uint256 length);
    error ZeroOwner();

    address public owner;
    uint256 public length;
    bytes32 public chainRoot;

    mapping(uint256 => bytes32) public eventHashes;
    mapping(uint256 => bytes32) public prevHashes;

    mapping(bytes32 => uint256) public batchLengths;
    mapping(bytes32 => bytes32) public batchChainRoots;
    mapping(bytes32 => mapping(uint256 => bytes32)) public batchEventHashes;
    mapping(bytes32 => mapping(uint256 => bytes32)) public batchPrevHashes;

    event HashAppended(uint256 indexed index, bytes32 eventHash, bytes32 prevHash, uint256 timestamp);
    event BatchHashAppended(bytes32 indexed batchId, uint256 indexed index, bytes32 eventHash, bytes32 prevHash, uint256 timestamp);
    event OwnershipTransferred(address indexed previousOwner, address indexed newOwner);

    modifier onlyOwner() {
        if (msg.sender != owner) revert NotOwner();
        _;
    }

    constructor() {
        owner = msg.sender;
        chainRoot = bytes32(0);
        length = 0;
    }

    function appendHash(bytes32 eventHash, bytes32 prevHash) external onlyOwner {
        if (length > 0 && prevHash != eventHashes[length - 1]) {
            revert BadPrevHash(length, eventHashes[length - 1], prevHash);
        }
        if (length == 0 && prevHash != bytes32(0)) {
            revert BadPrevHash(0, bytes32(0), prevHash);
        }

        eventHashes[length] = eventHash;
        prevHashes[length] = prevHash;
        chainRoot = keccak256(abi.encodePacked(chainRoot, eventHash));
        length++;

        emit HashAppended(length - 1, eventHash, prevHash, block.timestamp);
    }

    function getChainRoot() external view returns (bytes32) {
        return chainRoot;
    }

    function getHashAt(uint256 index) external view returns (bytes32 eventHash, bytes32 prevHash) {
        if (index >= length) revert IndexOutOfBounds(index, length);
        return (eventHashes[index], prevHashes[index]);
    }

    function getLength() external view returns (uint256) {
        return length;
    }

    function appendBatchHash(bytes32 batchId, bytes32 eventHash, bytes32 prevHash) external onlyOwner {
        uint256 len = batchLengths[batchId];
        if (len > 0 && prevHash != batchEventHashes[batchId][len - 1]) {
            revert BadPrevHash(len, batchEventHashes[batchId][len - 1], prevHash);
        }
        if (len == 0 && prevHash != bytes32(0)) {
            revert BadPrevHash(0, bytes32(0), prevHash);
        }

        batchEventHashes[batchId][len] = eventHash;
        batchPrevHashes[batchId][len] = prevHash;
        batchChainRoots[batchId] = keccak256(abi.encodePacked(batchChainRoots[batchId], eventHash));
        batchLengths[batchId] = len + 1;

        emit BatchHashAppended(batchId, len, eventHash, prevHash, block.timestamp);
    }

    function getBatchChainRoot(bytes32 batchId) external view returns (bytes32) {
        return batchChainRoots[batchId];
    }

    function getBatchHashAt(bytes32 batchId, uint256 index) external view returns (bytes32 eventHash, bytes32 prevHash) {
        uint256 len = batchLengths[batchId];
        if (index >= len) revert IndexOutOfBounds(index, len);
        return (batchEventHashes[batchId][index], batchPrevHashes[batchId][index]);
    }

    function getBatchLength(bytes32 batchId) external view returns (uint256) {
        return batchLengths[batchId];
    }

    function transferOwnership(address newOwner) external onlyOwner {
        if (newOwner == address(0)) revert ZeroOwner();
        emit OwnershipTransferred(owner, newOwner);
        owner = newOwner;
    }
}