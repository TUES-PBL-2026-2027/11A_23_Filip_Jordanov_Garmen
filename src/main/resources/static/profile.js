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

/** Shows a setting in words, and sets its switch. */
function showSwitch(state, button, allowed) {
    state.textContent = allowed ? "On" : "Off";
    state.classList.toggle("on", allowed);
    button.setAttribute("aria-checked", allowed);
    button.hidden = false;
}

function showWeather(allowed) {
    showSwitch(byId("weather-state"), byId("weather"), allowed);
    byId("weather").onclick = () => attempt(async () => {
        await send("/api/profile/weather", "PUT", { allowed: !allowed });
        showWeather(!allowed);
    }, allowed ? "Weather is off." : "Weather is on. Open an activity to see it.");
}

function showMapPermission(allowed) {
    showSwitch(byId("map-state"), byId("map-toggle"), allowed);
    byId("map-toggle").onclick = () => attempt(async () => {
        await send("/api/profile/map", "PUT", { allowed: !allowed });
        showMapPermission(!allowed);
    }, allowed ? "The map pictures are off." : "The map pictures are on. Open an activity to see them.");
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

/** After a check, or a sign-in with a passkey, Kinora does not ask for the password for some minutes. */
async function loadProtection() {
    const { hasRecoveryCode, needsPassword } = await getJson("/api/protection");
    byId("code-state").textContent = hasRecoveryCode ? "You have one" : "You have none. Create one now.";
    for (const label of document.querySelectorAll(".again")) {
        label.hidden = !needsPassword;
        label.querySelector("input").disabled = !needsPassword;
    }
}

/** Sends a form that needs the password. The action runs only when the server accepted it. */
function onProtectedSubmit(id, path, done, action) {
    byId(id).addEventListener("submit", event => {
        event.preventDefault();
        const form = event.target;
        const values = Object.fromEntries(new FormData(form));
        const button = form.querySelector("button");
        if (id === "delete-form" && !confirm("Delete your account and all its data? You cannot undo this.")) return;
        button.disabled = true;
        attempt(async () => {
            const { result, recoveryCode } = await send(`/api/protection/${path}`, "POST", values);
            if (path !== "delete-account" || result !== "DONE") await loadProtection();
            if (result === "WRONG") return "The password is wrong.";
            if (result !== "DONE") return protectionProblems[result];
            form.reset();
            return action(form, recoveryCode);
        }, done).finally(() => {
            button.disabled = false;
            message.scrollIntoView({ block: "center" });
        });
    });
}

for (const button of document.querySelectorAll("[data-opens]")) {
    button.addEventListener("click", () => {
        const form = byId(button.dataset.opens);
        form.hidden = !form.hidden;
        if (!form.hidden) form.querySelector("input:enabled")?.focus();
    });
}

onProtectedSubmit("passkey-form", "confirm", "Done. Next time, you can sign in without a password.", async () => {
    if (!canUsePasskeys()) return "This browser cannot do this. Update it, or use another one.";
    try {
        await addPasskey();
    } catch (error) {
        const problem = passkeyProblem(error);
        if (problem) return problem;
        throw error;
    }
    await loadPasskeys();
});

onProtectedSubmit("code-form", "recovery-code", "Save your new code now.", (form, code) => {
    form.hidden = true;
    showCode(byId("code"), code);
});

onProtectedSubmit("password-form", "password", "Password saved. Other devices are signed out.", form => { form.hidden = true; });

onProtectedSubmit("delete-form", "delete-account", "", () => location.replace("welcome.html"));

byId("cancel").addEventListener("click", () => editGear(null));

byId("signout").addEventListener("click", () => attempt(async () => {
    await send("/api/signout", "POST");
    location.replace("welcome.html");
}));

drawScenery("ALL");
attempt(async () => {
    const [profile, garmin, weather, map] = await Promise.all([getJson("/api/profile"), getJson("/api/garmin/status"),
        getJson("/api/profile/weather"), getJson("/api/profile/map"), loadGear(), loadPasskeys(), loadProtection()]);
    showWeather(weather.allowed);
    showMapPermission(map.allowed);
    byId("name-form").elements.firstName.value = profile.firstName ?? "";
    byId("email").textContent = profile.email;
    showGarmin(garmin);
});
