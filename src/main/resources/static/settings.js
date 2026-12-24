// The user arranges the start page and its tabs.

const presets = { SKIING: ["ALPINE", "BACKCOUNTRY"], CYCLING: ["CYCLING"] };
const presetNames = { SKIING: "Skiing", CYCLING: "Cycling" };
/** Ready fillings for a new category. */
const fillings = {
    Running: /running/,
    "On foot": /running|walking|hiking|rucking|mountaineering/,
    Water: /boat|kayak|sail|surf|swim|paddl|rowing/
};

const sectionNames = {
    WEEK: "This week", CHART: "Distance per day", TYPES: "Time per activity type (All activities)",
    TROPHIES: "Trophies", ACTIVITIES: "All activities"
};
const message = byId("message");
let layout = null;
let tabs = [];
let types = [];
let saved = [];

const typesOf = preset => types.filter(({ category }) => presets[preset].includes(category)).map(({ type }) => type);

function button(text, label, action, disabled = false) {
    const result = element("button", "", text);
    result.type = "button";
    result.disabled = disabled;
    result.setAttribute("aria-label", label);
    result.addEventListener("click", action);
    return result;
}

/** One row that the user can drag. */
function toSortable(what) {
    const row = element("li", "sortable");
    const grip = element("button", "grip", "⠿");
    grip.type = "button";
    grip.setAttribute("aria-label", `Move ${what}. Drag it, or use the arrow keys.`);
    const head = element("div", "row");
    head.append(grip);
    row.append(head);
    return [row, head];
}

function toRow(tab) {
    const [row, head] = toSortable(tab.name);
    row.tab = tab;
    const name = element("input");
    name.value = tab.name;
    name.maxLength = 20;
    name.setAttribute("aria-label", "Name of the tab");
    name.addEventListener("input", () => tab.name = name.value);
    head.append(name, button("Remove", `Remove ${tab.name}`, () => {
        tabs.splice(tabs.indexOf(tab), 1);
        show();
    }));
    if (tab.preset) {
        row.append(element("p", "muted small", `The ready ${presetNames[tab.preset].toLowerCase()} tab.`),
            button("Choose its activities myself", `Choose the activities of ${tab.name}`, () => {
                tab.types = typesOf(tab.preset);
                tab.preset = null;
                show();
            }, typesOf(tab.preset).length === 0));
        return row;
    }
    const boxes = element("fieldset", "types");
    boxes.append(element("legend", "small muted", "Activities in this tab"));
    const known = [...types, ...tab.types.filter(type => !types.some(other => other.type === type)).map(type => ({ type, activities: 0 }))];
    boxes.append(...known.map(({ type, activities }) => {
        const label = element("label");
        const box = element("input");
        box.type = "checkbox";
        box.checked = tab.types.includes(type);
        box.addEventListener("change", () => tab.types = box.checked ? [...tab.types, type] : tab.types.filter(other => other !== type));
        label.append(box, `${format.type(type)} (${activities})`);
        return label;
    }));
    row.append(boxes);
    return row;
}

function add(tab) {
    tabs.push({ id: null, preset: null, types: [], ...tab });
    show();
    byId("list").lastElementChild.querySelector("input").focus();
}

function show() {
    byId("list").replaceChildren(...tabs.map(toRow));
    const choices = Object.entries(fillings).map(([name, pattern]) =>
        [name, { name, types: types.map(({ type }) => type).filter(type => pattern.test(type)) }]);
    const missing = Object.keys(presets).filter(preset => !tabs.some(tab => tab.preset === preset))
        .map(preset => [presetNames[preset], { name: presetNames[preset], preset }]);
    byId("add").replaceChildren(...[...missing, ...choices, ["Empty category", { name: "My category" }]]
        .map(([text, tab]) => button(text, `Add ${text}`, () => add(structuredClone(tab)), tabs.length >= 8)));
}

function toSection(section) {
    const [row, head] = toSortable(sectionNames[section]);
    row.dataset.section = section;
    const label = element("label", "push");
    const box = element("input");
    box.type = "checkbox";
    box.checked = !layout.hidden.includes(section);
    box.addEventListener("change", () => layout.hidden = box.checked
        ? layout.hidden.filter(other => other !== section) : [...layout.hidden, section]);
    label.append(box, " Show");
    head.append(element("strong", "", sectionNames[section]), label);
    return row;
}

makeSortable(byId("sections"), () => layout.order = [...byId("sections").children].map(row => row.dataset.section));
makeSortable(byId("list"), () => tabs = [...byId("list").children].map(row => row.tab));

byId("save").addEventListener("click", async () => {
    const empty = tabs.find(tab => !tab.name.trim() || (!tab.preset && tab.types.length === 0));
    if (empty) {
        message.textContent = empty.name.trim() ? `Choose at least one activity for "${empty.name}".` : "Every tab needs a name.";
        return;
    }
    const gone = saved.filter(id => !tabs.some(tab => tab.id === id));
    if (gone.length && !confirm("Cards that show a removed category go away too. Save?")) return;
    try {
        await send("/api/layout", "PUT", layout);
        await send("/api/tabs", "PUT", tabs.map(({ id, name, preset, types }) => ({ id, name, preset, types })));
        location.href = "./";
    } catch (error) {
        console.error(error);
        message.textContent = "This did not work. Try again.";
    }
});

drawScenery("MINE");
Promise.all([getJson("/api/tabs"), getJson("/api/layout")]).then(([answer, page]) => {
    ({ tabs, types } = answer);
    layout = page;
    byId("sections").replaceChildren(...layout.order.map(toSection));
    saved = tabs.map(({ id }) => id).filter(Boolean);
    byId("save").disabled = false;
    show();
}).catch(error => {
    console.error(error);
    message.textContent = "The app could not load your settings.";
});
