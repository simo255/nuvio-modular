import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { readFile, readdir } from "node:fs/promises";
import { fileURLToPath } from "node:url";
import { createContext, runInContext } from "node:vm";
import test from "node:test";

const bootstrap = await readFile(new URL("../../app/src/full/assets/nuvio-extension-bootstrap.js", import.meta.url), "utf8");
const directory = new URL("../../reference-extensions/", import.meta.url);
const examples = await readdir(directory, { withFileTypes: true });

function open(bundle, manifest, storage, hardware, catalogs = [], library = []) {
    const context = createContext({});
    runInContext(bootstrap, context, { timeout: 500 });
    runInContext(bundle, context, { timeout: 500 });
    function execute(script) {
        return runInContext(script, context, { timeout: 500 });
    }
    return async function dispatch(kind, id = "", argument = null) {
        execute("__nuvioHost.start(" + [kind, id, argument].map(value => JSON.stringify(value)).join(",") + ")");
        for (let iteration = 0; iteration < 30; iteration++) {
            await new Promise(resolve => setImmediate(resolve));
            const packet = JSON.parse(execute("__nuvioHost.poll()"));
            if (packet.state === "done") return packet.result;
            if (packet.state === "error") throw new Error("Extension " + manifest.id + " failed");
            if (packet.state === "pending") continue;
            assert.equal(packet.state, "request");
            const { method, argument } = packet;
            let value = null;
            if (method === "storage.get") value = storage.get(argument.key) ?? null;
            else if (method === "storage.set") {
                storage.set(argument.key, argument.value);
                value = argument.value;
            } else if (method === "storage.remove") storage.delete(argument.key);
            else if (method === "player.play") hardware.push(argument);
            else if (method === "catalog.publish") catalogs.push(argument.items);
            else if (method === "library.play") hardware.push(argument);
            else if (method === "library.list") {
                const {group, ids, text = "", offset = 0, groupOffset = 0} = argument.query;
                const rows = library.filter(row => (!group || row.group === group) &&
                    (!ids || ids.includes(row.id)) && row.title.includes(text));
                const groups = [...new Set(library.map(row => row.group))];
                value = { size: library.length, total: rows.length, items: rows.slice(offset, offset + 8),
                    groupCount: groups.length, groups: groups.slice(groupOffset, groupOffset + 10) };
            }
            else if (method === "http.get") value = {
                status: 200,
                text: JSON.stringify([{ date: "2026-12-25", localName: "Christmas Day" }])
            };
            else assert.fail("Unexpected SDK operation " + method);
            execute("__nuvioHost.respond(" + packet.sequence + ", true, " + JSON.stringify(value) + ")");
        }
        assert.fail("Extension operation did not complete");
    };
}

const actions = {
    "hello-nuvio": ["increment", null, "Count: 1"],
    calendar: ["refresh", null, "Christmas Day"],
    "stream-manager": ["audio", null, "AAC audio rendition"],
    "home-customizer": ["label", "Film list", "Film list"],
    iptv: ["star-0", null, "Remove favorite"],
    "music-radio": ["play", null, "Cello Suite No. 1"]
};

for (const example of examples.filter(item => item.isDirectory())) {
    test("loads and interacts with " + example.name, async () => {
        const root = new URL(example.name + "/", directory);
        const manifest = JSON.parse(await readFile(new URL("manifest.json", root), "utf8"));
        const bundle = await readFile(new URL(manifest.entry, root), "utf8");
        assert.equal(createHash("sha256").update(bundle).digest("hex"), manifest.sha256, fileURLToPath(root));
        const storage = new Map();
        const media = [];
        const catalogs = [];
        const dispatch = open(bundle, manifest, storage, media, catalogs);
        await dispatch("activate", "", { metadata: { ...manifest, apiVersion: "1.2.0" }, capabilities: {} });
        for (const screen of manifest.contributes.screens) {
            const result = await dispatch("render", screen.id);
            assert.equal(result.type, "screen");
            assert.ok(result.children.length > 0);
        }
        const [event, argument, expected] = actions[example.name];
        await dispatch("render", "home");
        await dispatch("event", event, argument);
        assert.ok(JSON.stringify(await dispatch("render", "home")).includes(expected));
        if (example.name === "iptv") {
            assert.deepEqual(catalogs[0].map(item => item.home), [false, false]);
            assert.deepEqual(catalogs[1].filter(item => item.home).map(item => item.screen), ["demo-av"]);
            assert.match(JSON.stringify(await dispatch("render", "demo-av")), /Remove favorite/);
            await dispatch("event", "star-0");
            assert.equal(catalogs[2].some(item => item.home), false);
        }
        if (["music-radio", "stream-manager"].includes(example.name)) {
            assert.equal(media.length, 1);
            assert.ok(manifest.network.allowedOrigins.includes(new URL(media[0].url).origin));
        }
        if (example.name === "hello-nuvio") {
            const reopen = open(bundle, manifest, storage, []);
            await reopen("activate", "", { metadata: manifest, capabilities: {} });
            assert.equal((await reopen("render", "home")).children[1].text, "Count: 1");
        }
    });
}

test("private lineup filters, pages, guide, favorites and playback queue", async () => {
    const bundle = await readFile(new URL("iptv/main.js", directory), "utf8");
    const library = Array.from({length: 20}, (_, i) => ({
        id: "ch" + i, title: "News " + i, group: i % 2 ? "Odd" : "Even",
        programs: [{ title: "Current news", start: 1, end: 4102444800 }]
    }));
    const media = [], catalogs = [];
    const dispatch = open(bundle, {}, new Map(), media, catalogs, library);
    const render = async () => JSON.stringify(await dispatch("render", "home"));
    await dispatch("activate", "", { metadata: {}, capabilities: {} });
    assert.match(await render(), /Current news/);
    await dispatch("event", "groups");
    assert.match(await render(), /Odd/);
    await dispatch("event", "group-1");
    assert.match(await render(), /10 channels/);
    await dispatch("event", "next");
    assert.match(await render(), /News 17/);
    await dispatch("event", "star-0");
    assert.equal(catalogs.at(-1)[0].title, "News 17");
    await dispatch("event", "favorites");
    assert.match(await render(), /1 channel"/);
    await dispatch("event", "play-0");
    assert.equal(media[0].id, "ch17");
    assert.deepEqual(media[0].query.ids, ["ch17"]);
    await dispatch("event", "recent");
    assert.match(await render(), /News 17/);
    assert.match(await render(), /1 channel"/);
    await dispatch("event", "guide");
    assert.match(await render(), /Full guide/);
    await dispatch("event", "clear-recent");
    await dispatch("event", "recent");
    assert.match(await render(), /No matching channels/);
    await dispatch("event", "reset");
    await dispatch("event", "search", "News 12");
    assert.match(await render(), /News 12/);
});
