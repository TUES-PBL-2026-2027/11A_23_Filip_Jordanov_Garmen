// The user arranges the tabs of the start page.

const presets = { SKIING: ["ALPINE", "BACKCOUNTRY"], CYCLING: ["CYCLING"] };
const presetNames = { SKIING: "Skiing", CYCLING: "Cycling" };
/** Ready fillings for a new category. */
const fillings = {
    Running: /running/,
    "On foot": /running|walking|hiking|rucking|mountaineering/,
    Water: /boat|kayak|sail|surf|swim|paddl|rowing/
};

const message = byId("message");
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

function swap(a, b) {
    [tabs[a], tabs[b]] = [tabs[b], tabs[a]];
    show();
}

function toRow(tab, index) {
    const row = element("li");
    const name = element("input");
    name.value = tab.name;
    name.maxLength = 20;
    name.setAttribute("aria-label", "Name of the tab");
    name.addEventListener("input", () => tab.name = name.value);
    const head = element("div", "row");
    head.append(name,
        button("↑", `Move ${tab.name} up`, () => swap(index, index - 1), index === 0),
        button("↓", `Move ${tab.name} down`, () => swap(index, index + 1), index === tabs.length - 1),
        button("Remove", `Remove ${tab.name}`, () => {
            tabs.splice(index, 1);
            show();
        }));
    row.append(head);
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

byId("save").addEventListener("click", async () => {
    const empty = tabs.find(tab => !tab.name.trim() || (!tab.preset && tab.types.length === 0));
    if (empty) {
        message.textContent = empty.name.trim() ? `Choose at least one activity for "${empty.name}".` : "Every tab needs a name.";
        return;
    }
    const gone = saved.filter(id => !tabs.some(tab => tab.id === id));
    if (gone.length && !confirm("Cards that show a removed category go away too. Save?")) return;
    try {
        await send("/api/tabs", "PUT", tabs.map(({ id, name, preset, types }) => ({ id, name, preset, types })));
        location.href = "./";
    } catch (error) {
        console.error(error);
        message.textContent = "This did not work. Try again.";
    }
});

drawScenery("MINE");
getJson("/api/tabs").then(answer => {
    ({ tabs, types } = answer);
    saved = tabs.map(({ id }) => id).filter(Boolean);
    byId("save").disabled = false;
    show();
}).catch(error => {
    console.error(error);
    message.textContent = "The app could not load your tabs.";
});
