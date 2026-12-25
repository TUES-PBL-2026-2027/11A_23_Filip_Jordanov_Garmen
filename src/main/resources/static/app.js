const FIRST_ROWS = 25;
const singular = { days: "day", runs: "run", activities: "activity" };
const everyDay = "Every alpine day counts. A backcountry day needs at least 100 m of climbing or height difference.";
const sports = {
    SKIING: { days: "ski days", all: "All seasons", categories: ["ALPINE", "BACKCOUNTRY"], rule: everyDay },
    CYCLING: { days: "bike days", all: "All years", categories: ["CYCLING"], rule: "A bike day needs at least 5 km." },
    ALL: {
        days: "active days", all: "All years", categories: ["ALPINE", "BACKCOUNTRY", "CYCLING", "OTHER"],
        rule: `${everyDay} A bike day needs at least 5 km.`
    }
};
const kinds = { ALL: "All kinds", ALPINE: "Alpine", BACKCOUNTRY: "Backcountry", CYCLING: "Cycling", FOOT: "On foot", WATER: "Water", OTHER: "Other" };
const steps = { DAY: "Day", WEEK: "Week", MONTH: "Month" };

const message = byId("message");
const table = byId("activities");
const address = new URLSearchParams(location.search);
const filters = {
    sport: sports[address.get("sport")] ? address.get("sport") : "SKIING",
    period: /^\d{4}$/.test(address.get("period")) ? address.get("period") : address.get("period") === "all" ? "" : null,
    source: sourceNames[address.get("source")] ? address.get("source") : "",
    tab: /^\d+$/.test(address.get("tab")) ? address.get("tab") : "", // one of the user's own categories
    resort: "", // only alpine days there
    category: "", search: "", countedOnly: false, sort: "DATE", descending: true
};
let tabs = [];
const view = { measure: "distance", step: "", kind: "ALL" }; // an empty step lets Java choose
let dashboard = null;
let timeline = null;
let lastRequest = 0;

function showStatus({ state, firstName, total, lastSyncedAt }) {
    const needsKey = state === "NO_KEY" || state === "KEY_REJECTED";
    byId("title").textContent = firstName ? `${firstName}’s dashboard` : "Kinora";
    document.title = firstName ? `${firstName}’s dashboard – Kinora` : "Kinora";
    byId("sync").hidden = needsKey;
    byId("top").hidden = total === 0;
    byId("content").hidden = total === 0;
    const time = lastSyncedAt && new Date(lastSyncedAt).toLocaleString("en-GB", { dateStyle: "medium", timeStyle: "short" });
    message.textContent = (state === "NO_KEY" && total > 0 ? "" : garminProblems[state]) ?? (time ? `Last sync: ${time}` : "Click Sync to get all your activities.");
}

function toGroup({ category, figures }) {
    const box = element("div", "group");
    if (filters.sport === "SKIING") {
        const title = element("h2");
        title.append(element("span", `swatch ${category}`), categoryNames[category]);
        box.append(title);
    }
    const list = element("dl", "figures");
    list.append(...figures.map(({ label, value, unit }) => figure(value === 1 ? singular[label] ?? label : label, units[unit](value))));
    box.append(list);
    return box;
}

function toTrophy({ title, unit, best }) {
    const item = element("li");
    item.append(element("h3", "", title), places(unit, best, filters));
    return item;
}

function showTrophies() {
    const cases = dashboard.trophies;
    byId("trophies-band").hidden = cases.length === 0;
    if (cases.length === 0) return;
    const chosen = cases.find(({ kind }) => kind === view.kind) ?? cases[0];
    byId("kind").hidden = cases.length < 2;
    menus.kind.set(cases.map(({ kind }) => ({ value: kind, text: kind === "ALL" && filters.sport === "SKIING" ? "All skiing" : kinds[kind] })), chosen.kind);
    byId("trophies").replaceChildren(...chosen.trophies.map(toTrophy));
}

/** One filter per resort, with its days. A new resort gets its own filter by itself. */
function showResorts() {
    const { resorts } = dashboard;
    byId("resorts").hidden = filters.sport !== "SKIING" || resorts.length === 0 && !filters.resort;
    const chips = [{ name: "", text: "All resorts" },
        ...resorts.map(({ name, days }) => ({ name, text: `${name} · ${dayCount(days)}` }))];
    // The chosen resort stays in view in a season without it, so the user can leave it.
    if (filters.resort && !resorts.some(({ name }) => name === filters.resort)) {
        chips.push({ name: filters.resort, text: `${filters.resort} · ${dayCount(0)}` });
    }
    byId("resorts").replaceChildren(...chips.map(({ name, text }) => {
        const chip = element("button", "", text);
        chip.type = "button";
        chip.dataset.resort = name;
        chip.setAttribute("aria-pressed", name === filters.resort);
        return chip;
    }));
}

function showDashboard() {
    const sport = sports[filters.sport];
    const { days, activitiesNotCounted, groups, timePerType } = dashboard;
    byId("days").textContent = format.count(days);
    byId("days-label").textContent = days === 1 ? sport.days.slice(0, -1) : sport.days;
    byId("groups").replaceChildren(...groups.map(toGroup));
    byId("rule").textContent = activitiesNotCounted === 0 ? ""
        : `Not counted: ${activitiesNotCounted} short ${activitiesNotCounted === 1 ? "activity" : "activities"}. ${sport.rule}`;
    showTrophies();
    showResorts();
    byId("types-card").hidden = filters.sport !== "ALL";
    if (filters.sport === "ALL") drawTypes(timePerType);
}

function showTimeline() {
    byId("chart-title").textContent = `${measures[view.measure].text} per ${steps[timeline.step].toLowerCase()}`;
    menus.measure.set(Object.entries(measures).map(([value, { text }]) => ({ value, text })), view.measure);
    menus.step.set(Object.entries(steps).map(([value, text]) => ({ value, text })), timeline.step);
    drawTimeline(timeline, view.measure);
}

const sectionBoxes = {
    WEEK: ["week-band"], CHART: ["chart-band", "bar-details"], TYPES: ["types-card"],
    TROPHIES: ["trophies-band"], ACTIVITIES: ["list-band"]
};

/** Puts the parts of the page in the user's order. A class hides them, because the page uses "hidden" itself. */
function arrange({ order, hidden }) {
    for (const section of order) {
        for (const box of sectionBoxes[section].map(byId)) {
            box.classList.toggle("off", hidden.includes(section));
            byId("content").append(box);
        }
    }
}

/** Shows the chosen tab and its filter buttons. The address keeps the choice for the back button. */
function showSport() {
    const chosen = filters.tab ? `T${filters.tab}` : filters.sport;
    for (const button of byId("sports").querySelectorAll("button")) button.setAttribute("aria-pressed", button.dataset.key === chosen);
    const { categories } = sports[filters.sport];
    byId("category").hidden = categories.length < 2 || Boolean(filters.tab);
    menus.category.set([{ value: "", text: "All types" }, ...categories.map(value => ({ value, text: categoryNames[value] }))], filters.category);
    menus.counted.set([{ value: "", text: "All activities" }, { value: "yes", text: "Only real days" }], filters.countedOnly ? "yes" : "");
    byId("legend").hidden = filters.sport !== "ALL" || Boolean(filters.tab); // the skiing totals already show the colours
    byId("legend").replaceChildren(...categories.map(category => {
        const item = element("span");
        item.append(element("span", `swatch ${category}`), categoryNames[category]);
        return item;
    }));
    history.replaceState(null, "", `?${new URLSearchParams({ sport: filters.sport, period: filters.period || "all", ...(filters.source && { source: filters.source }), ...(filters.tab && { tab: filters.tab }) })}`);
}

const isCurrent = (sport, period, source, tab = filters.tab, resort = filters.resort) =>
    sport === filters.sport && period === filters.period && source === filters.source && tab === filters.tab
        && resort === filters.resort;

async function loadDashboard() {
    const { sport, period, source, tab, resort } = filters;
    const result = await getJson(`/api/dashboard?${new URLSearchParams({ sport, period, source, tab, resort })}`);
    if (!isCurrent(sport, period, source, tab, resort)) return; // another tab is already loading
    dashboard = result;
    byId("source").hidden = dashboard.sources.length < 2 && !source; // one source needs no filter
    byId("period").classList.toggle("push", byId("source").hidden);
    menus.source.set([{ value: "", text: "All sources" },
        ...dashboard.sources.map(({ source, activities }) => ({ value: source, text: sourceNames[source], hint: `${activities} ${activities === 1 ? "activity" : "activities"}` }))], source);
    menus.period.set([{ value: "", text: sports[sport].all },
        ...dashboard.periods.map(({ startYear, label, days }) => ({ value: String(startYear), text: label, hint: dayCount(days) }))], period);
    showDashboard();
}

async function loadTimeline() {
    const { sport, period, source, tab, resort } = filters;
    const { step } = view;
    const result = await getJson(`/api/timeline?${new URLSearchParams({ sport, period, source, step, tab, resort })}`);
    if (!isCurrent(sport, period, source, tab, resort) || step !== view.step) return;
    timeline = result;
    showTimeline();
}

/** Without a choice, or without activities in it, the page starts with the newest season or year. */
async function chooseNewestPeriod() {
    const { sport, source, period, tab } = filters;
    const { periods } = await getJson(`/api/dashboard?${new URLSearchParams({ sport, source, tab })}`);
    if (period !== null && periods.some(({ startYear }) => String(startYear) === period)) return;
    if (isCurrent(sport, period, source, tab)) filters.period = String(periods[0]?.startYear ?? "");
}

function toCells(activity) {
    const name = element("span");
    const link = element("a", "", activity.name ?? "Activity");
    link.href = activityUrl(activity.id, filters);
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
    loadTraining();
    if (filters.period !== "") await chooseNewestPeriod(); // empty means all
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

const menus = {
    period: dropdown(byId("period"), "Period", value => {
        filters.period = value;
        view.step = "";
        refresh(loadAll);
    }),
    source: dropdown(byId("source"), "From", value => {
        filters.source = value;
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
    kind: dropdown(byId("kind"), "For", value => {
        view.kind = value;
        showTrophies();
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

byId("sync").addEventListener("click", async event => {
    const button = event.currentTarget;
    button.disabled = true;
    message.textContent = "Getting your activities from Garmin…";
    await attempt(async () => {
        const status = await send("/api/garmin/sync", "POST", {});
        await loadAll();
        showStatus(status);
    }, "This did not work. Try again.");
    button.disabled = false;
});

byId("sports").addEventListener("click", event => {
    const button = event.target.closest("button");
    if (!button) return;
    const key = button.dataset.key;
    if (key === (filters.tab ? `T${filters.tab}` : filters.sport)) return;
    const own = tabs.find(tab => tabKey(tab) === key && !tab.preset);
    Object.assign(filters, { sport: own ? own.base : key, tab: own ? String(own.id) : "", period: null, category: "", resort: "" });
    view.step = "";
    refresh(loadAll);
});

byId("resorts").addEventListener("click", event => {
    const chip = event.target.closest("button");
    if (!chip || chip.dataset.resort === filters.resort) return;
    filters.resort = chip.dataset.resort;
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

byId("more-places").addEventListener("click", event => {
    const shown = byId("trophies-band").classList.toggle("all-places");
    event.currentTarget.setAttribute("aria-pressed", shown);
    event.currentTarget.textContent = shown ? "Show only the best" : "Show 2nd and 3rd";
});

matchMedia("(prefers-color-scheme: dark)").addEventListener("change", () => dashboard && showDashboard());

refresh(async () => {
    const status = await getJson("/api/garmin/status");
    showStatus(status);
    arrange(await getJson("/api/layout"));
    tabs = await showNav(byId("sports"), { buttons: true });
    // Without a choice in the address, the page opens on the first tab.
    if (!address.has("sport") && !address.has("tab")) {
        const first = tabs[0];
        Object.assign(filters, { sport: first ? first.preset ?? first.base : "ALL",
            tab: first && !first.preset ? String(first.id) : "" });
    }
    const own = tabs.find(tab => String(tab.id) === filters.tab && !tab.preset);
    if (own) filters.sport = own.base;
    else filters.tab = ""; // the category is gone
    // A ready tab that the user removed is not the start any more.
    if (!own && filters.sport !== "ALL" && !tabs.some(tab => tab.preset === filters.sport)) {
        Object.assign(filters, { sport: "ALL", period: null });
    }
    if (status.total > 0) await loadAll();
});
