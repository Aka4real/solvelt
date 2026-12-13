#!/usr/bin/env node
// PreToolUse hook: blocks CoinGecko / Jupiter / paid-RPC secrets from being written into android/.
// Reads the hook payload (JSON) on stdin, writes a decision (JSON) on stdout.
// Exit code is always 0; blocking is done via {"decision": "deny"}.
import path from "node:path";
import { fileURLToPath } from "node:url";

const REPO_ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");

const SECRET_PATTERNS = [
  { name: "CoinGecko API key (CG-...)", re: /\bCG-[A-Za-z0-9_-]{16,}/ },
  { name: "x-cg-pro-api-key header", re: /x-cg-pro-api-key/i },
  { name: "x-cg-demo-api-key header", re: /x-cg-demo-api-key/i },
  { name: "JUPITER_API_KEY", re: /JUPITER_API_KEY/i },
  { name: "x-api-key header", re: /x-api-key/i },
  { name: "RPC query api_key", re: /[?&]api[-_]?key=[A-Za-z0-9_-]{8,}/i },
];

// Argument names that hold a file path in file tools.
const PATH_KEYS = ["TargetFile", "AbsolutePath", "FilePath", "Path", "path", "file_path"];
// Only inspect newly written content fields so removing a secret or reading a file is never blocked.
const WRITE_CONTENT_KEYS = ["CodeContent", "ReplacementContent", "content", "new_string"];
// Argument names that hold a working directory / shell command.
const CWD_KEYS = ["Cwd", "cwd"];
const COMMAND_KEYS = ["CommandLine", "command"];

function allow() {
  process.stdout.write(JSON.stringify({ decision: "allow" }));
}

function deny(reason) {
  process.stdout.write(JSON.stringify({ decision: "deny", reason }));
}

function extractWriteStrings(args) {
  const out = [];
  for (const k of WRITE_CONTENT_KEYS) {
    if (typeof args[k] === "string") out.push(args[k]);
  }
  if (Array.isArray(args.ReplacementChunks)) {
    for (const chunk of args.ReplacementChunks) {
      if (chunk && typeof chunk.ReplacementContent === "string") {
        out.push(chunk.ReplacementContent);
      }
    }
  }
  return out;
}

function firstString(args, keys) {
  for (const k of keys) if (typeof args[k] === "string") return args[k];
  return undefined;
}

function isInAndroid(p, base) {
  if (!p) return false;
  const abs = path.resolve(base, p);
  const rel = path.relative(REPO_ROOT, abs);
  return rel === "android" || rel.startsWith("android" + path.sep);
}

function findSecret(text) {
  return SECRET_PATTERNS.find(({ re }) => re.test(text));
}

async function readStdin() {
  const chunks = [];
  for await (const c of process.stdin) chunks.push(c);
  return Buffer.concat(chunks).toString("utf8");
}

try {
  const input = JSON.parse((await readStdin()) || "{}");
  const args = input?.toolCall?.args ?? {};
  const base = input?.cwd || REPO_ROOT;

  const targetPath = firstString(args, PATH_KEYS);
  const cwd = firstString(args, CWD_KEYS);
  const command = firstString(args, COMMAND_KEYS);

  let touchesAndroid = false;
  let payload = "";

  if (targetPath) {
    // File tool: only check newly written content fields (read-only tools & deletions pass).
    touchesAndroid = isInAndroid(targetPath, base);
    payload = extractWriteStrings(args).join("\n");
  } else if (command !== undefined) {
    // Shell command: block when Cwd is in android/ or command references android/ (including cd android && ...).
    const cmdCwd = cwd ? path.resolve(base, cwd) : base;
    touchesAndroid =
      isInAndroid(cmdCwd, base) || /(^|[\s"'=:/;(&|])(\.\/)?android(\/|\b)/.test(command);
    payload = command;
  }

  if (touchesAndroid && payload.length > 0) {
    const hit = findSecret(payload);
    if (hit) {
      deny(
        `Blocked by guard-secrets: ${hit.name} must never be written into android/. ` +
          `Keep keys in proxy/ (wrangler secrets or proxy/.dev.vars) and call them through the proxy.`,
      );
    } else {
      allow();
    }
  } else {
    allow();
  }
} catch {
  // Hooks fail open on error; never wedge the agent on a malformed payload.
  allow();
}
