const messages = {
    NO_KEY: "Enter your Garmin API key to see your activities.",
    KEY_REJECTED: "This key did not work. Check that you copied all of it, or create a new one.",
    RATE_LIMITED: "Garmin received too many requests. Wait a few minutes, then sync again.",
    UNAVAILABLE: "Garmin did not send usable data. Try again later."
};

async function getJson(url, options) {
    const response = await fetch(url, options);
    if (!response.ok) throw new Error(`${url}: ${response.status}`);
    return response.json();
}

function formatTime(seconds) {
    const minutes = Math.round(seconds / 60);
    return minutes < 60 ? `${minutes} min` : `${Math.floor(minutes / 60)} h ${minutes % 60} min`;
}

function addRow(body, activity) {
    const show = (value, format) => value === null ? "–" : format(value);
    const row = body.insertRow();
    [
        show(activity.startedAt, v => new Date(v).toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" })),
        show(activity.name, v => v),
        show(activity.type, v => v.replaceAll("_", " ")),
        show(activity.distanceMeters, v => `${(v / 1000).toFixed(2)} km`),
        show(activity.durationSeconds, formatTime),
        show(activity.averageHeartRate, v => `${Math.round(v)} bpm`)
    ].forEach((text, index) => {
        const cell = row.insertCell();
        cell.textContent = text;
        if (index > 2) cell.className = "number";
    });
}

const message = document.getElementById("garmin");
const table = document.getElementById("activities");
const keyForm = document.getElementById("key-form");
const keyInput = document.getElementById("key");
const saveButton = document.getElementById("save");
const changeKeyButton = document.getElementById("change-key");
const syncButton = document.getElementById("sync");

function describe(activities, total, lastSyncedAt) {
    if (!lastSyncedAt) return "Your key is saved. Click Sync to get your activities.";
    const time = new Date(lastSyncedAt).toLocaleString("en-GB", { dateStyle: "medium", timeStyle: "short" });
    const count = total > activities.length
        ? `Showing the newest ${activities.length} of ${total} saved activities.`
        : `Saved activities: ${total}.`;
    return `${count} Last sync: ${time}.`;
}

function showResult({ state, activities, total, lastSyncedAt }) {
    const needsKey = state === "NO_KEY" || state === "KEY_REJECTED";
    keyForm.hidden = !needsKey;
    changeKeyButton.hidden = needsKey;
    syncButton.hidden = needsKey;
    table.hidden = activities.length === 0;
    table.tBodies[0].replaceChildren();
    activities.forEach(activity => addRow(table.tBodies[0], activity));
    message.textContent = messages[state] ?? describe(activities, total, lastSyncedAt);
}

async function showActivities() {
    try {
        showResult(await getJson("/api/garmin/activities"));
    } catch {
        message.textContent = "The app could not load your activities.";
    }
}

async function sync() {
    syncButton.disabled = true;
    message.textContent = "Getting your activities from Garmin…";
    try {
        showResult(await getJson("/api/garmin/sync", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: "{}"
        }));
    } catch {
        message.textContent = "The sync did not work. Try again.";
    } finally {
        syncButton.disabled = false;
    }
}

async function saveKey(event) {
    event.preventDefault();
    saveButton.disabled = true;
    message.textContent = "Checking the key and getting your activities…";
    try {
        const result = await getJson("/api/garmin/key", {
            method: "PUT",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ key: keyInput.value })
        });
        keyInput.value = "";
        showResult(result);
    } catch {
        message.textContent = "The app could not save the key. Try again.";
    } finally {
        saveButton.disabled = false;
    }
}

syncButton.addEventListener("click", sync);
keyForm.addEventListener("submit", saveKey);
changeKeyButton.addEventListener("click", () => {
    changeKeyButton.hidden = true;
    keyForm.hidden = false;
    keyInput.focus();
});

async function showDatabase() {
    const footer = document.getElementById("database");
    try {
        const { tables } = await getJson("/api/status");
        footer.textContent = `Database connected: ${tables.length} tables.`;
    } catch {
        footer.textContent = "The app cannot read the database.";
    }
}

showActivities();
showDatabase();
