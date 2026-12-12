type NuvioEventId = string;

type NuvioAction =
    | { type: "event"; target: NuvioEventId }
    | { type: "navigate"; target: string };

type NuvioNode =
    | { type: "row" | "column" | "list" | "grid"; id?: string; children: NuvioNode[] }
    | { type: "heading" | "text" | "empty" | "error"; id?: string; text: string }
    | { type: "loading"; id?: string; text?: string }
    | { type: "button" | "card" | "input" | "toggle"; id: string; text: string; action: NuvioAction; value?: string };

type NuvioScreen = { type: "screen"; children: NuvioNode[] };
type NuvioAwaitable<T> = T | Promise<T>;
type LibraryQuery = { group?: string; text?: string; ids?: string[]; offset?: number; groupOffset?: number };
type LibraryItem = {
    id: string; title: string; group: string;
    programs: { title: string; start: number; end: number }[];
};

declare const nuvio: {
    readonly extension: {
        metadata(): Readonly<{ id: string; version: string; name: string; apiVersion: string }> | null;
        onActivate(handler: () => NuvioAwaitable<void>): void;
    };
    readonly capabilities: { list(): Readonly<Record<string, string>> };
    readonly ui: { registerScreen(id: string, render: () => NuvioAwaitable<NuvioScreen>): void };
    readonly state: { get<T = unknown>(key: string): T | undefined; set(key: string, value: unknown): void };
    readonly events: { on(id: NuvioEventId, handler: (value: string | null) => NuvioAwaitable<void>): void };
    readonly navigation: { go(screen: string): void };
    readonly storage: {
        get(key: string): Promise<string | null>;
        set(key: string, value: string): Promise<string>;
        remove(key: string): Promise<null>;
    };
    readonly settings: { get(key: string): Promise<string | null>; set(key: string, value: string): Promise<string> };
    readonly http: { get(url: string): Promise<{ status: number; text: string }> };
    readonly catalog: { publish(items: { title: string; screen: string; home?: boolean }[]): Promise<null> };
    readonly library: {
        list(query?: LibraryQuery): Promise<{
            size: number; total: number; groupCount: number; groups: string[]; items: LibraryItem[];
        }>;
        play(id: string, query?: LibraryQuery): Promise<null>;
    };
    readonly player: { play(url: string, title: string, format?: "hls" | "progressive"): Promise<null> };
    readonly notifications: { show(text: string): Promise<null> };
    readonly logger: { log(text: string): Promise<null> };
};
