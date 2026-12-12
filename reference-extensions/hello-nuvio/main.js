
nuvio.extension.onActivate(async () => {
    nuvio.state.set("count", Number(await nuvio.storage.get("count") ?? "0"));
});
nuvio.events.on("increment", async () => {
    const count = nuvio.state.get("count") + 1;
    await nuvio.storage.set("count", String(count));
    nuvio.state.set("count", count);
});
nuvio.events.on("reset", async () => {
    await nuvio.storage.remove("count");
    nuvio.state.set("count", 0);
});
nuvio.ui.registerScreen("home", () => ({
    type: "screen", children: [
        { type: "heading", text: "Hello Nuvio" },
        { type: "text", text: "Count: " + nuvio.state.get("count") },
        { type: "button", id: "add", text: "Add one", action: { type: "event", target: "increment" } },
        { type: "button", id: "reset", text: "Reset", action: { type: "event", target: "reset" } },
        { type: "button", id: "about", text: "About this extension", action: { type: "navigate", target: "about" } }
    ]
}));
nuvio.ui.registerScreen("about", () => ({
    type: "screen", children: [
        { type: "heading", text: "About Hello Nuvio" },
        { type: "text", text: "SDK " + nuvio.extension.metadata().apiVersion },
        { type: "text", text: "Capabilities: " + Object.keys(nuvio.capabilities.list()).join(", ") }
    ]
}));
