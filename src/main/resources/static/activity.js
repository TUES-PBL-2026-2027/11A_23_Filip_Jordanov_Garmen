const byId = id => document.getElementById(id);

const partNames = {
    SKI_RUN_SPLIT: "Ski runs",
    SKI_LIFT_SPLIT: "Lift rides",
    ASCENT_SPLIT: "Climbs",
    DESCENT_SPLIT: "Descents",
    TRANSITION: "Transitions"
};
const zoneNames = ["Zone 1, warm up", "Zone 2, easy", "Zone 3, aerobic", "Zone 4, threshold", "Zone 5, maximum"];

function showFigures({ summary, activity }) {
    const { details } = activity;
    const alpine = summary.category === "ALPINE";
    const figures = [
        [alpine ? "Skied, without lifts" : "Distance", summary.distanceMeters, format.km],
        ["Distance with lifts", alpine ? activity.distanceMeters : null, format.km],
        [alpine ? "Runs" : "Descents", summary.runs, format.count],
        ["Time", activity.durationSeconds, format.time],
        ["Moving time", details.movingSeconds, format.time],
        ["Time with breaks", details.elapsedSeconds, format.time],
        [alpine ? "Climb, with lifts" : "Climb", activity.elevationGainMeters, format.meters],
        ["Descent", details.elevationLossMeters, format.meters],
        ["Highest point", details.maxElevationMeters, format.meters],
        ["Lowest point", details.minElevationMeters, format.meters],
        ["Average speed", details.averageSpeed, format.speed],
        ["Top speed", details.maxSpeed, format.speed],
        ["Average heart rate", activity.averageHeartRate, format.heartRate],
        ["Highest heart rate", activity.maxHeartRate, format.heartRate],
        ["Calories", activity.calories, format.count],
        ["Steps", details.steps, format.count],
        ["Training load", details.trainingLoad, format.count]
    ];
    byId("figures").replaceChildren(...figures.filter(([, value]) => value !== null).map(([label, value, formatter]) => {
        const box = element("div");
        box.append(element("dt", "", label), element("dd", "", formatter(value)));
        return box;
    }));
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

async function showActivity() {
    const id = new URLSearchParams(location.search).get("id") ?? "";
    try {
        const page = await getJson(`/api/activities/${encodeURIComponent(id)}`);
        const { summary, activity } = page;
        const name = summary.name ?? "Activity";
        document.title = `${name} – Kinora`;
        byId("name").textContent = name;
        const start = new Date(summary.startedLocal).toLocaleString("en-GB", { dateStyle: "full", timeStyle: "short" });
        byId("about").append(element("span", `swatch ${summary.category}`),
            [format.type(summary.type), start, activity.details.location].filter(Boolean).join(" · "));
        showFigures(page);
        showParts(activity.splits);
        showZones(activity.details.heartRateZoneSeconds);
        byId("content").hidden = false;
    } catch (error) {
        console.error(error);
        byId("name").textContent = "Activity not found";
        byId("about").textContent = "Go back to the list and choose another activity.";
    }
}

showActivity();
