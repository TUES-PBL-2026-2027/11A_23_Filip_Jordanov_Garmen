// Sends the chosen files one after the other and shows what happened to each activity.

const LARGEST_FILE = 20 * 1024 * 1024;
const statusTexts = {
    KNOWN: "You already have this activity.",
    NO_ACTIVITY: "This file has no recorded activity. It can be a planned route.",
    UNREADABLE: "Kinora cannot read this file. Is it a GPX or FIT file?",
    TOO_LARGE: "This file is larger than 20 MB. If it is a ZIP file, unpack it and choose the files.",
    FAILED: "This did not work. Try again."
};
const zone = Intl.DateTimeFormat().resolvedOptions().timeZone;
const counts = { ADDED: 0, KNOWN: 0, NEEDS_TYPE: 0, problems: 0 };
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

const group = status => status in counts ? status : "problems";

function showSummary() {
    byId("summary").textContent = [
        counts.ADDED && `${counts.ADDED} added`, counts.KNOWN && `${counts.KNOWN} already there`,
        counts.NEEDS_TYPE && `${counts.NEEDS_TYPE} waiting for your answer`, counts.problems && `${counts.problems} not added`
    ].filter(Boolean).join(", ");
}

/** Asks what kind of activity it is. The answer sends the file again. */
function question(item, file, part) {
    const box = element("div");
    const row = element("div", "row spaced");
    const save = element("button", "main", "Add");
    let type = "";
    box.id = `kind-${rows++}`;
    save.type = "button";
    save.disabled = true;
    const menu = dropdown(box, "Kind", value => {
        type = value;
        save.disabled = !type;
    });
    menu.set([{ value: "", text: "Choose" }, ...types.map(value => ({ value, text: format.type(value) }))], "");
    save.addEventListener("click", async () => {
        save.disabled = true;
        const [result] = await sendFile(file, { type, part });
        counts.NEEDS_TYPE--;
        showResult(item, file, result);
    });
    row.append(element("span", "", "What kind of activity is this?"), box, save);
    return row;
}

function showResult(item, file, { status, id, part, name, type, day }) {
    counts[group(status)]++;
    const title = element("div", "row");
    title.append(element("strong", "", name ?? (type ? format.type(type) : file.name)));
    if (day) title.append(element("span", "muted", `${type && name ? `${format.type(type)}, ` : ""}${format.date(day)}`));
    if (status === "ADDED") title.append(element("span", "", "✓ Added"));
    if (id) {
        const link = element("a", "button push", "Open");
        link.href = activityUrl(id, { sport: "ALL", period: "" });
        title.append(link);
    }
    item.replaceChildren(title);
    if (status === "NEEDS_TYPE") item.append(question(item, file, part));
    if (statusTexts[status]) item.append(element("div", "muted", `${name || type ? `${file.name}: ` : ""}${statusTexts[status]}`));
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
