const problems = {
    NO_KEY: "Enter your Garmin API key to see your activities.",
    KEY_REJECTED: "This key did not work. Check that you copied all of it, or create a new one.",
    RATE_LIMITED: "Garmin received too many requests. Wait a few minutes, then sync again.",
    UNAVAILABLE: "Garmin did not send usable data. Try again later."
};
const FIRST_ROWS = 25;

const byId = id => document.getElementById(id);
const message = byId("message");
const table = byId("activities");
const filters = { season: "", category: "", search: "", sort: "DATE", descending: true };
let dashboard = null;
let lastRequest = 0;

function showStatus({ state, total, lastSyncedAt }) {
    const needsKey = state === "NO_KEY" || state === "KEY_REJECTED";
    byId("key-card").hidden = !needsKey;
    byId("change-key").hidden = needsKey;
    byId("sync").hidden = needsKey;
    byId("content").hidden = total === 0;
    const time = lastSyncedAt && new Date(lastSyncedAt).toLocaleString("en-GB", { dateStyle: "medium", timeStyle: "short" });
    message.textContent = problems[state]
        ?? (time ? `${total} activities. Last sync: ${time}.` : "Click Sync to get all your activities.");
}

function showDashboard() {
    const { skiDays, alpine, backcountry, weeks, timePerType } = dashboard;
    byId("ski-days").textContent = format.count(skiDays);
    byId("alpine-days").textContent = format.count(alpine.days);
    byId("alpine-runs").textContent = format.count(alpine.runs);
    byId("alpine-distance").textContent = format.km(alpine.distanceMeters);
    byId("backcountry-days").textContent = format.count(backcountry.days);
    byId("backcountry-ascent").textContent = format.meters(backcountry.ascentMeters);
    byId("backcountry-distance").textContent = format.km(backcountry.distanceMeters);
    drawWeeks(weeks);
    drawTypes(timePerType);
}

async function loadDashboard() {
    dashboard = await getJson(`/api/dashboard?season=${filters.season}`);
    byId("season").replaceChildren(new Option("All seasons", ""),
        ...dashboard.seasons.map(({ startYear, label }) => new Option(label, startYear)));
    byId("season").value = filters.season;
    showDashboard();
}

function toCells(activity) {
    const link = element("a", "", activity.name ?? "Activity");
    link.href = `activity.html?id=${encodeURIComponent(activity.id)}`;
    const type = element("span");
    type.append(element("span", `swatch ${activity.category}`), format.type(activity.type));
    return [
        format.date(activity.startedLocal),
        link,
        type,
        show(activity.distanceMeters, format.km),
        show(activity.durationSeconds, format.time),
        show(activity.ascentMeters, format.meters),
        show(activity.descentMeters, format.meters),
        show(activity.runs, format.count),
        show(activity.averageHeartRate, format.heartRate)
    ];
}

async function loadActivities() {
    const request = ++lastRequest;
    const rows = await getJson(`/api/activities?${new URLSearchParams(filters)}`);
    if (request !== lastRequest) return; // a newer filter is already loading
    const showRows = count => {
        fillTable(table, rows.slice(0, count).map(toCells), 3);
        byId("show-all").hidden = rows.length <= count;
    };
    showRows(FIRST_ROWS);
    byId("show-all").textContent = `Show all ${rows.length}`;
    byId("show-all").onclick = () => showRows(rows.length);
    byId("count").textContent = `${rows.length} found`;
    byId("empty").hidden = rows.length > 0;
}

async function loadAll() {
    await Promise.all([loadDashboard(), loadActivities()]);
}

/** Runs an action and shows the text if it fails. */
async function attempt(action, failure) {
    try {
        await action();
    } catch (error) {
        console.error(error);
        message.textContent = failure;
    }
}

async function sendToGarmin(button, waiting, url, method, body) {
    button.disabled = true;
    message.textContent = waiting;
    await attempt(async () => {
        const status = await getJson(url, { method, headers: { "Content-Type": "application/json" }, body: JSON.stringify(body) });
        showStatus(status);
        await loadAll();
    }, "This did not work. Try again.");
    button.disabled = false;
}

const refresh = action => attempt(action, "The app could not load your activities.");

byId("sync").addEventListener("click", event =>
    sendToGarmin(event.currentTarget, "Getting your activities from Garmin…", "/api/garmin/sync", "POST", {}));

byId("key-form").addEventListener("submit", async event => {
    event.preventDefault();
    const key = byId("key").value;
    byId("key").value = "";
    await sendToGarmin(byId("save"), "Checking the key and getting your activities…", "/api/garmin/key", "PUT", { key });
});

byId("change-key").addEventListener("click", () => {
    byId("change-key").hidden = true;
    byId("key-card").hidden = false;
    byId("key").focus();
});

byId("season").addEventListener("change", event => {
    filters.season = event.target.value;
    refresh(loadAll);
});

byId("search").addEventListener("input", event => {
    filters.search = event.target.value;
    refresh(loadActivities);
});

byId("categories").addEventListener("click", event => {
    const chosen = event.target.closest("button");
    if (!chosen) return;
    filters.category = chosen.dataset.category;
    for (const button of byId("categories").children) button.setAttribute("aria-pressed", button === chosen);
    refresh(loadActivities);
});

table.tHead.addEventListener("click", event => {
    const button = event.target.closest("button");
    if (!button) return;
    const sort = button.dataset.sort;
    const startsWithText = sort === "NAME" || sort === "TYPE";
    filters.descending = filters.sort === sort ? !filters.descending : !startsWithText;
    filters.sort = sort;
    for (const cell of table.tHead.rows[0].cells) cell.removeAttribute("aria-sort");
    button.parentElement.setAttribute("aria-sort", filters.descending ? "descending" : "ascending");
    refresh(loadActivities);
});

// The whole row opens the activity. The link stays for the keyboard and for new tabs.
table.tBodies[0].addEventListener("click", event => {
    if (!event.target.closest("a")) event.target.closest("tr").querySelector("a").click();
});

matchMedia("(prefers-color-scheme: dark)").addEventListener("change", () => dashboard && showDashboard());

refresh(async () => {
    const status = await getJson("/api/garmin/status");
    showStatus(status);
    if (status.total > 0) await loadAll();
});
