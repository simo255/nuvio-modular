
const pageSize = 6;
let country = "CA";
let holidays = [];
let page = 0;
let status = "";

async function refresh() {
    try {
        const response = await nuvio.http.get("https://date.nager.at/api/v3/NextPublicHolidays/" + country);
        if (response.status !== 200) throw new Error("HTTP " + response.status);
        holidays = JSON.parse(response.text).slice(0, 42)
            .filter(item => /^\d{4}-\d{2}-\d{2}$/.test(item.date) && typeof item.localName === "string")
            .map(({ date, localName }) => ({ date, localName: localName.replace(/[\u0000-\u001f\u007f]/g, " ").trim().slice(0, 92) }))
            .sort((left, right) => left.date.localeCompare(right.date));
        await nuvio.storage.set("cache-" + country, JSON.stringify(holidays));
        status = "";
    } catch {
        holidays = JSON.parse(await nuvio.storage.get("cache-" + country) ?? "[]");
        status = holidays.length ? "Showing cached holidays." : "Holidays could not be loaded.";
    }
    page = 0;
}
nuvio.extension.onActivate(async () => {
    country = await nuvio.settings.get("country") ?? "CA";
    holidays = JSON.parse(await nuvio.storage.get("cache-" + country) ?? "[]");
});
nuvio.events.on("country", async value => {
    const candidate = value.trim().toUpperCase();
    if (!/^[A-Z]{2}$/.test(candidate)) {
        status = "Enter a two-letter country code.";
        return;
    }
    country = candidate;
    await nuvio.settings.set("country", country);
    await refresh();
});
nuvio.events.on("refresh", refresh);
nuvio.events.on("next", () => { if ((page + 1) * pageSize < holidays.length) page++; });
nuvio.events.on("previous", () => { if (page > 0) page--; });
const calendarButton = (id, text) => ({ type: "button", id, text, action: { type: "event", target: id } });
nuvio.ui.registerScreen("home", () => ({
    type: "screen", children: [
        { type: "heading", text: "Public holidays · " + country },
        { type: "input", id: "country", text: "Country code", value: country, action: { type: "event", target: "country" } },
        calendarButton("refresh", "Refresh from Nager.Date"),
        ...(status ? [{ type: "text", text: status }] : []),
        ...holidays.slice(page * pageSize, (page + 1) * pageSize)
            .map(item => ({ type: "text", text: item.date + " · " + item.localName })),
        ...(page > 0 ? [calendarButton("previous", "Previous page")] : []),
        ...((page + 1) * pageSize < holidays.length ? [calendarButton("next", "Next page")] : [])
    ]
}));
