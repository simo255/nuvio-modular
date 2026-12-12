
const recording = "https://upload.wikimedia.org/wikipedia/commons/a/a7/Bach_Cello_Suite_1_Prelude_%28BWV_1007%29_Played_by_Chris.ogg";
const title = "Cello Suite No. 1 · Prelude";
let favorite = false;
nuvio.extension.onActivate(async () => { favorite = await nuvio.storage.get("favorite") === "true"; });
nuvio.events.on("favorite", async value => {
    favorite = value === "true";
    await nuvio.storage.set("favorite", value);
});
nuvio.events.on("play", async () => { await nuvio.player.play(recording, title); });
nuvio.ui.registerScreen("home", () => ({
    type: "screen", children: [
        { type: "heading", text: title },
        { type: "text", text: "Johann Sebastian Bach · BWV 1007" },
        { type: "text", text: "Recording by Fopseh · CC0 · 2 min 35 s" },
        { type: "button", id: "play", text: "Play recording", action: { type: "event", target: "play" } },
        { type: "toggle", id: "favorite", text: "Favorite recording", value: String(favorite), action: { type: "event", target: "favorite" } }
    ]
}));
