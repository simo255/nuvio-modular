
const samplePlaylist = "#EXTM3U\n" +
    '#EXTINF:-1 tvg-id="demo-av",Apple Bip Bop test channel\n' +
    "https://devstreaming-cdn.apple.com/videos/streaming/examples/bipbop_16x9/bipbop_16x9_variant.m3u8\n" +
    '#EXTINF:-1 tvg-id="demo-audio",Apple AAC test channel\n' +
    "https://devstreaming-cdn.apple.com/videos/streaming/examples/bipbop_16x9/alternate_audio_aac/prog_index.m3u8";
const demo = samplePlaylist.split("#EXTINF:").slice(1).map(part => {
    const [header, url] = part.trim().split("\n");
    return { id: header.split('"')[1], title: header.split(",")[1], group: "Demo", url, programs: [] };
});
let favorites = [], search = "", group = "", status = "", offset = 0, groupOffset = 0;
let favoritesOnly = false, choosingGroup = false, imported = false, page, slots = [], displayed = [];
let recent = [], recentOnly = false, expandedGuide = true;
const screen = children => ({ type: "screen", children });
const text = text => ({ type: "text", text });
const button = (id, text) => ({ type: "button", id, text, action: { type: "event", target: id } });
const on = (id, fn) => nuvio.events.on(id, fn);
const filters = () => ({ group, text: search, ...(favoritesOnly ? { ids: favorites } : recentOnly ? { ids: recent } : {}) });

async function refresh() {
    if (imported) {
        page = await nuvio.library.list({ ...filters(), offset, groupOffset });
        if (offset && offset >= page.total) {
            offset = 0;
            page = await nuvio.library.list({ ...filters(), groupOffset });
        }
    } else {
        const items = demo.filter(item => (!favoritesOnly || favorites.includes(item.id)) &&
            item.title.toLowerCase().includes(search.toLowerCase()));
        page = { items, total: items.length, groups: [], groupCount: 0 };
    }
}

async function publish() {
    if (!imported) {
        await nuvio.catalog.publish(demo.map(item => ({
            screen: item.id, title: item.title, home: favorites.includes(item.id)
        })));
        return;
    }
    // Two bounded requests keep activation independent of the playlist size.
    const first = await nuvio.library.list();
    const stars = favorites.length ? await nuvio.library.list({ ids: favorites }) : { items: [] };
    const featured = [...stars.items, ...first.items];
    slots = [...new Map(featured.map(item => [item.id, item])).values()].slice(0, 13);
    await nuvio.catalog.publish(slots.map((item, i) => ({
        title: item.title, screen: "pick-" + i, home: favorites.includes(item.id)
    })));
}

nuvio.extension.onActivate(async () => {
    favorites = JSON.parse(await nuvio.storage.get("favorites") ?? "[]");
    recent = JSON.parse(await nuvio.storage.get("recent") ?? "[]");
    imported = (await nuvio.library.list()).size > 0;
    await refresh();
    await publish();
});
async function change(fn) {
    status = "";
    fn();
    offset = 0;
    await refresh();
}
on("search", value => change(() => { search = value.trim(); }));
on("favorites", () => change(() => { favoritesOnly = !favoritesOnly; recentOnly = false; }));
on("recent", () => change(() => { recentOnly = !recentOnly; favoritesOnly = false; }));
on("clear-recent", async () => {
    await nuvio.storage.set("recent", "[]");
    await change(() => { recent = []; recentOnly = false; });
});
on("guide", () => { expandedGuide = !expandedGuide; });
on("reset", () => change(() => { search = ""; group = ""; favoritesOnly = false; recentOnly = false; }));
on("groups", () => { choosingGroup = !choosingGroup; });
on("all", () => change(() => { group = ""; choosingGroup = false; }));
on("next", async () => { offset += 8; await refresh(); });
on("previous", async () => { offset = Math.max(0, offset - 8); await refresh(); });
on("more", async () => { groupOffset += 10; await refresh(); });
on("less", async () => { groupOffset = Math.max(0, groupOffset - 10); await refresh(); });
on("refresh", refresh);
for (let i = 0; i < 10; i++) {
    on("group-" + i, () => change(() => { group = page.groups[i]; choosingGroup = false; }));
}
async function toggle(item) {
    status = "";
    if (favorites.includes(item.id)) favorites = favorites.filter(id => id !== item.id);
    else if (favorites.length < 256) favorites.push(item.id);
    else { status = "Remove a favorite before adding another (256 maximum)."; return; }
    await nuvio.storage.set("favorites", JSON.stringify(favorites));
    await refresh();
    await publish();
}
for (let i = 0; i < 8; i++) {
    on("play-" + i, async () => {
        const item = displayed[i];
        if (item.url) await nuvio.player.play(item.url, item.title, "hls");
        else {
            await nuvio.library.play(item.id, filters());
            recent = [item.id, ...recent.filter(id => id !== item.id)].slice(0, 32);
            await nuvio.storage.set("recent", JSON.stringify(recent));
        }
    });
    on("star-" + i, () => toggle(displayed[i]));
}
function clock(seconds) {
    const date = new Date(seconds * 1000);
    return [date.getHours(), date.getMinutes()].map(n => String(n).padStart(2, "0")).join(":");
}
function channelNodes(item, index) {
    const now = Date.now() / 1000;
    const programs = item.programs.filter(p => p.end > now);
    const lines = programs.slice(0, expandedGuide ? 4 : 1).map(p => (p.start <= now ? "Now · " : "") +
        clock(p.start) + "–" + clock(p.end) + "  " + p.title);
    return [
        { type: "heading", text: item.title + " · " + item.group },
        ...(lines.length ? lines.map(text) : [text("No current guide information")]),
        { type: "row", children: [
            button("play-" + index, "Play"),
            button("star-" + index, favorites.includes(item.id) ? "Remove favorite" : "Add favorite")
        ] }
    ];
}
function detail(item) {
    displayed = item ? [item] : [];
    return screen(item ? [...channelNodes(item, 0), ...(status ? [text(status)] : [])] :
        [text("This channel is unavailable. Open Live TV to refresh.")]);
}
for (const item of demo) nuvio.ui.registerScreen(item.id, () => detail(imported ? null : item));
for (let i = 0; i < 13; i++) {
    let selected;
    nuvio.ui.registerScreen("pick-" + i, () => detail(selected ??= slots[i]));
}
nuvio.ui.registerScreen("home", () => {
    if (choosingGroup) return screen([
        { type: "heading", text: "Channel groups" }, button("groups", "Return to channels"),
        button("all", "All groups"),
        ...page.groups.map((name, i) => button("group-" + i, name)),
        ...(groupOffset ? [button("less", "Previous groups")] : []),
        ...(groupOffset + 10 < page.groupCount ? [button("more", "Next groups")] : [])
    ]);
    displayed = page.items;
    return screen([
        { type: "heading", text: (imported ? group || "All groups" : "Demo channels") + " · " +
            page.total + (page.total === 1 ? " channel" : " channels") },
        ...(!imported ? [text("Open Sources above to add M3U or Xtream. On older builds use the development import.")] : []),
        { type: "row", children: [
            ...(imported ? [button("groups", "Groups")] : []),
            button("favorites", favoritesOnly ? "Show all" : "Favorites"),
            ...(imported ? [button("recent", recentOnly ? "All channels" : "Recently opened"),
                button("guide", expandedGuide ? "Compact guide" : "Full guide")] : []),
            button("reset", "Clear filters"), button("refresh", "Refresh guide")
        ] },
        ...(recentOnly ? [button("clear-recent", "Clear recently opened channels")] : []),
        ...(status ? [text(status)] : []),
        ...(page.total > 8 ? [{ type: "row", children: [
            ...(offset ? [button("previous", "Previous page")] : []),
            text("Page " + (offset / 8 + 1) + " / " + Math.ceil(page.total / 8)),
            ...(offset + 8 < page.total ? [button("next", "Next page")] : [])
        ] }] : []),
        ...(displayed.length ? displayed.flatMap(channelNodes) : [text("No matching channels.")]),
        { type: "input", id: "search", text: "Search channels", value: search, action: { type: "event", target: "search" } }
    ]);
});
