import http from "node:http";
import { timingSafeEqual } from "node:crypto";
import { AnchorClient } from "./anchor.mjs";

const token = process.env.ANCHOR_SERVICE_TOKEN ?? "";
if (token.length < 32) throw Error("Configure private ANCHOR_SERVICE_TOKEN");
const chainId = Number(process.env.ANCHOR_CHAIN_ID);
if (
  chainId !== 31337 &&
  process.env.ALLOW_PAID_CHAIN !== "explicitly-authorized"
)
  throw Error("Public chain requires explicit operator authorization");
let anchor;
try {
  anchor = new AnchorClient({
    rpc: process.env.ANCHOR_RPC_URL,
    privateKey: process.env.ANCHOR_PRIVATE_KEY,
    address: process.env.ANCHOR_CONTRACT,
    chainId,
    fromBlock: Number(process.env.ANCHOR_FROM_BLOCK ?? "0"),
    confirmations: Number(process.env.ANCHOR_CONFIRMATIONS ?? "2"),
  });
} catch {
  throw Error(
    "Invalid private signer configuration; check its protected configuration file",
  );
}
let busy = false;
const server = http.createServer(async (request, response) => {
  const reply = (status, value) => {
    response.writeHead(status, {
      "Content-Type": "application/json",
      "Cache-Control": "no-store",
    });
    response.end(JSON.stringify(value));
  };
  if (request.method === "GET" && request.url === "/health")
    return reply(200, { status: "ok" });
  const given = Buffer.from(String(request.headers["x-service-token"] ?? ""));
  const expected = Buffer.from(token);
  if (given.length !== expected.length || !timingSafeEqual(given, expected))
    return reply(401, { message: "Unauthorized" });
  if (request.method !== "POST" || request.url !== "/anchor")
    return reply(404, { message: "Not found" });
  if (busy) return reply(429, { message: "Signer busy" });
  busy = true;
  try {
    let content = "";
    for await (const chunk of request) {
      content += chunk.toString("utf8");
      if (content.length > 1024)
        return reply(413, { message: "Body too large" });
    }
    let body;
    try {
      body = JSON.parse(content);
    } catch {
      return reply(400, { message: "Invalid request" });
    }
    if (
      Object.keys(body).sort().join(",") !== "anchorId,documentHash" ||
      !/^0x[\da-f]{64}$/.test(body.anchorId) ||
      !/^0x[\da-f]{64}$/.test(body.documentHash)
    )
      return reply(400, { message: "Invalid anchor" });
    reply(200, await anchor.anchor(body.anchorId, body.documentHash));
  } catch {
    reply(503, { message: "Anchor not confirmed; retry later" });
  } finally {
    busy = false;
  }
});
server.requestTimeout = 30_000;
server.headersTimeout = 10_000;
server.maxConnections = 8;
server.listen(8011, "0.0.0.0");
process.on("SIGTERM", () =>
  server.close(() => {
    anchor.close();
    process.exit(0);
  }),
);
