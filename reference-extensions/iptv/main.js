
const samplePlaylist = "#EXTM3U\n" +
    '#EXTINF:-1 tvg-id="demo-av",Apple Bip Bop test channel\n' +
    "https://devstreaming-cdn.apple.com/videos/streaming/examples/bipbop_16x9/bipbop_16x9_variant.m3u8\n" +
    '#EXTINF:-1 tvg-id="demo-audio",Apple AAC test channel\n' +
    "https://devstreaming-cdn.apple.com/videos/streaming/examples/bipbop_16x9/alternate_audio_aac/prog_index.m3u8";
const sampleGuide = '<tv><programme channel="demo-av" start="20261211000000 +0000">' +
    '<title>Adaptive video stream test</title></programme>' +
    '<programme channel="demo-audio" start="20261211000000 +0000">' +
    '<title>AAC rendition test</title></programme></tv>';

function parseM3u(text) {
    const channels = [];
    let meta = null;
    for (const rawLine of text.split(/\r?\n/)) {
        const line = rawLine.trim();
        if (line.startsWith("#EXTINF:")) {
            const code = line.match(/tvg-id="([a-z0-9-]{1,24})"/i)?.[1];
            const label = line.slice(line.indexOf(",") + 1).trim().slice(0, 80);
            meta = code && label ? { code, label } : null;
        } else if (!line.startsWith("#") && line) {
            if (meta && /^https:\/\/[^\s]+$/.test(line) && !channels.some(item => item.code === meta.code)) {
                channels.push({ ...meta, url: line });
            }
            meta = null;
        }
    }
    return channels.slice(0, 20);
}

// This fixture uses a bounded XMLTV subset. It has no DTD or external entities.
function parseGuide(text) {
    const entries = new Map();
    for (const match of text.matchAll(/<programme channel="([a-z0-9-]+)" start="([^"]+)"><title>([^<]+)<\/title><\/programme>/g)) {
        const [, code, start, title] = match;
        entries.set(code, { title, date: start.slice(0, 8) });
    }
    return entries;
}
const channels = parseM3u(samplePlaylist);
const guide = parseGuide(sampleGuide);
let favorites = [];
let search = "";
let favoritesOnly = false;
async function publishLineup() {
    await nuvio.catalog.publish(channels.map(channel => ({
        title: channel.label, screen: channel.code, home: favorites.includes(channel.code)
    })));
}
nuvio.extension.onActivate(async () => {
    favorites = JSON.parse(await nuvio.storage.get("favorites") ?? "[]");
    await publishLineup();
});
nuvio.events.on("search", value => { search = value.trim(); });
nuvio.events.on("favorites", value => { favoritesOnly = value === "true"; });
for (const channel of channels) {
    nuvio.ui.registerScreen(channel.code, () => ({ type: "screen", children: channelNodes(channel) }));
    nuvio.events.on("play-" + channel.code, async () => {
        await nuvio.player.play(channel.url, channel.label, "hls");
    });
    nuvio.events.on("star-" + channel.code, async () => {
        favorites = favorites.includes(channel.code)
            ? favorites.filter(code => code !== channel.code)
            : [...favorites, channel.code];
        await nuvio.storage.set("favorites", JSON.stringify(favorites));
        await publishLineup();
    });
}
function channelNodes(channel) {
    const programme = guide.get(channel.code);
    return [
        { type: "heading", text: channel.label },
        { type: "text", text: programme ? programme.title + " · " + programme.date : "No guide information" },
        { type: "button", id: "play-" + channel.code, text: "Play " + channel.label, action: { type: "event", target: "play-" + channel.code } },
        { type: "button", id: "star-" + channel.code, text: favorites.includes(channel.code) ? "Remove favorite" : "Add favorite",
            action: { type: "event", target: "star-" + channel.code } }
    ];
}
nuvio.ui.registerScreen("home", () => {
    const visible = channels.filter(channel =>
        channel.label.toLowerCase().includes(search.toLowerCase()) && (!favoritesOnly || favorites.includes(channel.code)));
    return { type: "screen", children: [
        { type: "heading", text: "Public IPTV test lineup" },
        { type: "toggle", id: "favorites", text: "Favorites only", value: String(favoritesOnly),
            action: { type: "event", target: "favorites" } },
        ...(visible.length ? visible.flatMap(channelNodes) : [{ type: "empty", text: "No matching channels." }]),
        { type: "input", id: "search", text: "Search channels", value: search, action: { type: "event", target: "search" } }
    ] };
});
