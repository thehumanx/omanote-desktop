// Writes a release's latest.json: its version, notes, and for each installer its URL, size and
// SHA-256 (spec 2026-12-04-apps-only-website-and-desktop-releases §3). The desktop app trusts it
// only with sign-latest.mjs's signature beside it.
//
//   node write-latest.mjs --version 1.0.1 --notes release-notes.md --assets dist --base <url/>
import { createHash } from "node:crypto";
import { existsSync, readFileSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { pathToFileURL } from "node:url";

/** The fixed installer names, and the platform key the app looks itself up by. */
export const ASSET_KEYS = {
  "omanote-windows-x64.msi": "windows-x64",
  "omanote-macos-arm64.dmg": "macos-arm64",
  "omanote-macos-x64.dmg": "macos-x64",
  "omanote-linux-x64.AppImage": "linux-appimage",
  "omanote-linux-amd64.deb": "linux-deb",
};

export function writeLatest({ version, notes, assetsDir, base }) {
  const platforms = {};
  for (const [name, key] of Object.entries(ASSET_KEYS)) {
    const path = join(assetsDir, name);
    if (!existsSync(path)) continue;
    const bytes = readFileSync(path);
    platforms[key] = { url: `${base}${name}`, size: bytes.length, sha256: createHash("sha256").update(bytes).digest("hex") };
  }
  return { version, notes, platforms };
}

function arg(name) {
  const i = process.argv.indexOf(`--${name}`);
  if (i === -1 || !process.argv[i + 1]) throw new Error(`missing --${name}`);
  return process.argv[i + 1];
}

if (import.meta.url === pathToFileURL(process.argv[1] ?? "").href) {
  const assetsDir = arg("assets");
  const latest = writeLatest({ version: arg("version"), notes: readFileSync(arg("notes"), "utf8").trim(), assetsDir, base: arg("base") });
  const missing = Object.values(ASSET_KEYS).filter((key) => !latest.platforms[key]);
  if (missing.length) throw new Error(`no installer for: ${missing.join(", ")}`);
  writeFileSync(join(assetsDir, "latest.json"), JSON.stringify(latest, null, 2) + "\n");
  console.log(`latest.json: ${latest.version}, ${Object.keys(latest.platforms).length} installers`);
}
