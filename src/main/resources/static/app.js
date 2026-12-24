const problems = {
    NO_KEY: "Enter your Garmin API key to see your activities.",
    KEY_REJECTED: "This key did not work. Check that you copied all of it, or create a new one.",
    RATE_LIMITED: "Garmin received too many requests. Wait a few minutes, then sync again.",
    UNAVAILABLE: "Garmin did not send usable data. Try again later."
};

const FIRST_ROWS = 25;
const singular = { days: "day", runs: "run", activities: "activity" };
const names = { ALPINE: "Alpine", BACKCOUNTRY: "Backcountry", CYCLING: "Cycling", OTHER: "Other" };
const everyDay = "Every alpine day counts. A backcountry day needs at least 100 m of climbing or height difference.";
const sports = {
    SKIING: { days: "ski days", all: "All seasons", categories: ["ALPINE", "BACKCOUNTRY"], rule: everyDay },
    CYCLING: { days: "bike days", all: "All years", categories: ["CYCLING"], rule: "A bike day needs at least 5 km." },
    ALL: {
        days: "active days", all: "All years", categories: ["ALPINE", "BACKCOUNTRY", "CYCLING", "OTHER"],
        rule: `${everyDay} A bike day needs at least 5 km.`
    }
};
const steps = { DAY: "Day", WEEK: "Week", MONTH: "Month" };

const byId = id => document.getElementById(id);
const message = byId("message");
const table = byId("activities");
const address = new URLSearchParams(location.search);
const filters = {
    sport: sports[address.get("sport")] ? address.get("sport") : "SKIING",
    period: /^\d{4}$/.test(address.get("period")) ? address.get("period") : address.get("period") === "all" ? "" : null,
    category: "", search: "", countedOnly: false, sort: "DATE", descending: true
};
const view = { measure: "distance", step: "" }; // an empty step lets Java choose
let dashboard = null;
let timeline = null;
let lastRequest = 0;

function showStatus({ state, firstName, total, lastSyncedAt }) {
    const needsKey = state === "NO_KEY" || state === "KEY_REJECTED";
    byId("title").textContent = firstName ? `${firstName}’s dashboard` : "Kinora";
    document.title = firstName ? `${firstName}’s dashboard – Kinora` : "Kinora";
    byId("key-form").hidden = !needsKey;
    byId("change-key").hidden = needsKey;
    byId("sync").hidden = needsKey;
    byId("top").hidden = total === 0;
    byId("content").hidden = total === 0;
    const time = lastSyncedAt && new Date(lastSyncedAt).toLocaleString("en-GB", { dateStyle: "medium", timeStyle: "short" });
    message.textContent = problems[state] ?? (time ? `Last sync: ${time}` : "Click Sync to get all your activities.");
}

function toGroup({ category, figures }) {
    const box = element("div", "group");
    if (filters.sport === "SKIING") {
        const title = element("h2");
        title.append(element("span", `swatch ${category}`), names[category]);
        box.append(title);
    }
    const list = element("dl", "figures");
    list.append(...figures.map(({ label, value, unit }) => figure(value === 1 ? singular[label] ?? label : label, units[unit](value))));
    box.append(list);
    return box;
}

function toTrophy({ title, value, unit, activityId, activityName, day }) {
    const item = element("li");
    const link = element("a");
    link.href = activityUrl(activityId);
    link.append(element("span", "", title), element("strong", "", units[unit](value)),
        element("span", "where", `${activityName ?? "Activity"}, ${format.date(day)}`));
    item.append(link);
    return item;
}

function showDashboard() {
    const sport = sports[filters.sport];
    const { days, activitiesNotCounted, groups, trophies, timePerType } = dashboard;
    byId("days").textContent = format.count(days);
    byId("days-label").textContent = days === 1 ? sport.days.slice(0, -1) : sport.days;
    byId("groups").replaceChildren(...groups.map(toGroup));
    byId("rule").textContent = activitiesNotCounted === 0 ? ""
        : `Not counted: ${activitiesNotCounted} short ${activitiesNotCounted === 1 ? "activity" : "activities"}. ${sport.rule}`;
    byId("trophies-band").hidden = trophies.length === 0;
    byId("trophies").replaceChildren(...trophies.map(toTrophy));
    byId("types-card").hidden = filters.sport !== "ALL";
    if (filters.sport === "ALL") drawTypes(timePerType);
}

function showTimeline() {
    byId("chart-title").textContent = `${measures[view.measure].text} per ${steps[timeline.step].toLowerCase()}`;
    menus.measure.set(Object.entries(measures).map(([value, { text }]) => ({ value, text })), view.measure);
    menus.step.set(Object.entries(steps).map(([value, text]) => ({ value, text })), timeline.step);
    drawTimeline(timeline, view.measure);
}

/** Shows the chosen tab and its filter buttons. The address keeps the choice for the back button. */
function showSport() {
    document.body.dataset.sport = filters.sport;
    for (const button of byId("sports").children) button.setAttribute("aria-pressed", button.dataset.sport === filters.sport);
    const { categories } = sports[filters.sport];
    byId("category").hidden = categories.length < 2;
    menus.category.set([{ value: "", text: "All types" }, ...categories.map(value => ({ value, text: names[value] }))], filters.category);
    menus.counted.set([{ value: "", text: "All activities" }, { value: "yes", text: "Only real days" }], filters.countedOnly ? "yes" : "");
    byId("legend").hidden = filters.sport !== "ALL"; // the skiing totals already show the colours
    byId("legend").replaceChildren(...categories.map(category => {
        const item = element("span");
        item.append(element("span", `swatch ${category}`), names[category]);
        return item;
    }));
    history.replaceState(null, "", `?${new URLSearchParams({ sport: filters.sport, period: filters.period || "all" })}`);
}

const isCurrent = (sport, period) => sport === filters.sport && period === filters.period;

async function loadDashboard() {
    const { sport, period } = filters;
    const result = await getJson(`/api/dashboard?${new URLSearchParams({ sport, period })}`);
    if (!isCurrent(sport, period)) return; // another tab is already loading
    dashboard = result;
    menus.period.set([{ value: "", text: sports[sport].all },
        ...dashboard.periods.map(({ startYear, label, days }) => ({ value: String(startYear), text: label, hint: dayCount(days) }))], period);
    showDashboard();
}

async function loadTimeline() {
    const { sport, period } = filters;
    const { step } = view;
    const result = await getJson(`/api/timeline?${new URLSearchParams({ sport, period, step })}`);
    if (!isCurrent(sport, period) || step !== view.step) return;
    timeline = result;
    showTimeline();
}

/** Without a choice, the page starts with the newest season or year. */
async function chooseNewestPeriod() {
    const { sport } = filters;
    const { periods } = await getJson(`/api/dashboard?${new URLSearchParams({ sport })}`);
    if (sport === filters.sport && filters.period === null) filters.period = String(periods[0]?.startYear ?? "");
}

function toCells(activity) {
    const name = element("span");
    const link = element("a", "", activity.name ?? "Activity");
    link.href = activityUrl(activity.id);
    name.append(link);
    if (!activity.counted) name.append(element("span", "tag", "not a day"));
    const type = element("span");
    type.append(element("span", `swatch ${activity.category}`), format.type(activity.type));
    return [
        format.date(activity.startedLocal),
        name,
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
        const shown = rows.slice(0, count);
        fillTable(table, shown.map(toCells), 3);
        shown.forEach((activity, index) => table.tBodies[0].rows[index].classList.toggle("skipped", !activity.counted));
        byId("show-all").hidden = rows.length <= count;
    };
    showRows(FIRST_ROWS);
    byId("show-all").textContent = `Show all ${rows.length}`;
    byId("show-all").onclick = () => showRows(rows.length);
    byId("count").textContent = `${rows.length} found`;
    byId("empty").hidden = rows.length > 0;
}

async function loadAll() {
    if (filters.period === null) await chooseNewestPeriod();
    showSport();
    await Promise.all([loadDashboard(), loadTimeline(), loadActivities()]);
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

const menus = {
    period: dropdown(byId("period"), "Period", value => {
        filters.period = value;
        view.step = "";
        refresh(loadAll);
    }),
    measure: dropdown(byId("measure"), "Show", value => {
        view.measure = value;
        showTimeline();
    }),
    step: dropdown(byId("step"), "Per", value => {
        view.step = value;
        refresh(loadTimeline);
    }),
    category: dropdown(byId("category"), "Type", value => {
        filters.category = value;
        refresh(loadActivities);
    }),
    counted: dropdown(byId("counted"), "Days", value => {
        filters.countedOnly = value === "yes";
        refresh(loadActivities);
    })
};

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
    byId("key-form").hidden = false;
    byId("key").focus();
});

byId("sports").addEventListener("click", event => {
    const button = event.target.closest("button");
    if (!button || button.dataset.sport === filters.sport) return;
    Object.assign(filters, { sport: button.dataset.sport, period: null, category: "" });
    view.step = "";
    refresh(loadAll);
});

byId("search").addEventListener("input", event => {
    filters.search = event.target.value;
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
