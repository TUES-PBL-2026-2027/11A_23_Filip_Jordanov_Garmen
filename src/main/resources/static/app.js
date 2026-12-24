const messages = {
    NO_KEY: "Enter your Garmin API key to see your activities.",
    KEY_REJECTED: "This key did not work. Check that you copied all of it, or create a new one.",
    RATE_LIMITED: "Garmin received too many requests. Wait a few minutes and reload the page.",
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
        show(activity.startedAt, v => v.slice(0, 10)),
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

function showResult({ state, activities }) {
    const connected = state === "CONNECTED";
    const needsKey = state === "NO_KEY" || state === "KEY_REJECTED";
    keyForm.hidden = !needsKey;
    changeKeyButton.hidden = needsKey;
    table.hidden = activities.length === 0;
    table.tBodies[0].replaceChildren();
    activities.forEach(activity => addRow(table.tBodies[0], activity));
    if (!connected) {
        message.textContent = messages[state];
    } else if (activities.length === 0) {
        message.textContent = "Connected to Garmin. There are no activities in the last 30 days.";
    } else {
        message.textContent = `Connected to Garmin. Activities shown: ${activities.length}.`;
    }
}

async function showActivities() {
    try {
        showResult(await getJson("/api/garmin/activities"));
    } catch {
        message.textContent = "The app could not load your activities.";
    }
}

async function saveKey(event) {
    event.preventDefault();
    saveButton.disabled = true;
    message.textContent = "Checking the key with Garmin…";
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
