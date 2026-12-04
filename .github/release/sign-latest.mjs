// Signs latest.json with the release key (Ed25519), writing latest.json.sig: the base64 signature
// of the file's exact bytes. The key comes from the UPDATE_SIGNING_KEY secret, never a file.
//
//   UPDATE_SIGNING_KEY=<pem> node sign-latest.mjs dist/latest.json
//   node sign-latest.mjs --verify latest.json   (checks latest.json.sig against the app's public key)
import { createPrivateKey, createPublicKey, sign, verify } from "node:crypto";
import { readFileSync, writeFileSync } from "node:fs";
import { pathToFileURL } from "node:url";

/** The DER header that wraps a raw 32-byte Ed25519 public key as SPKI. */
const SPKI_PREFIX = Buffer.from("302a300506032b6570032100", "hex");

export function signLatest(bytes, privateKeyPem) {
  return sign(null, bytes, createPrivateKey(privateKeyPem)).toString("base64");
}

export function verifyLatest(bytes, signatureBase64, rawPublicKeyBase64) {
  const key = createPublicKey({ key: Buffer.concat([SPKI_PREFIX, Buffer.from(rawPublicKeyBase64, "base64")]), format: "der", type: "spki" });
  return verify(null, bytes, key, Buffer.from(signatureBase64.trim(), "base64"));
}

if (import.meta.url === pathToFileURL(process.argv[1] ?? "").href) {
  if (process.argv[2] === "--verify") {
    const file = process.argv[3];
    const publicKey = readFileSync(new URL("../../android/desktop/src/main/resources/update-public-key.txt", import.meta.url), "utf8").trim();
    const ok = verifyLatest(readFileSync(file), readFileSync(`${file}.sig`, "utf8"), publicKey);
    console.log(ok ? "valid: signed with the app's key" : "INVALID signature");
    process.exit(ok ? 0 : 1);
  }
  const pem = process.env.UPDATE_SIGNING_KEY;
  if (!pem) throw new Error("UPDATE_SIGNING_KEY is not set");
  const file = process.argv[2];
  writeFileSync(`${file}.sig`, signLatest(readFileSync(file), pem) + "\n");
  console.log(`signed ${file}`);
}
