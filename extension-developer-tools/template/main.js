/// <reference path="./extension-sdk/index.d.ts" />

nuvio.ui.registerScreen("home", () => ({
    type: "screen",
    children: [{ type: "heading", text: "Your extension" }]
}));
