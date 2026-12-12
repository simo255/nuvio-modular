import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { generateKeyPairSync } from "node:crypto";
import { copyFile, mkdtemp, readFile, rm, rmdir, writeFile } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import test from "node:test";

const cli = fileURLToPath(new URL("../extension.mjs", import.meta.url));
const template = new URL("../template/", import.meta.url);

test("packs and exports a signed package and rejects tampering", async () => {
    const temporary = await mkdtemp(join(tmpdir(), "nuvio-sdk-test-"));
    const run = (command, ...args) => spawnSync(process.execPath, [cli, command, temporary, ...args], {
        encoding: "utf8"
    });
    try {
        const manifest = join(temporary, "manifest.json");
        const entry = join(temporary, "main.js");
        const privateKeyPath = join(temporary, "test-publisher.pem");
        await copyFile(new URL("manifest.json", template), manifest);
        await copyFile(new URL("main.js", template), entry);
        const { privateKey } = generateKeyPairSync("ec", { namedCurve: "prime256v1" });
        await writeFile(privateKeyPath, privateKey.export({ type: "pkcs8", format: "pem" }));
        assert.equal(run("pack", privateKeyPath).status, 0);
        assert.equal(run("verify").status, 0);
        const exported = run("local");
        assert.equal(exported.status, 0);
        assert.deepEqual(Object.keys(JSON.parse(exported.stdout)), ["manifest", "bundle", "signature"]);

        const signedBytes = await readFile(manifest, "utf8");
        await writeFile(manifest, signedBytes + " ");
        assert.match(run("verify").stderr, /Publisher signature failed/);
        await writeFile(manifest, signedBytes);
        await writeFile(entry, "'unexpected bundle';");
        assert.match(run("verify").stderr, /SHA-256 mismatch/);
    } finally {
        for (const filename of ["manifest.json", "manifest.json.sig", "main.js", "test-publisher.pem"]) {
            await rm(join(temporary, filename), { force: true });
        }
        await rmdir(temporary);
    }
});
