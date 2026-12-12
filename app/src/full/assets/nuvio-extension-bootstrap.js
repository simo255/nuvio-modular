(function () {
    "use strict";
    const encode = JSON.stringify.bind(JSON);
    const screens = new Map();
    const handlers = new Map();
    const memory = new Map();
    const lifecycle = new Map();
    const pending = new Map();
    const queue = [];
    let sequence = 0;
    let active = null;
    let metadata = null;
    let capabilities = {};
    let navigation = null;

    function rpc(method, argument = null) {
        if (!active || pending.size >= 8) return Promise.reject(new Error("REQUEST_LIMIT"));
        return new Promise((resolve, reject) => {
            const id = ++sequence;
            pending.set(id, { resolve, reject });
            queue.push(encode({ state: "request", sequence: id, method, argument }));
        });
    }

    function register(map, id, handler) {
        if (typeof id !== "string" || typeof handler !== "function" || map.has(id) || map.size >= 160) {
            throw new Error("INVALID_HANDLER");
        }
        map.set(id, handler);
    }

    const api = {
        extension: { metadata: () => metadata, onActivate: handler => register(lifecycle, "activate", handler) },
        capabilities: { list: () => capabilities },
        ui: { registerScreen: (id, renderer) => register(screens, id, renderer) },
        state: { get: key => memory.get(key), set: (key, value) => {
            if (!memory.has(key) && memory.size >= 128) throw new Error("STATE_LIMIT");
            memory.set(key, value);
        } },
        events: { on: (id, handler) => register(handlers, id, handler) },
        navigation: { go: screen => { navigation = screen; } },
        storage: {
            get: key => rpc("storage.get", { key }),
            set: (key, value) => rpc("storage.set", { key, value }),
            remove: key => rpc("storage.remove", { key })
        },
        settings: {
            get: key => rpc("storage.get", { key: "setting." + key }),
            set: (key, value) => rpc("storage.set", { key: "setting." + key, value })
        },
        http: { get: url => rpc("http.get", { url }) },
        catalog: { publish: items => rpc("catalog.publish", { items }) },
        library: {
            list: (query = {}) => rpc("library.list", { query }),
            play: (id, query = {}) => rpc("library.play", { id, query })
        },
        player: { play: (url, title, format = "progressive") => rpc("player.play", { url, title, format }) },
        notifications: { show: text => rpc("notifications.show", { text }) },
        logger: { log: text => rpc("logger.log", { text }) }
    };
    for (const item of Object.values(api)) Object.freeze(item);
    Object.defineProperty(globalThis, "nuvio", { value: Object.freeze(api) });

    function start(kind, id, argument) {
        if (active) throw new Error("RUNTIME_BUSY");
        const result = { reply: null };
        active = result;
        navigation = null;
        Promise.resolve().then(async () => {
            if (kind === "activate") {
                metadata = Object.freeze(argument.metadata);
                capabilities = Object.freeze(argument.capabilities);
                await lifecycle.get("activate")?.();
                return null;
            }
            if (kind === "render") {
                if (!screens.has(id)) throw new Error("SCREEN_NOT_REGISTERED");
                return await screens.get(id)();
            }
            if (kind === "event") {
                if (!handlers.has(id)) throw new Error("EVENT_NOT_REGISTERED");
                await handlers.get(id)(argument);
                return { navigate: navigation };
            }
            throw new Error("INVALID_DISPATCH");
        }).then(
            value => { result.reply = encode({ state: "done", result: value }); },
            () => { result.reply = encode({ state: "error" }); }
        ).catch(() => { result.reply = encode({ state: "error" }); });
        return "";
    }

    function poll() {
        if (queue.length) return queue.shift();
        if (!active?.reply || pending.size) return '{"state":"pending"}';
        const reply = active.reply;
        active = null;
        return reply;
    }

    function respond(id, ok, value) {
        const request = pending.get(id);
        if (!request) throw new Error("INVALID_RESPONSE");
        pending.delete(id);
        if (ok) request.resolve(value);
        else request.reject(new Error(value));
        return "";
    }

    Object.defineProperty(globalThis, "__nuvioHost", {
        value: Object.freeze({ start, poll, respond })
    });
})();
"";
