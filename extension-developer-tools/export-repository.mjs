import { execFileSync } from "node:child_process";
import { copyFile, mkdir, writeFile } from "node:fs/promises";
import { join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

// Build a separate, allowlisted distribution. Never copy the application checkout.
const [slug, output] = process.argv.slice(2);
if (!output || (slug !== "--local" && !/^[a-z0-9-]+\/[a-z0-9_-]+$/i.test(slug))) {
    throw new Error("Usage: node export-repository.mjs --local|OWNER/REPO NEW_DIRECTORY");
}
const root = fileURLToPath(new URL("../", import.meta.url));
const destination = resolve(output);
const samples = ["calendar", "hello-nuvio", "home-customizer", "iptv", "music-radio", "stream-manager"];
if (slug === "--local") {
    await mkdir(destination);
    const cli = fileURLToPath(new URL("./extension.mjs", import.meta.url));
    for (const name of samples) {
        const file = execFileSync(process.execPath, [cli, "local", join(root, "reference-extensions", name)]);
        await writeFile(join(destination, name + ".nuvio.json"), file);
    }
    await copyFile(join(root, "LICENSE"), join(destination, "LICENSE"));
    await copyFile(join(root, "extension-developer-tools", "stage-tv.ps1"), join(destination, "stage-tv.ps1"));
    await copyFile(join(root, "extension-developer-tools", "import_iptv.py"), join(destination, "import_iptv.py"));
    await copyFile(join(root, "docs", "IPTV.md"), join(destination, "IPTV.md"));
    await writeFile(join(destination, "README.txt"), [
        "Nuvio Modular · SDK 1.2 · Full debug",
        "Select Import development package in Extensions and choose a .nuvio.json file.",
        "On Windows with ADB and a debuggable APK, run from this folder in PowerShell:",
        ".\\stage-tv.ps1 -Serial YOUR_TV_SERIAL -Package iptv",
        "Then select Extensions > Review package from ADB and check the requested permissions.",
        "See IPTV.md for playlist, Xtream and TV guide import. Open Live TV to index channels.",
        "These packages are unsigned. Some extensions contact public media or data services when used.",
        "Available packages: " + samples.join(", "), ""
    ].join("\r\n"));
    console.log(destination);
    process.exit(0);
}
const base = "https://raw.githubusercontent.com/" + slug + "/main/";
await mkdir(destination);
await copyFile(join(root, "LICENSE"), join(destination, "LICENSE"));
await copyFile(join(root, "reference-extensions", ".gitattributes"), join(destination, ".gitattributes"));
for (const name of samples) {
    const target = join(destination, name);
    await mkdir(target);
    for (const file of ["manifest.json", "main.js"]) {
        await copyFile(join(root, "reference-extensions", name, file), join(target, file));
    }
}
const index = execFileSync(process.execPath, [
    fileURLToPath(new URL("./marketplace.mjs", import.meta.url)), base,
    "Nuvio Modular Examples", ...samples.map(name => join(destination, name))
]);
await writeFile(join(destination, "index.json"), index);
const lines = [
    "# Nuvio Modular extensions", "",
    "Community examples for the modular GitHub Full build (SDK 1.1). These packages are unsigned.",
    "Review the source, requested permissions and network origins before installation.", "",
    "Add this URL under **Extensions → Marketplace → Add repository**", "", base + "index.json", "",
    "Alternatively paste one of these manifest URLs under **Extensions → Installed**.", "",
    ...JSON.parse(index).extensions.map(item => "- [" + item.name + "](" + item.manifestUrl + ") — " + item.description),
    "", "Open Live TV once to index its test channels. Favorites appear on Home.",
    "Music and Radio includes an AAC playback test in case the recording is unavailable.",
    "", "Distributed under GPL-3.0-or-later. See LICENSE.", ""
];
await writeFile(join(destination, "README.md"), lines.join("\n"));
console.log(destination);
