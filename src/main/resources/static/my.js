// "My dashboard": the user chooses the cards. Java calculates all numbers.

const kindTexts = {
    NUMBER: "One number", CHART: "Chart", TOP: "Top 3", ZONES: "Heart rate zones", LAST: "Newest activity",
    WEEK: "This week", GOAL: "My goal", PLAN: "My plan"
};
const sizeTexts = { SMALL: "Small", MEDIUM: "Medium", LARGE: "Large" };
const lookTexts = { BARS: "Bars", LINE: "Line" };
const templateTexts = { TRAINING: "Training", SKI: "Ski season", START: "Totals and records" };
const trainingKinds = ["WEEK", "GOAL", "PLAN"];
const groupTexts = {
    ALL: "All activities", SKIING: "All skiing", ALPINE: "Alpine", BACKCOUNTRY: "Backcountry",
    CYCLING: "Cycling", FOOT: "On foot", WATER: "Water", OTHER: "Other"
};
const measureTexts = {
    DAYS: "Days", ACTIVITIES: "Activities", DISTANCE: "Distance", TIME: "Time", CLIMB: "Climb", DESCENT: "Descent",
    RUNS: "Ski runs", CALORIES: "Calories", TOP_SPEED: "Top speed", HIGHEST_POINT: "Highest point",
    HEART_RATE: "Average heart rate", TRAINING_LOAD: "Training load"
};
const barTexts = { CURRENT: "per month", PREVIOUS: "per month", LAST_30_DAYS: "per day", LAST_7_DAYS: "per day" };
const MOST_LABELS = 12; // with more bars, there is no space for numbers

const hasSeasons = group => ["SKIING", "ALPINE", "BACKCOUNTRY"].includes(group);
const message = byId("message");
let choices = null;
let views = [];
let training = null; // for the cards of the training week
let ownTabs = []; // the user's own categories, a card can show one of them

const tabName = id => ownTabs.find(tab => tab.id === id)?.name ?? "Category";
let edited = null; // the id of the card in the editor
let draft = { kind: "NUMBER", activities: "ALL", measure: "DAYS", period: "CURRENT", size: "SMALL", look: "BARS" };

async function attempt(action, done = "") {
    message.textContent = "";
    try {
        await action();
        message.textContent = done;
    } catch (error) {
        console.error(error);
        message.textContent = "This did not work. Try again.";
    }
}

function periodTexts(group) {
    const word = hasSeasons(group) ? "season" : "year";
    return { CURRENT: `This ${word}`, PREVIOUS: `Last ${word}`, LAST_7_DAYS: "Last 7 days", LAST_30_DAYS: "Last 30 days", ALL: "All time" };
}

function title({ kind, activities, measure, period }) {
    if (!["NUMBER", "CHART", "TOP"].includes(kind)) return kindTexts[kind];
    if (kind === "TOP") return `Top 3: ${measureTexts[measure].toLowerCase()}`;
    if (kind === "CHART") return `${measureTexts[measure]} ${barTexts[period] ?? (hasSeasons(activities) ? "per season" : "per year")}`;
    return measureTexts[measure];
}

function toChart({ card, unit, bars }) {
    const chart = element("div", `bars ${card.activities}${bars.length === MOST_LABELS ? " many" : ""}`);
    const exact = element("p", "muted small", "Choose a bar to see its exact value.");
    const highest = Math.max(1, ...bars.map(({ value }) => value));
    chart.setAttribute("role", "img");
    chart.setAttribute("aria-label", bars.filter(({ value }) => value > 0).map(({ name, value }) => `${name}: ${units[unit](value)}`).join(", "));
    chart.append(...bars.map(({ label, name, value }) => {
        const column = element("div", `bar${value === highest ? " highest" : ""}`);
        const fill = element("div", "fill");
        column.title = `${name}: ${units[unit](value)}`;
        fill.style.height = `${value / highest * 100}%`;
        const stack = element("div", "bar-stack");
        if (value > 0 && bars.length <= MOST_LABELS) stack.append(element("span", "bar-value", shortValue(value, unit)));
        stack.append(fill);
        column.append(stack, element("span", "bar-label", label));
        column.addEventListener("click", () => {
            chart.querySelector(".chosen")?.classList.remove("chosen");
            column.classList.add("chosen");
            exact.textContent = column.title;
        });
        return column;
    }));
    return [chart, exact];
}

/** The same numbers as bars, drawn as one line. */
function toLine({ unit, bars }) {
    const svg = (name, attributes) => {
        const result = document.createElementNS("http://www.w3.org/2000/svg", name);
        for (const [key, value] of Object.entries(attributes)) result.setAttribute(key, value);
        return result;
    };
    const highest = Math.max(1, ...bars.map(({ value }) => value));
    const x = index => 4 + index * 292 / Math.max(1, bars.length - 1);
    const y = value => 104 - value / highest * 96;
    const chart = svg("svg", { viewBox: "0 0 300 110", class: "line", role: "img" });
    chart.setAttribute("aria-label", bars.filter(({ value }) => value > 0).map(({ name, value }) => `${name}: ${units[unit](value)}`).join(", "));
    chart.append(svg("polyline", { points: bars.map(({ value }, index) => `${x(index)},${y(value)}`).join(" ") }));
    bars.forEach(({ name, value }, index) => {
        const point = svg("circle", { cx: x(index), cy: y(value), r: 3 });
        const tip = svg("title", {});
        tip.textContent = `${name}: ${units[unit](value)}`;
        point.append(tip);
        chart.append(point);
    });
    const ends = element("div", "row muted small");
    ends.append(element("span", "", bars[0].name), element("span", "push", bars.at(-1).name));
    return [chart, ends];
}

function toZones({ bars }) {
    const longest = Math.max(1, ...bars.map(({ value }) => value));
    return bars.map(({ name, value }) => {
        const row = element("div", "zone-row");
        const track = element("span", "track");
        track.append(element("span", "fill"));
        track.firstChild.style.width = `${value / longest * 100}%`;
        row.append(element("span", "", name), track, element("span", "", format.time(value)));
        return row;
    });
}

function toLast({ last }) {
    if (!last) return [element("p", "muted", "Nothing to show yet")];
    const link = element("a", "last", last.name ?? "Activity");
    link.href = activityUrl(last.id);
    const facts = element("dl", "figures");
    facts.append(figure("time", format.time(last.durationSeconds)),
        ...(last.distanceMeters ? [figure("distance", format.km(last.distanceMeters))] : []),
        ...(last.ascentMeters ? [figure("climbed", format.meters(last.ascentMeters))] : []));
    return [link, element("p", "muted small", `${format.type(last.type)}, ${format.date(last.startedLocal)}`), facts];
}

function toWeek() {
    const { week, days } = training;
    const facts = element("dl", "figures");
    facts.append(figure("training days", format.count(week.days)), figure("active", format.time(week.seconds)),
        figure("climbed", format.meters(week.climbMeters)));
    const dots = element("div", "dots");
    dots.append(...days.map(({ date, activities }) => {
        const day = element("span", activities.length ? "trained" : "", new Date(`${date}T00:00`).toLocaleDateString("en-GB", { weekday: "narrow" }));
        day.title = `${format.date(date)}: ${activities.map(({ type }) => format.type(type)).join(", ") || "no activity"}`;
        return day;
    }));
    return [facts, dots];
}

/** The ring is full when the estimate is as fast as the goal. */
function toGoal() {
    const { goal } = training;
    if (!goal) return [noGoal()];
    const { target, best, weeksLeft } = goal;
    const part = best ? Math.min(1, target.minutes / best.goalMinutes) : 0;
    const ring = element("div", "ring");
    ring.style.setProperty("--part", `${part * 100}%`);
    ring.append(element("strong", "", best ? `${Math.round(part * 100)}%` : "–"));
    return [ring, element("p", "", `${format.meters(target.climbMeters)} in under ${target.minutes} min`),
        element("p", "muted small", `${best ? `Now about ${Math.round(best.goalMinutes)} min` : "No estimate yet"} · ${weeksLeft} weeks left`)];
}

function noGoal() {
    const link = element("a", "", "Set a goal on the start page");
    link.href = "./";
    return link;
}

function toPlan() {
    if (training.plan.length === 0) return [noGoal()];
    const list = element("ul", "sessions");
    list.append(...training.plan.map(({ title, what, done }) => {
        const item = element("li", done ? "done" : "");
        item.append(element("strong", "", `${done ? "✓ " : ""}${title}`), element("span", "small muted", what));
        return item;
    }));
    return [list];
}

function content(view) {
    const { card, unit, value, best } = view;
    if (card.kind === "WEEK") return toWeek();
    if (card.kind === "GOAL") return toGoal();
    if (card.kind === "PLAN") return toPlan();
    if (card.kind === "LAST") return toLast(view);
    const empty = card.kind === "ZONES" ? view.bars.every(bar => bar.value === 0) : value === 0;
    if (empty) return [element("p", "muted", "Nothing to show yet")];
    if (card.kind === "TOP") return [places(unit, best, {})];
    if (card.kind === "ZONES") return toZones(view);
    const number = element("p", "big", units[unit](value));
    if (card.kind === "NUMBER") return [number];
    return [number, ...(card.look === "LINE" ? toLine(view) : toChart(view))];
}

/** The unit is in the big number above the chart, so the bars need only the number. */
function shortValue(value, unit) {
    if (unit === "DISTANCE") return whole.format(value / 1000);
    if (unit === "TIME") return `${whole.format(value / 3600)} h`;
    return whole.format(value);
}

function tools(id, card) {
    const row = element("div", "row tools");
    const button = (text, label, action) => {
        const result = element("button", "", text);
        result.type = "button";
        result.setAttribute("aria-label", `${label}: ${title(card)}`);
        result.addEventListener("click", action);
        return result;
    };
    const sizes = Object.keys(sizeTexts).map(size => {
        const choice = button(sizeTexts[size][0], `${sizeTexts[size]} size`, () => attempt(async () => {
            await send(`/api/cards/${id}`, "PUT", { ...card, size });
            await load();
        }));
        choice.setAttribute("aria-pressed", size === card.size);
        return choice;
    });
    row.append(...sizes,
        button("Change", "Change", () => openEditor(id, card)),
        button("Remove", "Remove", () => attempt(async () => {
            await send(`/api/cards/${id}`, "DELETE");
            await load();
        }, "Card removed.")));
    return row;
}

function toTile(view) {
    const { id, card, periodLabel } = view;
    const tile = element("li", `tile ${card.kind} ${card.size}`);
    tile.dataset.id = id;
    const head = element("div", "row head");
    const about = element("p", "muted small about");
    const timed = !trainingKinds.includes(card.kind) && card.kind !== "LAST";
    about.append(element("span", `swatch ${card.activities}`), trainingKinds.includes(card.kind) ? "Training"
        : `${card.tab ? tabName(card.tab) : groupTexts[card.activities]}${timed ? ` · ${periodTexts(card.activities)[card.period]}${periodLabel ? `, ${periodLabel}` : ""}` : ""}`);
    const grip = element("button", "grip push", "⠿");
    grip.type = "button";
    grip.setAttribute("aria-label", `Move ${title(card)}. Drag it, or use the arrow keys.`);
    head.append(about, grip);
    tile.append(head, element("h2", "", title(card)), ...content(view));
    if (isEditing()) tile.append(tools(id, card));
    return tile;
}

const isEditing = () => byId("edit").getAttribute("aria-pressed") === "true";

function setEditing(editing) {
    byId("edit").setAttribute("aria-pressed", editing);
    byId("edit").textContent = editing ? "Done" : "Change cards";
    showCards();
}

function showCards() {
    byId("start").hidden = views.length > 0;
    byId("edit").hidden = views.length === 0;
    byId("cards").classList.toggle("editing", isEditing());
    byId("cards").replaceChildren(...views.map(toTile));
}

async function load() {
    const today = new Date().toLocaleDateString("en-CA"); // for example 2026-12-24
    const [cards, week] = await Promise.all([
        getJson(`/api/cards?${new URLSearchParams({ today })}`), getJson(`/api/training?today=${today}`)]);
    views = cards;
    training = week;
    showCards();
}

/** Keeps the order that the page shows now. */
async function saveOrder() {
    const ids = [...byId("cards").children].map(tile => Number(tile.dataset.id));
    if (ids.every((id, index) => id === views[index].id)) return;
    views = ids.map(id => views.find(view => view.id === id));
    await attempt(() => send("/api/cards/order", "PUT", ids));
}

/** Fills the menus. A choice that does not fit any more changes to the first one that does. */
function showDraft() {
    const groups = Object.keys(groupTexts).filter(group => choices[draft.kind][group].length > 0);
    if (!groups.includes(draft.activities)) draft.activities = groups[0];
    const measures = choices[draft.kind][draft.activities];
    if (!measures.includes(draft.measure)) draft.measure = measures[0];
    const options = (texts, values = Object.keys(texts)) => values.map(value => ({ value, text: texts[value] }));
    menus.kind.set(options(kindTexts), draft.kind);
    if (trainingKinds.includes(draft.kind)) draft.tab = null;
    const categories = trainingKinds.includes(draft.kind) ? [] : ownTabs.map(({ id, name }) => ({ value: `tab:${id}`, text: name }));
    menus.activities.set([...options(groupTexts, groups), ...categories], draft.tab ? `tab:${draft.tab}` : draft.activities);
    menus.measure.set(options(measureTexts, measures), draft.measure);
    menus.period.set(options(periodTexts(draft.activities)), draft.period);
    menus.size.set(options(sizeTexts), draft.size);
    menus.look.set(options(lookTexts), draft.look);
    // A menu without a real choice is not shown.
    byId("activities").hidden = groups.length + categories.length < 2;
    byId("measure").hidden = measures.length < 2;
    byId("period").hidden = draft.kind === "LAST" || trainingKinds.includes(draft.kind);
    byId("look").hidden = draft.kind !== "CHART";
}

function openEditor(id, card) {
    edited = id;
    draft = { ...card };
    byId("editor-title").textContent = id === null ? "Add a card" : "Change this card";
    byId("editor-message").textContent = "";
    showDraft();
    byId("editor").showModal();
}

const menu = (name, label) => dropdown(byId(name), label, value => {
    draft[name] = value;
    showDraft();
});
const menus = {
    kind: menu("kind", "Show"),
    activities: dropdown(byId("activities"), "From", value => {
        const own = value.startsWith("tab:");
        Object.assign(draft, { activities: own ? "ALL" : value, tab: own ? Number(value.slice(4)) : null });
        showDraft();
    }),
    measure: menu("measure", "Measure"),
    period: menu("period", "Time"),
    size: menu("size", "Size"),
    look: menu("look", "Look"),
    templates: dropdown(byId("templates"), "Ready set", template => attempt(async () => {
        await send(`/api/cards/templates/${template}`, "POST");
        await load();
        showTemplates();
    }, "Cards added. Change or remove them as you like."))
};

const showTemplates = () => menus.templates.set([{ value: "", text: "Choose" },
    ...Object.entries(templateTexts).map(([value, text]) => ({ value, text }))], "");

byId("add").addEventListener("click", () => openEditor(null, draft));
byId("edit").addEventListener("click", () => setEditing(!isEditing()));
byId("cancel").addEventListener("click", () => byId("editor").close());

byId("card-form").addEventListener("submit", async event => {
    event.preventDefault();
    try {
        await (edited === null ? send("/api/cards", "POST", draft) : send(`/api/cards/${edited}`, "PUT", draft));
        byId("editor").close();
        await attempt(load, edited === null ? "Card added at the end." : "Card changed.");
    } catch (error) {
        console.error(error);
        byId("editor-message").textContent = error.status === 409
            ? "You have 30 cards. Remove one first." : "This did not work. Try again.";
    }
});

drawScenery("MINE");
showTemplates();
makeSortable(byId("cards"), saveOrder);
attempt(async () => {
    ownTabs = (await showNav(byId("sports"), { current: "MINE" })).filter(tab => !tab.preset);
    [choices] = await Promise.all([getJson("/api/cards/choices"), load()]);
    byId("add").disabled = false;
});
