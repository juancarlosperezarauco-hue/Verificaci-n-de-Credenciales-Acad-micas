import { test } from "node:test";
import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { resolve } from "node:path";

test("startup failures do not disclose a malformed private key", () => {
  const value = "private-configuration-fixture-do-not-disclose";
  const run = spawnSync(process.execPath, ["server.mjs"], {
    encoding: "utf8",
    timeout: 5000,
    env: {
      ...process.env,
      ANCHOR_SERVICE_TOKEN: "test-token-".repeat(5),
      ANCHOR_CHAIN_ID: "31337",
      ANCHOR_PRIVATE_KEY: value,
      ANCHOR_RPC_URL: "http://127.0.0.1:1",
      ANCHOR_CONTRACT: "0x" + "1".repeat(40),
    },
  });
  assert.notEqual(run.status, 0);
  assert.ok(!(run.stderr + run.stdout).includes(value));
  assert.match(run.stderr, /Invalid private signer configuration/);
});

test("bootstrap refuses to write wallet configuration inside the repository", () => {
  const run = spawnSync(
    process.execPath,
    ["deploy-local.mjs", resolve("wallet.env")],
    { encoding: "utf8", timeout: 5000 },
  );
  assert.notEqual(run.status, 0);
  assert.match(run.stderr, /outside the repository/);
});
