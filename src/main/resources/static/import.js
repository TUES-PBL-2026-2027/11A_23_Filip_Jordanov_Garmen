// Sends the chosen files one after the other and shows what happened to each activity.

const LARGEST_FILE = 20 * 1024 * 1024;
const statusTexts = {
    NO_ACTIVITY: "This file has no recorded activity. It can be a planned route.",
    UNREADABLE: "Kinora cannot read this file. Is it a GPX or FIT file?",
    TOO_LARGE: "This file is larger than 20 MB. If it is a ZIP file, unpack it and choose the files.",
    FAILED: "This did not work. Try again."
};
const zone = Intl.DateTimeFormat().resolvedOptions().timeZone;
const counts = { ADDED: 0, KNOWN: 0, questions: 0, problems: 0 };
let types = [];
let waiting = Promise.resolve();
let rows = 0;

async function sendFile(file, answer = {}) {
    if (file.size > LARGEST_FILE) return [{ status: "TOO_LARGE" }];
    try {
        return await send(`/api/import?${new URLSearchParams({ zone, ...answer })}`, "POST", new Blob([file]));
    } catch (error) {
        console.error(error);
        return [{ status: error.status === 413 ? "TOO_LARGE" : "FAILED" }];
    }
}

const group = status => ["NEEDS_TYPE", "MAYBE_KNOWN"].includes(status) ? "questions" : status in counts ? status : "problems";

function showSummary() {
    byId("summary").textContent = [
        counts.ADDED && `${counts.ADDED} added`, counts.KNOWN && `${counts.KNOWN} already there`,
        counts.questions && `${counts.questions} waiting for your answer`, counts.problems && `${counts.problems} not added`
    ].filter(Boolean).join(", ");
}

/** Sends the file again with the answer. */
async function answer(item, file, answers) {
    item.querySelectorAll("button").forEach(button => { button.disabled = true; });
    const [result] = await sendFile(file, answers);
    counts.questions--;
    showResult(item, file, result, answers);
}

function action(text, className, onClick) {
    const button = element("button", className, text);
    button.type = "button";
    button.addEventListener("click", onClick);
    return button;
}

function askType(item, file, part) {
    const box = element("div");
    const row = element("div", "row spaced");
    const save = action("Add", "main", () => answer(item, file, { type, part }));
    let type = "";
    box.id = `kind-${rows++}`;
    save.disabled = true;
    const menu = dropdown(box, "Kind", value => {
        type = value;
        save.disabled = !type;
    });
    menu.set([{ value: "", text: "Choose" }, ...types.map(value => ({ value, text: format.type(value) }))], "");
    row.append(element("span", "", "What kind of activity is this?"), box, save);
    return [row];
}

const nameOf = ({ name, type }) => name ?? format.type(type);

/** Shows both activities side by side, so the user can see the differences. */
function comparison(activity, known) {
    const table = element("table", "comparison");
    const head = element("tr");
    for (const text of ["", "This file", `In Kinora, from ${known.source === "FILE" ? "a file" : sourceNames[known.source]}`]) head.append(element("th", "", text));
    table.append(element("thead"), element("tbody"));
    table.tHead.append(head);
    const start = ({ startedLocal }) => new Date(startedLocal).toLocaleString("en-GB", { dateStyle: "medium", timeStyle: "short" });
    const values = {
        Name: nameOf, Kind: ({ type }) => format.type(type), Start: start,
        Distance: ({ distanceMeters }) => show(distanceMeters, format.km), Time: ({ durationSeconds }) => format.time(durationSeconds)
    };
    fillTable(table, Object.entries(values).map(([label, value]) => [label, value(activity), value(known)]), 3);
    return table;
}

function askSame(item, file, { part, activity, known }, answers) {
    const row = element("div", "row spaced");
    row.append(
        action("Same activity, do not add", "main", () => {
            counts.questions--;
            showResult(item, file, { status: "KNOWN", activity, known });
        }),
        action("Different activity, add it", "", () => answer(item, file, { ...answers, part, different: true })));
    return [element("p", "", "Is this the same activity? Some values are the same."), comparison(activity, known), row];
}

function showResult(item, file, result, answers = {}) {
    const { status, part, activity, known } = result;
    counts[group(status)]++;
    const title = element("div", "row");
    title.append(element("strong", "", activity?.name ?? (activity && status !== "NEEDS_TYPE" ? format.type(activity.type) : file.name)));
    if (activity) title.append(element("span", "muted", `${activity.name && status !== "NEEDS_TYPE" ? `${format.type(activity.type)}, ` : ""}${format.date(activity.startedLocal)}`));
    if (status === "ADDED") title.append(element("span", "", "✓ Added"));
    if (status === "ADDED" || status === "KNOWN") {
        const link = element("a", "button push", "Open");
        link.href = activityUrl((known ?? activity).id);
        title.append(link);
    }
    item.replaceChildren(title);
    if (status === "NEEDS_TYPE") item.append(...askType(item, file, part));
    if (status === "MAYBE_KNOWN") item.append(...askSame(item, file, result, answers));
    if (status === "KNOWN") item.append(element("div", "muted", `Not added. You already have it from ${known.source === "FILE" ? "a file" : sourceNames[known.source]}: ${nameOf(known)}, ${show(known.distanceMeters, format.km)}, ${format.time(known.durationSeconds)}.`));
    if (statusTexts[status]) item.append(element("div", "muted", statusTexts[status]));
    showSummary();
}

async function add(file) {
    const item = element("li", "", `${file.name}: reading…`);
    byId("results").hidden = false;
    byId("results").append(item);
    const [first, ...others] = await sendFile(file);
    showResult(item, file, first);
    for (const result of others) {
        const next = element("li");
        byId("results").append(next);
        showResult(next, file, result);
    }
}

function addAll(files) {
    for (const file of files) waiting = waiting.then(() => add(file));
}

byId("choose").addEventListener("click", () => byId("files").click());
byId("files").addEventListener("change", event => {
    addAll([...event.target.files]);
    event.target.value = ""; // the same file can be chosen again
});

// Without this, a file that misses the box replaces the page.
for (const name of ["dragover", "drop"]) document.addEventListener(name, event => event.preventDefault());
byId("drop").addEventListener("dragover", () => byId("drop").classList.add("over"));
byId("drop").addEventListener("dragleave", () => byId("drop").classList.remove("over"));
byId("drop").addEventListener("drop", event => {
    byId("drop").classList.remove("over");
    addAll([...event.dataTransfer.files]);
});

drawScenery("ALL");
waiting = getJson("/api/import/types").then(list => { types = list; }).catch(console.error);
