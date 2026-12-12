import { execFileSync } from "node:child_process";
import { readFile } from "node:fs/promises";
import { basename, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

async function main() {
    const [source, name, ...directories] = process.argv.slice(2);
    if (!source || !name || !directories.length || directories.length > 80 || name.length > 64) {
        throw new Error("Usage: node marketplace.mjs BASE_HTTPS_URL DISPLAY_NAME PACKAGE_DIRECTORY...");
    }
    const base = new URL(source.endsWith("/") ? source : source + "/");
    if (base.protocol !== "https:" || base.username || base.password || base.hash || base.search || base.port) {
        throw new Error("Expected a public HTTPS base URL with a directory path");
    }
    const extensions = [];
    const tool = fileURLToPath(new URL("./extension.mjs", import.meta.url));
    for (const directory of directories) {
        const root = resolve(directory);
        execFileSync(process.execPath, [tool, "verify", root], { stdio: ["ignore", "ignore", "inherit"] });
        const { id, name, description, category = "Other", author } = JSON.parse(await readFile(join(root, "manifest.json"), "utf8"));
        if (extensions.some(entry => entry.id === id)) throw new Error("Duplicate extension ID " + id);
        extensions.push({ id, name, description, category, author,
            manifestUrl: new URL(encodeURIComponent(basename(root)) + "/manifest.json", base).href });
    }
    extensions.sort((left, right) => left.id.localeCompare(right.id));
    process.stdout.write(JSON.stringify({ indexVersion: 1, name, extensions }, null, 2) + "\n");
}

main().catch(error => {
    process.stderr.write(error.message + "\n");
    process.exitCode = 1;
});
