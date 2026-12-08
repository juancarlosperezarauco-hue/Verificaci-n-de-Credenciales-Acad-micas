import { JsonRpcProvider, Wallet, ContractFactory } from "ethers";
import { readFile, writeFile, mkdir } from "node:fs/promises";
import { dirname, resolve, relative, isAbsolute } from "node:path";
import { fileURLToPath } from "node:url";
import { randomBytes } from "node:crypto";
import solc from "solc";

// Explicit local-chain bootstrap. Never funds or deploys on a real network.
const output = process.argv[2];
if (!output)
  throw Error(
    "Provide an absolute private .env output path outside the repository",
  );
const target = resolve(output),
  root = fileURLToPath(new URL("..", import.meta.url));
const child = relative(root, target);
if (
  !isAbsolute(output) ||
  child === "" ||
  (!child.startsWith("..") && !isAbsolute(child))
)
  throw Error("Use an absolute private path outside the repository");
const rpc = process.env.LOCAL_ANCHOR_RPC ?? "http://127.0.0.1:18545";
const provider = new JsonRpcProvider(rpc);
try {
  if ((await provider.getNetwork()).chainId !== 31337n)
    throw Error("Only local chain 31337 is allowed");
  try {
    await readFile(target);
    throw Error(
      "Private configuration already exists. Reuse it; do not redeploy blindly.",
    );
  } catch (error) {
    if (error.code !== "ENOENT") throw error;
  }
  const wallet = new Wallet(Wallet.createRandom().privateKey, provider);
  await provider.send("anvil_setBalance", [
    wallet.address,
    "0x56bc75e2d63100000",
  ]);
  const source = await readFile(
    new URL("./contracts/CredentialAnchor.sol", import.meta.url),
    "utf8",
  );
  const result = JSON.parse(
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
  if ((result.errors ?? []).some((item) => item.severity === "error"))
    throw Error("Contract compilation failed");
  const artifact = result.contracts["Anchor.sol"].CredentialAnchor;
  const contract = await new ContractFactory(
    artifact.abi,
    artifact.evm.bytecode.object,
    wallet,
  ).deploy(wallet.address);
  await contract.waitForDeployment();
  const receipt = await contract.deploymentTransaction().wait();
  await mkdir(dirname(target), { recursive: true });
  await writeFile(
    target,
    `ANCHOR_PRIVATE_KEY=${wallet.privateKey}\nANCHOR_CONTRACT=${await contract.getAddress()}\nANCHOR_CHAIN_ID=31337\nANCHOR_FROM_BLOCK=${receipt.blockNumber}\nANCHOR_CONFIRMATIONS=2\nANCHOR_SERVICE_TOKEN=${randomBytes(32).toString("hex")}\n`,
    { flag: "wx", mode: 0o600 },
  );
  console.log(
    "Local contract deployed. Private configuration written; no secret printed.",
  );
} finally {
  provider.destroy();
}
