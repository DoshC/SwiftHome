// Builds app/src/main/assets/debloat.json from the community-reviewed
// Universal Android Debloater (next generation) list - GPL-3.0, like SwiftHome.
// https://github.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation
//
// Only "Recommended" entries are kept: UAD's safest level ("safe to remove,
// no impact on basic functionality"). SwiftHome only *disables* them, and
// shows only the ones actually installed on the TV, so everything is reversible.
//
// Usage: node tools/build-debloat-list.mjs <path/to/uad_lists.json>
import { readFileSync, writeFileSync, mkdirSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const src = process.argv[2];
if (!src) {
  console.error("usage: node tools/build-debloat-list.mjs <uad_lists.json>");
  process.exit(1);
}
const uad = JSON.parse(readFileSync(src, "utf8"));
const out = {};
for (const [pkg, e] of Object.entries(uad)) {
  if (e.removal !== "Recommended") continue;
  // First sentence/line of the description is enough for a TV row.
  const first = (e.description || "").split(/\n|(?<=\.)\s/)[0].trim().slice(0, 140);
  out[pkg] = [e.list, first];
}
const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const dest = join(root, "app/src/main/assets/debloat.json");
mkdirSync(dirname(dest), { recursive: true });
writeFileSync(dest, JSON.stringify(out));
console.log(`${Object.keys(out).length} recommended entries -> ${dest}`);
