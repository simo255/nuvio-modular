
let label = "Weekend viewing";
let compact = false;
nuvio.extension.onActivate(async () => {
    label = await nuvio.settings.get("label") ?? label;
    compact = await nuvio.settings.get("compact") === "true";
});
nuvio.events.on("label", async value => {
    label = value.trim().slice(0, 40) || "Weekend viewing";
    await nuvio.settings.set("label", label);
});
nuvio.events.on("compact", async value => {
    compact = value === "true";
    await nuvio.settings.set("compact", value);
});
nuvio.ui.registerScreen("home", () => ({
    type: "screen", children: [
        { type: "heading", text: label },
        { type: "input", id: "label", text: "Shelf title", value: label, action: { type: "event", target: "label" } },
        { type: "toggle", id: "compact", text: "Compact layout", value: String(compact),
            action: { type: "event", target: "compact" } },
        { type: compact ? "row" : "column", children: [
            { type: "text", text: "Documentaries" },
            { type: "text", text: "Public-domain films" },
            { type: "text", text: "Music performances" }
        ] }
    ]
}));
