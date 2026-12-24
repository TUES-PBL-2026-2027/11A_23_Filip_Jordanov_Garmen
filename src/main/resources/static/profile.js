const message = byId("message");
const gearForm = byId("gear-form");
let editedGear = null;

async function attempt(action, done = "") {
    message.textContent = "";
    try {
        message.textContent = await action() ?? done;
    } catch (error) {
        console.error(error);
        message.textContent = "This did not work. Try again.";
    }
}

function showGarmin({ state, total, lastSyncedAt }) {
    byId("garmin-state").textContent = state === "NO_KEY" ? "Not connected"
        : `Connected, ${format.count(total)} activities${lastSyncedAt ? `, last sync ${format.date(lastSyncedAt)}` : ""}`;
}

function editGear(gear) {
    editedGear = gear?.id ?? null;
    gearForm.reset();
    byId("gear-form-title").textContent = gear ? `Change ${gear.name}` : "Add gear";
    byId("cancel").hidden = !gear;
    if (!gear) return;
    gearForm.elements.name.value = gear.name;
    for (const box of gearForm.elements.categories) box.checked = gear.categories.includes(box.value);
    gearForm.elements.name.focus();
}

function toGear({ gear, days, distanceMeters, climbMeters, seconds }) {
    const item = element("li");
    const row = element("div", "row");
    const change = element("button", "push", "Change");
    const remove = element("button", "", "Delete");
    change.type = remove.type = "button";
    change.addEventListener("click", () => editGear(gear));
    remove.addEventListener("click", () => {
        if (!confirm(`Delete “${gear.name}” and all your answers about it? You cannot undo this.`)) return;
        attempt(async () => {
            await send(`/api/gear/${gear.id}`, "DELETE");
            if (editedGear === gear.id) editGear(null);
            await loadGear();
        }, "Gear deleted.");
    });
    row.append(element("strong", "", gear.name), element("span", "muted", gear.categories.map(name => categoryNames[name]).join(", ")), change, remove);
    const facts = days === 0 ? "No confirmed days yet"
        : [dayCount(days), format.km(distanceMeters), `${format.meters(climbMeters)} up`, format.time(seconds)].join(" · ");
    item.append(row, element("div", "facts", facts));
    return item;
}

async function loadGear() {
    const list = await getJson("/api/gear");
    byId("gear").hidden = list.length === 0;
    byId("gear").replaceChildren(...list.map(toGear));
}

byId("name-form").addEventListener("submit", event => {
    event.preventDefault();
    attempt(() => send("/api/profile/name", "PUT", { firstName: event.target.elements.firstName.value }).then(() => undefined), "Name saved.");
});

byId("change-key").addEventListener("click", () => {
    byId("key-form").hidden = !byId("key-form").hidden;
    if (!byId("key-form").hidden) byId("key-form").elements.key.focus();
});

byId("key-form").addEventListener("submit", event => {
    event.preventDefault();
    const { key } = Object.fromEntries(new FormData(event.target));
    event.target.reset();
    attempt(async () => {
        const status = await send("/api/garmin/key", "PUT", { key });
        if (status.state !== "READY") return garminProblems[status.state];
        event.target.hidden = true;
        showGarmin(status);
    }, "Key saved.");
});

gearForm.addEventListener("submit", event => {
    event.preventDefault();
    const values = new FormData(gearForm);
    const gear = { name: values.get("name"), categories: values.getAll("categories") };
    attempt(async () => {
        if (gear.categories.length === 0) return "Choose at least one kind of activity.";
        await (editedGear === null ? send("/api/gear", "POST", gear) : send(`/api/gear/${editedGear}`, "PUT", gear));
        editGear(null);
        await loadGear();
    }, "Gear saved.");
});

function showWeather(allowed) {
    byId("weather-state").textContent = allowed ? "On" : "Off";
    byId("weather").hidden = false;
    byId("weather").textContent = allowed ? "Turn off" : "Turn on";
    byId("weather").onclick = () => attempt(async () => {
        await send("/api/profile/weather", "PUT", { allowed: !allowed });
        showWeather(!allowed);
    }, allowed ? "Weather is off." : "Weather is on. Open an activity to see it.");
}

function toPasskey({ id, name, createdAt, lastUsedAt }) {
    const item = element("li");
    const row = element("div", "row");
    const remove = element("button", "push", "Delete");
    remove.type = "button";
    remove.addEventListener("click", () => {
        if (!confirm(`Delete the passkey “${name}”? You can still sign in with your password.`)) return;
        attempt(async () => {
            await send(`/api/passkeys/${id}`, "DELETE");
            await loadPasskeys();
        }, "Passkey deleted. You can also delete it in the settings of your device.");
    });
    row.append(element("strong", "", name),
        element("span", "muted", `Added ${format.date(createdAt)}, last used ${format.date(lastUsedAt)}`), remove);
    item.append(row);
    return item;
}

async function loadPasskeys() {
    const list = await getJson("/api/passkeys");
    byId("passkeys").hidden = list.length === 0;
    byId("passkeys").replaceChildren(...list.map(toPasskey));
}

byId("add-passkey").addEventListener("click", () => attempt(async () => {
    if (!canUsePasskeys()) return "This browser cannot do this. Update it, or use another one.";
    try {
        await addPasskey();
    } catch (error) {
        const problem = passkeyProblem(error);
        if (problem) return problem;
        throw error;
    }
    await loadPasskeys();
}, "Done. Next time, you can sign in without a password."));

byId("cancel").addEventListener("click", () => editGear(null));

byId("signout").addEventListener("click", () => attempt(async () => {
    await send("/api/signout", "POST");
    location.replace("welcome.html");
}));

drawScenery("ALL");
attempt(async () => {
    const [profile, garmin, weather] = await Promise.all([getJson("/api/profile"), getJson("/api/garmin/status"), getJson("/api/profile/weather"), loadGear(), loadPasskeys()]);
    showWeather(weather.allowed);
    byId("name-form").elements.firstName.value = profile.firstName ?? "";
    byId("email").textContent = profile.email;
    showGarmin(garmin);
});
