// Starts the packaged omanote the way a browser does (its extension's save, spec
// 2026-12-24-extension-to-app) and checks the answer: node check-helper.mjs <the app folder>
// Fails when nothing, or anything besides the one message, comes back on standard output. That is
// what a Windows program built without a console could do.
import { spawn } from "node:child_process";
import { existsSync, mkdtempSync, readdirSync } from "node:fs";
import { endianness, tmpdir } from "node:os";
import { join } from "node:path";

const folder = process.argv[2];
const program = ["omanote.exe", "bin/omanote", "omanote.app/Contents/MacOS/omanote"].map((p) => join(folder, p)).find(existsSync);
if (!program) throw new Error(`no omanote in ${folder}: ${readdirSync(folder)}`);

const little = endianness() === "LE";
const data = mkdtempSync(join(tmpdir(), "omanote-helper-"));
const message = Buffer.from(JSON.stringify({ v: 1, kind: "hello" }));
const length = Buffer.alloc(4);
if (little) length.writeUInt32LE(message.length); else length.writeUInt32BE(message.length);

const started = Date.now();
const helper = spawn(program, ["chrome-extension://foafmfgfdbdiiggmmfdoalgpfhkejbjn/"], {
  env: { ...process.env, APPDATA: data, XDG_DATA_HOME: data, HOME: data },
  stdio: ["pipe", "pipe", "inherit"],
});
const heard = [];
helper.stdout.on("data", (chunk) => heard.push(chunk));
helper.stdin.end(Buffer.concat([length, message]));
const giveUp = setTimeout(() => { console.error("no answer in 30 seconds"); helper.kill(); process.exit(1); }, 30_000);

helper.on("close", (code) => {
  clearTimeout(giveUp);
  const answer = Buffer.concat(heard);
  const size = answer.length < 4 ? -1 : little ? answer.readUInt32LE(0) : answer.readUInt32BE(0);
  if (size !== answer.length - 4) { console.error(`not one message (exit ${code}, ${answer.length} bytes): ${answer}`); process.exit(1); }
  const said = JSON.parse(answer.subarray(4).toString());
  if (!said.ok) { console.error("refused:", said); process.exit(1); }
  console.log(`answered in ${Date.now() - started} ms:`, said);
});
