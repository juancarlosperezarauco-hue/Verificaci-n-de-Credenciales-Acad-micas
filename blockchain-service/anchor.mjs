import {
  Contract,
  JsonRpcProvider,
  Wallet,
  ZeroHash,
  getAddress,
  FetchRequest,
} from "ethers";

export const ABI = [
  "function issuer() view returns (address)",
  "function hashes(bytes32) view returns (bytes32)",
  "function anchor(bytes32,bytes32)",
  "event Anchored(bytes32 indexed id,bytes32 indexed documentHash)",
];

export class AnchorClient {
  #queue = Promise.resolve();
  constructor({
    rpc,
    privateKey,
    address,
    chainId,
    fromBlock = 0,
    confirmations = 2,
  }) {
    if (
      !Number.isSafeInteger(chainId) ||
      chainId <= 0 ||
      !Number.isSafeInteger(fromBlock) ||
      fromBlock < 0 ||
      confirmations < 1 ||
      confirmations > 50
    )
      throw Error("Invalid chain configuration");
    this.chainId = chainId;
    this.fromBlock = fromBlock;
    this.confirmations = confirmations;
    const transport = new FetchRequest(rpc);
    transport.timeout = 10_000;
    this.provider = new JsonRpcProvider(transport, undefined, { cacheTimeout: -1 });
    this.wallet = new Wallet(privateKey, this.provider);
    this.contract = new Contract(getAddress(address), ABI, this.wallet);
  }
  anchor(id, hash) {
    if (
      !/^0x[\da-f]{64}$/.test(id) ||
      !/^0x[\da-f]{64}$/.test(hash) ||
      id === ZeroHash ||
      hash === ZeroHash
    )
      return Promise.reject(Error("Invalid anchor"));
    // A single writer avoids nonce races. Contract state remains authoritative after restart.
    const result = this.#queue.then(() => this.#submit(id, hash));
    this.#queue = result.catch(() => {});
    return result;
  }
  async #submit(id, hash) {
    const network = await this.provider.getNetwork();
    if (network.chainId !== BigInt(this.chainId))
      throw Error("Unexpected chain");
    if (getAddress(await this.contract.issuer()) !== this.wallet.address)
      throw Error("Unauthorized signer");
    let registered = await this.contract.hashes(id);
    let receipt;
    if (registered === ZeroHash) {
      const transaction = await this.contract.anchor(id, hash);
      receipt = await transaction.wait(this.confirmations, 25_000);
    } else {
      if (registered !== hash) throw Error("Conflicting anchor");
      // Recover a successful transaction after HTTP/worker failure, without publishing again.
      const logs = await this.contract.queryFilter(
        this.contract.filters.Anchored(id, hash),
        this.fromBlock,
      );
      if (logs.length !== 1) throw Error("Anchor event not found");
      receipt = await this.provider.getTransactionReceipt(
        logs[0].transactionHash,
      );
    }
    if (
      !receipt ||
      receipt.status !== 1 ||
      (await receipt.confirmations()) < this.confirmations
    )
      throw Error("Confirmation pending");
    const block = await this.provider.getBlock(receipt.blockNumber);
    if (
      !block ||
      block.hash !== receipt.blockHash ||
      getAddress(receipt.to) !== getAddress(this.contract.target)
    )
      throw Error("Noncanonical receipt");
    const event = receipt.logs.some((log) => {
      if (getAddress(log.address) !== getAddress(this.contract.target))
        return false;
      try {
        const parsed = this.contract.interface.parseLog(log);
        return (
          parsed?.name === "Anchored" &&
          parsed.args[0] === id &&
          parsed.args[1] === hash
        );
      } catch {
        return false;
      }
    });
    registered = await this.contract.hashes(id);
    if (!event || registered !== hash) throw Error("Receipt mismatch");
    return {
      transactionHash: receipt.hash,
      chainId: this.chainId,
      contractAddress: getAddress(this.contract.target),
      blockNumber: receipt.blockNumber,
      blockHash: receipt.blockHash,
      documentHash: hash,
      anchorId: id,
    };
  }
  close() {
    this.provider.destroy();
  }
}
