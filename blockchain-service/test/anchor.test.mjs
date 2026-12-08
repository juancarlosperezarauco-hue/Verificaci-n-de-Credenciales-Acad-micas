import { test } from "node:test";
import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { readFile } from "node:fs/promises";
import net from "node:net";
import solc from "solc";
import {
  JsonRpcProvider,
  ContractFactory,
  Contract,
  Wallet,
  randomBytes,
  hexlify,
} from "ethers";
import { AnchorClient, ABI } from "../anchor.mjs";

test(
  "actual EVM: authorization, receipt, retry without new transaction, hash conflict and chain mismatch",
  { timeout: 60_000 },
  async () => {
    const listener = net.createServer();
    await new Promise((resolve) => listener.listen(0, "127.0.0.1", resolve));
    const port = listener.address().port;
    await new Promise((resolve) => listener.close(resolve));
    const child = spawn(
      process.execPath,
      [
        "node_modules/@foundry-rs/anvil/bin.mjs",
        "--port",
        String(port),
        "--silent",
        "--chain-id",
        "31337",
      ],
      { stdio: "ignore" },
    );
    const rpc = `http://127.0.0.1:${port}`;
    const provider = new JsonRpcProvider(rpc, undefined, { cacheTimeout: -1 });
    const clients = [];
    try {
      let ready = false;
      for (let i = 0; i < 60; i++) {
        try {
          await provider.getBlockNumber();
          ready = true;
          break;
        } catch {
          await new Promise((resolve) => setTimeout(resolve, 150));
        }
      }
      assert.ok(ready, "local Anvil starts");
      const wallet = new Wallet(Wallet.createRandom().privateKey, provider);
      await provider.send("anvil_setBalance", [
        wallet.address,
        "0x56bc75e2d63100000",
      ]);
      const source = await readFile(
        new URL("../contracts/CredentialAnchor.sol", import.meta.url),
        "utf8",
      );
      const output = JSON.parse(
        solc.compile(
          JSON.stringify({
            language: "Solidity",
            sources: { "Anchor.sol": { content: source } },
            settings: {
              evmVersion: "paris",
              outputSelection: { "*": { "*": ["abi", "evm.bytecode.object"] } },
            },
          }),
        ),
      );
      assert.ok(
        !(output.errors ?? []).some((error) => error.severity === "error"),
      );
      const artifact = output.contracts["Anchor.sol"].CredentialAnchor;
      const contract = await new ContractFactory(
        artifact.abi,
        artifact.evm.bytecode.object,
        wallet,
      ).deploy(wallet.address);
      await contract.waitForDeployment();
      const address = await contract.getAddress();
      const config = {
        rpc,
        privateKey: wallet.privateKey,
        address,
        chainId: 31337,
        confirmations: 1,
      };
      const client = new AnchorClient(config);
      clients.push(client);
      const id = hexlify(randomBytes(32)),
        hash = hexlify(randomBytes(32));
      const receipt = await client.anchor(id, hash);
      assert.equal(receipt.documentHash, hash);
      assert.equal(receipt.anchorId, id);
      assert.equal(receipt.chainId, 31337);
      assert.match(receipt.transactionHash, /^0x[\da-f]{64}$/);
      const height = await provider.getBlockNumber();
      assert.deepEqual(await client.anchor(id, hash), receipt);
      assert.equal(
        await provider.getBlockNumber(),
        height,
        "idempotent retry sends no transaction",
      );
      await assert.rejects(
        () => client.anchor(id, hexlify(randomBytes(32))),
        /Conflicting/,
      );
      const attacker = new Wallet(Wallet.createRandom().privateKey, provider);
      await provider.send("anvil_setBalance", [
        attacker.address,
        "0x56bc75e2d63100000",
      ]);
      await assert.rejects(() =>
        new Contract(address, ABI, attacker).anchor(
          hexlify(randomBytes(32)),
          hash,
        ),
      );
      const wrong = new AnchorClient({ ...config, chainId: 137 });
      clients.push(wrong);
      await assert.rejects(() => wrong.anchor(id, hash), /Unexpected chain/);
      await assert.rejects(() => client.anchor("0x00", hash), /Invalid anchor/);
      assert.equal(
        await contract.hashes(id),
        hash,
        "stored on chain, not a mocked hash",
      );
    } finally {
      clients.forEach((client) => client.close());
      provider.destroy();
      child.kill();
    }
  },
);
