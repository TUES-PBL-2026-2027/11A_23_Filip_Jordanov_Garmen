const byId = id => document.getElementById(id);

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

const id = new URLSearchParams(location.search).get("id") ?? "";
const url = `/api/activities/${encodeURIComponent(id)}`;

async function showActivity() {
    try {
        const page = await getJson(url);
        const { summary, activity } = page;
        const name = summary.name ?? "Activity";
        document.title = `${name} – Kinora`;
        document.body.dataset.sport = { CYCLING: "CYCLING", OTHER: "ALL" }[summary.category] ?? "SKIING";
        byId("name").textContent = name;
        const start = new Date(summary.startedLocal).toLocaleString("en-GB", { dateStyle: "full", timeStyle: "short" });
        byId("about").append(element("span", `swatch ${summary.category}`),
            [format.type(summary.type), start, activity.details.location].filter(Boolean).join(" · "));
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
        showDayChoice(await getJson(`${url}/day`, {
            method: "PUT",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ counts: JSON.parse(button.dataset.counts) })
        }));
    } catch (error) {
        console.error(error);
        byId("day-result").textContent = "The app could not save your choice. Try again.";
    }
});

// Go back to the same tab and season.
if (document.referrer.startsWith(`${location.origin}/?`)) byId("back").href = document.referrer;

showActivity();
