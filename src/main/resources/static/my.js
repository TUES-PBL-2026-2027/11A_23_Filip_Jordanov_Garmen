// "My dashboard": the user chooses the cards. Java calculates all numbers.

const kindTexts = { NUMBER: "One number", CHART: "Chart", TOP: "Top 3" };
const groupTexts = {
    ALL: "All activities", SKIING: "All skiing", ALPINE: "Alpine", BACKCOUNTRY: "Backcountry",
    CYCLING: "Cycling", FOOT: "On foot", WATER: "Water", OTHER: "Other"
};
const measureTexts = {
    DAYS: "Days", ACTIVITIES: "Activities", DISTANCE: "Distance", TIME: "Time", CLIMB: "Climb", DESCENT: "Descent",
    RUNS: "Ski runs", CALORIES: "Calories", TOP_SPEED: "Top speed", HIGHEST_POINT: "Highest point"
};
const barTexts = { CURRENT: "per month", PREVIOUS: "per month", LAST_30_DAYS: "per day" };
const MOST_LABELS = 12; // with more bars, there is no space for numbers

const hasSeasons = group => ["SKIING", "ALPINE", "BACKCOUNTRY"].includes(group);
const message = byId("message");
let choices = null;
let views = [];
let edited = null; // the id of the card in the editor
let draft = { kind: "NUMBER", activities: "ALL", measure: "DAYS", period: "CURRENT" };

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
    return { CURRENT: `This ${word}`, PREVIOUS: `Last ${word}`, LAST_30_DAYS: "Last 30 days", ALL: "All time" };
}

function title({ kind, activities, measure, period }) {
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

/** The unit is in the big number above the chart, so the bars need only the number. */
function shortValue(value, unit) {
    if (unit === "DISTANCE") return whole.format(value / 1000);
    if (unit === "TIME") return `${whole.format(value / 3600)} h`;
    return whole.format(value);
}

function tools(id, index) {
    const row = element("div", "row tools");
    const button = (text, label, action, disabled = false) => {
        const result = element("button", "", text);
        result.type = "button";
        result.disabled = disabled;
        result.setAttribute("aria-label", `${label}: ${title(views[index].card)}`);
        result.addEventListener("click", action);
        return result;
    };
    row.append(
        button("←", "Move back", () => move(index, -1), index === 0),
        button("→", "Move forward", () => move(index, 1), index === views.length - 1),
        button("Change", "Change", () => openEditor(id, views[index].card)),
        button("Remove", "Remove", () => attempt(async () => {
            await send(`/api/cards/${id}`, "DELETE");
            await load();
        }, "Card removed.")));
    return row;
}

function toTile(view, index) {
    const { id, card, periodLabel, unit, value, best } = view;
    const tile = element("li", `tile ${card.kind}`);
    const about = element("p", "muted small about");
    const period = periodTexts(card.activities)[card.period];
    about.append(element("span", `swatch ${card.activities}`), `${groupTexts[card.activities]} · ${period}${periodLabel ? `, ${periodLabel}` : ""}`);
    tile.append(about, element("h2", "", title(card)));
    if (value === 0) tile.append(element("p", "muted", "Nothing to show yet"));
    else if (card.kind === "TOP") tile.append(places(unit, best, {}));
    else tile.append(element("p", "big", units[unit](value)));
    if (card.kind === "CHART" && value > 0) tile.append(...toChart(view));
    if (isEditing()) tile.append(tools(id, index));
    return tile;
}

const isEditing = () => byId("edit").getAttribute("aria-pressed") === "true";

function setEditing(editing) {
    byId("edit").setAttribute("aria-pressed", editing);
    byId("edit").textContent = editing ? "Done" : "Move or change cards";
    showCards();
}

function showCards() {
    byId("start").hidden = views.length > 0;
    byId("edit").hidden = views.length === 0;
    byId("cards").replaceChildren(...views.map(toTile));
}

async function load() {
    const today = new Date().toLocaleDateString("en-CA"); // for example 2026-12-24
    views = await getJson(`/api/cards?${new URLSearchParams({ today })}`);
    showCards();
}

async function move(index, step) {
    const target = index + step;
    [views[index], views[target]] = [views[target], views[index]];
    showCards();
    // The same button stays active, so the user can move the card again.
    const buttons = byId("cards").children[target].querySelectorAll(".tools button");
    (step < 0 ? [buttons[0], buttons[1]] : [buttons[1], buttons[0]]).find(button => !button.disabled)?.focus();
    await attempt(() => send("/api/cards/order", "PUT", views.map(({ id }) => id)));
}

/** Fills the menus. A choice that does not fit any more changes to the first one that does. */
function showDraft() {
    const measures = choices[draft.kind][draft.activities];
    if (!measures.includes(draft.measure)) draft.measure = measures[0];
    const options = (texts, values = Object.keys(texts)) => values.map(value => ({ value, text: texts[value] }));
    menus.kind.set(options(kindTexts), draft.kind);
    menus.activities.set(options(groupTexts), draft.activities);
    menus.measure.set(options(measureTexts, measures), draft.measure);
    menus.period.set(options(periodTexts(draft.activities)), draft.period);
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
    activities: menu("activities", "From"),
    measure: menu("measure", "Measure"),
    period: menu("period", "Time")
};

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

byId("examples").addEventListener("click", () => attempt(async () => {
    await send("/api/cards/examples", "POST");
    await load();
}, "Now change or remove the cards as you like."));

drawScenery("MINE");
attempt(async () => {
    [choices] = await Promise.all([getJson("/api/cards/choices"), load()]);
    byId("add").disabled = false;
});
