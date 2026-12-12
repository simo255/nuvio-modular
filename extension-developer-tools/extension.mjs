import { createHash, createPrivateKey, createPublicKey, sign, timingSafeEqual, verify } from "node:crypto";
import { readFile, realpath, rename, rm, stat, writeFile } from "node:fs/promises";
import { isAbsolute, join, relative, resolve, sep } from "node:path";
import { Script } from "node:vm";
import Ajv2020 from "ajv/dist/2020.js";

const schema = JSON.parse(await readFile(new URL("../extension-sdk/manifest.schema.json", import.meta.url), "utf8"));
const validate = new Ajv2020({ allErrors: true }).compile(schema);
const decoder = new TextDecoder("utf-8", { fatal: true });

function ensure(condition, message) {
    if (!condition) throw new Error(message);
}

async function boundedRead(path, maxBytes) {
    const info = await stat(path);
    ensure(info.isFile() && info.size > 0 && info.size <= maxBytes, "Invalid file size");
    const content = await readFile(path);
    ensure(content.length <= maxBytes, "Invalid file size");
    return content;
}

function validateRelations(manifest) {
    const permissions = manifest.permissions ?? [];
    const origins = manifest.network?.allowedOrigins ?? [];
    for (const origin of origins) {
        const url = new URL(origin);
        ensure(url.origin === origin && /\.[a-z-]*[a-z]$/.test(url.hostname) &&
            !/\.(local|localhost|internal|test|invalid|onion)$/.test(url.hostname), "Invalid HTTPS origin");
    }
    ensure(Boolean(origins.length) === permissions.some((permission) => ["network", "player.play"].includes(permission)),
        "Network and playback permissions require HTTPS origins");
    const { screens, sidebar = [], home = [] } = manifest.contributes;
    const unique = (objects, key) => new Set(objects.map((item) => item[key])).size === objects.length;
    ensure(unique(screens, "id") && unique(sidebar, "id") && unique(sidebar, "screen") && unique(home, "id"),
        "Duplicate contribution IDs or sidebar destinations");
    ensure(home.length === 0 || permissions.includes("home.rows"), "Home contributions require home.rows");
    ensure([...sidebar, ...home].every(({ screen }) => screens.some(({ id }) => id === screen)),
        "Manifest links must target declared screens");
    const track = manifest.minApiVersion.split("+", 1)[0];
    ensure(/^1\.(?:[01]\.\d+|2\.0)(?:-|$)/.test(track), "Incompatible SDK version");
    ensure(!permissions.includes("library.read") || (permissions.includes("player.play") && !permissions.includes("network")),
        "Library access requires playback and excludes general HTTP");
}

function checkKey(key) {
    ensure(key.asymmetricKeyType === "ec" && key.asymmetricKeyDetails.namedCurve === "prime256v1",
        "A P-256 signing key is required");
    return key;
}

async function updateFile(file, bytes) {
    const temp = file + ".tmp-" + process.pid;
    await writeFile(temp, bytes, { flag: "wx" });
    try {
        await rename(temp, file);
    } catch (error) {
        await rm(temp, { force: true });
        throw error;
    }
}

async function run() {
    const [command, directory, keyPath, ...rest] = process.argv.slice(2);
    ensure(directory && rest.length === 0 && (["verify", "local"].includes(command) && !keyPath || command === "pack"),
        "Usage: node extension.mjs verify DIRECTORY | pack DIRECTORY [P256_PRIVATE_KEY] | local DIRECTORY");
    const root = await realpath(resolve(directory));
    const manifestPath = join(root, "manifest.json");
    const signaturePath = join(root, "manifest.json.sig");
    ensure(await realpath(manifestPath) === manifestPath, "Manifest must be a regular file inside the package");
    let bytes = await boundedRead(manifestPath, 24 * 1024);
    const manifest = JSON.parse(decoder.decode(bytes));
    const inspecting = command === "pack" ? { ...manifest, sha256: "0".repeat(64) } : manifest;
    ensure(validate(inspecting), new Ajv2020().errorsText(validate.errors));
    validateRelations(inspecting);
    const bundlePath = await realpath(join(root, manifest.entry));
    const bundleRelative = relative(root, bundlePath);
    ensure(bundleRelative && !isAbsolute(bundleRelative) && !bundleRelative.startsWith(".." + sep),
        "Bundle must be inside the package");
    const bundle = await boundedRead(bundlePath, 128 * 1024);
    new Script(decoder.decode(bundle), { filename: manifest.entry });
    const digest = createHash("sha256").update(bundle).digest("hex");

    if (command === "pack") {
        manifest.sha256 = digest;
        let signature = null;
        if (keyPath) {
            const key = checkKey(createPrivateKey(await boundedRead(resolve(keyPath), 8192)));
            const publicKey = createPublicKey(key).export({ type: "spki", format: "der" }).toString("base64");
            ensure(!manifest.publisher || manifest.publisher.publicKey === publicKey, "Publisher key changed");
            manifest.publisher = { publicKey };
            bytes = Buffer.from(JSON.stringify(manifest, null, 2) + "\n");
            signature = sign("sha256", bytes, key);
        } else {
            ensure(!manifest.publisher, "Provide the pinned publisher key when rebuilding a signed extension");
            bytes = Buffer.from(JSON.stringify(manifest, null, 2) + "\n");
        }
        if (signature) await updateFile(signaturePath, signature);
        await updateFile(manifestPath, bytes);
    } else {
        ensure(timingSafeEqual(Buffer.from(digest, "hex"), Buffer.from(manifest.sha256, "hex")), "Bundle SHA-256 mismatch");
        let signature = null;
        if (manifest.publisher) {
            const key = checkKey(createPublicKey({
                key: Buffer.from(manifest.publisher.publicKey, "base64"), type: "spki", format: "der"
            }));
            signature = await boundedRead(signaturePath, 104);
            ensure(verify("sha256", bytes, key, signature), "Publisher signature failed");
        }
        if (command === "local") {
            process.stdout.write(JSON.stringify({
                manifest: bytes.toString("base64"), bundle: bundle.toString("base64"),
                ...(signature ? { signature: signature.toString("base64") } : {})
            }) + "\n");
            return;
        }
    }
    process.stdout.write(manifest.id + " " + manifest.version + "\n");
}

run().catch((error) => {
    process.stderr.write(error.message + "\n");
    process.exitCode = 1;
});
