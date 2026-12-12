
const streamRoot = "https://devstreaming-cdn.apple.com/videos/streaming/examples/bipbop_16x9/";
const streams = [
    { id: "auto", title: "Adaptive test stream", score: 1080, path: "bipbop_16x9_variant.m3u8" },
    { id: "audio", title: "AAC audio rendition", score: 0, path: "alternate_audio_aac/prog_index.m3u8" }
];
let lowBandwidth = false;
nuvio.extension.onActivate(async () => {
    lowBandwidth = await nuvio.settings.get("low-bandwidth") === "true";
});
nuvio.events.on("bandwidth", async value => {
    lowBandwidth = value === "true";
    await nuvio.settings.set("low-bandwidth", value);
});
for (const stream of streams) {
    nuvio.events.on(stream.id, async () => {
        await nuvio.player.play(streamRoot + stream.path, stream.title, "hls");
    });
}
nuvio.ui.registerScreen("home", () => ({
    type: "screen", children: [
        { type: "heading", text: "Stream Manager" },
        { type: "toggle", id: "bandwidth", text: "Prefer low bandwidth", value: String(lowBandwidth),
            action: { type: "event", target: "bandwidth" } },
        ...streams.slice().sort((left, right) => lowBandwidth ? left.score - right.score : right.score - left.score)
            .map(stream => ({ type: "card", id: stream.id, text: stream.title, action: { type: "event", target: stream.id } }))
    ]
}));
