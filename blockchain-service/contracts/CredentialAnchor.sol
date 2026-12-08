// SPDX-License-Identifier: MIT
pragma solidity ^0.8.24;

/// Integrity registry, NOT a transferable academic qualification or a revocation registry.
/// Contains no personal information. The application registry owns academic validity.
contract CredentialAnchor {
    address public immutable issuer;
    mapping(bytes32 => bytes32) public hashes;
    event Anchored(bytes32 indexed id, bytes32 indexed documentHash);
    error Forbidden();
    error ConflictingAnchor();
    error EmptyAnchor();

    constructor(address authorizedIssuer) {
        if (authorizedIssuer == address(0)) revert Forbidden();
        issuer = authorizedIssuer;
    }

    function anchor(bytes32 id, bytes32 documentHash) external {
        if (msg.sender != issuer) revert Forbidden();
        if (id == bytes32(0) || documentHash == bytes32(0)) revert EmptyAnchor();
        bytes32 previous = hashes[id];
        if (previous != bytes32(0)) {
            if (previous != documentHash) revert ConflictingAnchor();
            return;
        }
        hashes[id] = documentHash;
        emit Anchored(id, documentHash);
    }
}
