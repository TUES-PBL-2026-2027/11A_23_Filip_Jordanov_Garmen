const partNames = {
    SKI_RUN_SPLIT: "Ski runs",
    SKI_LIFT_SPLIT: "Lift rides",
    ASCENT_SPLIT: "Climbs",
    DESCENT_SPLIT: "Descents",
    TRANSITION: "Transitions"
};
const zoneNames = ["Zone 1, warm up", "Zone 2, easy", "Zone 3, aerobic", "Zone 4, threshold", "Zone 5, maximum"];

const rules = {
    ALPINE: "every alpine day counts",
    BACKCOUNTRY: "a backcountry day needs at least 100 m of climbing or height difference",
    CYCLING: "a bike day needs at least 5 km"
};

const toFigures = list => list.filter(([, value]) => value !== null)
    .map(([label, value, formatter]) => figure(label, formatter(value)));

function showFigures({ summary, activity }) {
    const { details } = activity;
    const alpine = summary.category === "ALPINE";
    byId("main-figures").replaceChildren(...toFigures([
        [alpine ? "skied, without lifts" : "distance", summary.distanceMeters, format.km],
        ["time", activity.durationSeconds, format.time],
        ["climbed", summary.ascentMeters, format.meters],
        [alpine ? "runs" : "descents", summary.runs, format.count],
        ["top speed", details.maxSpeed, format.speed]
    ]));
    byId("figures").replaceChildren(...toFigures([
        ["Distance with lifts", alpine ? activity.distanceMeters : null, format.km],
        ["Climb with lifts", alpine ? activity.elevationGainMeters : null, format.meters],
        ["Descent", details.elevationLossMeters, format.meters],
        ["Highest point", details.maxElevationMeters, format.meters],
        ["Lowest point", details.minElevationMeters, format.meters],
        ["Moving time", details.movingSeconds, format.time],
        ["Time with breaks", details.elapsedSeconds, format.time],
        ["Average speed", details.averageSpeed, format.speed],
        ["Average heart rate", activity.averageHeartRate, format.heartRate],
        ["Highest heart rate", activity.maxHeartRate, format.heartRate],
        ["Calories", activity.calories, format.count],
        ["Steps", details.steps, format.count],
        ["Training load", details.trainingLoad, format.count]
    ]));
}

function showDayChoice({ summary, activity }) {
    byId("day-card").hidden = summary.category === "OTHER";
    const reason = activity.dayChoice === null ? `Automatic rule: ${rules[summary.category]}.` : "This is your own choice.";
    byId("day-result").textContent = `${summary.counted ? "Yes, it counts." : "No, it does not count."} ${reason}`;
    for (const button of byId("day-choice").children) {
        button.setAttribute("aria-pressed", button.dataset.counts === String(activity.dayChoice));
    }
}

function showParts(splits) {
    const parts = splits.filter(split => partNames[split.type]);
    byId("parts-card").hidden = parts.length === 0;
    fillTable(byId("parts"), parts.map(split => [
        partNames[split.type],
        format.count(split.count),
        show(split.distanceMeters, format.km),
        show(split.durationSeconds, format.time),
        show(split.ascentMeters, format.meters),
        show(split.descentMeters, format.meters),
        show(split.maxSpeed, format.speed)
    ]), 1);
}

function showZones(zones) {
    const total = zones.reduce((sum, seconds) => sum + seconds, 0);
    byId("zones-card").hidden = total === 0;
    const longest = Math.max(...zones);
    byId("zones").replaceChildren(...zones.map((seconds, index) => {
        const row = element("div", "zone");
        const track = element("div", "track");
        const fill = element("div", "fill");
        fill.style.width = `${total ? 100 * seconds / longest : 0}%`;
        track.append(fill);
        row.append(element("span", "", zoneNames[index]), track,
            element("span", "number", `${format.time(seconds)}, ${total ? Math.round(100 * seconds / total) : 0}%`));
        return row;
    }));
}

const address = new URLSearchParams(location.search);
const id = address.get("id") ?? "";
const place = { sport: address.get("sport") ?? "ALL", period: address.get("period") ?? "all" };
const url = `/api/activities/${encodeURIComponent(id)}`;

function showName({ summary, activity }) {
    const name = summary.name ?? "Activity";
    document.title = `${name} – Kinora`;
    byId("name").textContent = name;
    byId("own-name").value = name;
    const start = new Date(summary.startedLocal).toLocaleString("en-GB", { dateStyle: "full", timeStyle: "short" });
    byId("about").replaceChildren(element("span", `swatch ${summary.category}`),
        [format.type(summary.type), start, activity.details.location, activity.ownName && `Garmin name: ${activity.name}`]
            .filter(Boolean).join(" · "));
}

function editName(open) {
    byId("name-form").hidden = !open;
    byId("name").parentElement.hidden = open;
    if (open) byId("own-name").select();
}

function showNeighbor(link, neighbor, text) {
    link.hidden = !neighbor;
    if (!neighbor) return;
    link.href = activityUrl(neighbor.id, place);
    link.textContent = text(format.date(neighbor.day));
    link.title = neighbor.name ?? "Activity";
}

/** Asks about each piece of gear. A second click on the same answer removes it. */
function showGear(gear) {
    const open = gear.filter(({ used }) => used === null).length;
    byId("gear-hint").replaceChildren(gear.length === 0 ? "You have no gear for this kind of activity. "
        : open ? `${open} without an answer. Kinora counts only what you confirm. ` : "You answered everything. ");
    const link = element("a", "", gear.length === 0 ? "Add gear" : "Change gear");
    link.href = "profile.html#gear-form";
    byId("gear-hint").append(link);
    byId("gear").hidden = gear.length === 0;
    byId("gear").replaceChildren(...gear.map(item => {
        const row = element("li", "row");
        const choices = element("div", "choices push");
        for (const [text, used] of [["Yes", true], ["No", false]]) {
            const button = element("button", "", text);
            button.type = "button";
            button.setAttribute("aria-pressed", item.used === used);
            button.setAttribute("aria-label", `${item.name}: ${text}`);
            button.addEventListener("click", async () => {
                const answer = item.used === used ? null : used;
                try {
                    await send(`${url}/gear/${item.id}`, "PUT", { used: answer });
                    showGear(gear.map(other => other === item ? { ...item, used: answer } : other));
                } catch (error) {
                    console.error(error);
                    byId("gear-hint").textContent = "The app could not save your answer. Try again.";
                }
            });
            choices.append(button);
        }
        row.append(element("strong", "", item.name), choices);
        if (item.used === null) row.insertBefore(element("span", "tag", "not answered"), choices);
        return row;
    }));
}

async function showActivity() {
    try {
        const page = await getJson(`${url}?sport=${encodeURIComponent(place.sport)}`);
        const { summary, activity } = page;
        drawScenery({ CYCLING: "CYCLING", OTHER: "ALL" }[summary.category] ?? "SKIING");
        showName(page);
        byId("rename").hidden = false;
        showNeighbor(byId("previous"), page.previous, day => `← ${day}`);
        showNeighbor(byId("next"), page.next, day => `${day} →`);
        showGear(page.gear);
        showFigures(page);
        showDayChoice(page);
        showParts(activity.splits);
        showZones(activity.details.heartRateZoneSeconds);
        byId("content").hidden = false;
    } catch (error) {
        console.error(error);
        byId("name").textContent = "Activity not found";
        byId("about").textContent = "Go back and choose another activity.";
    }
}

byId("day-choice").addEventListener("click", async event => {
    const button = event.target.closest("button");
    if (!button) return;
    try {
        showDayChoice(await send(`${url}/day`, "PUT", { counts: JSON.parse(button.dataset.counts) }));
    } catch (error) {
        console.error(error);
        byId("day-result").textContent = "The app could not save your choice. Try again.";
    }
});

byId("rename").addEventListener("click", () => editName(true));
byId("cancel").addEventListener("click", () => editName(false));

// An empty name brings back the name from Garmin.
byId("name-form").addEventListener("submit", async event => {
    event.preventDefault();
    try {
        showName(await send(`${url}/name`, "PUT", { name: byId("own-name").value }));
        editName(false);
    } catch (error) {
        console.error(error);
        byId("about").textContent = "The app could not save the name. Try again.";
    }
});

// The arrow keys open the previous and the next activity.
document.addEventListener("keydown", event => {
    if (event.target.matches("input") || event.altKey || event.ctrlKey || event.metaKey) return;
    const link = { ArrowLeft: byId("previous"), ArrowRight: byId("next") }[event.key];
    if (link && !link.hidden) link.click();
});

byId("back").href = `./?${new URLSearchParams(place)}`;

showActivity();
