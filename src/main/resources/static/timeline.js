// Draws the main chart: one column per day, week or month. Java calculates the numbers.

const measures = {
    distance: { text: "Distance", key: "distanceMeters", show: format.km },
    time: { text: "Time", key: "seconds", show: value => `${oneDecimal.format(value / 3600)} h` },
    climb: { text: "Climbed", key: "climbMeters", show: format.meters },
    descent: { text: "Descended", key: "descentMeters", show: format.meters }
};

const dateText = (date, options) => new Date(`${date}T00:00`).toLocaleDateString("en-GB", options);


function barTitle(bar, step) {
    if (step === "MONTH") return dateText(bar.start, { month: "long", year: "numeric" });
    const day = dateText(bar.start, { weekday: step === "DAY" ? "long" : undefined, day: "numeric", month: "long", year: "numeric" });
    return step === "WEEK" ? `Week of ${day}` : day;
}

function toColumn(bar, { step, measure, highest, showYear }) {
    const { key, show: text } = measures[measure];
    const total = bar.parts.reduce((sum, part) => sum + part[key], 0);
    const column = element("button", "column");
    column.type = "button";
    column.disabled = bar.activities.length === 0;
    column.setAttribute("aria-label", `${barTitle(bar, step)}: ${text(total)}, ${dayCount(bar.days)}`);

    const stack = element("span", "stack");
    for (const part of bar.parts.filter(part => part[key] > 0)) {
        const piece = element("span", `piece ${part.category}`);
        piece.style.height = `${part[key] / highest * 100}%`;
        stack.prepend(piece);
    }
    stack.prepend(element("span", "value", bar.activities.length ? text(total) : ""));

    const date = element("span", "date");
    date.append(element("strong", "", dateText(bar.start, step === "MONTH" ? { month: "short" } : { day: "numeric", month: "short" })),
        element("span", "", step === "DAY" ? dateText(bar.start, { weekday: "short" }) : bar.days ? dayCount(bar.days) : "–"),
        element("span", "year", showYear ? bar.start.slice(0, 4) : ""));
    column.append(stack, date);
    return column;
}

/** Shows everything that belongs to the chosen column. */
function showBar(bar, step) {
    byId("bar-title").textContent = barTitle(bar, step);
    byId("bar-count").textContent = step === "DAY" ? "" : dayCount(bar.days);
    byId("bar-activities").replaceChildren(...bar.activities.map(activity => {
        const item = element("li");
        const link = element("a");
        link.href = activityUrl(activity.id, filters);
        const start = new Date(activity.startedLocal);
        const time = start.toLocaleTimeString("en-GB", { hour: "2-digit", minute: "2-digit" });
        const name = element("span", "what");
        name.append(element("strong", "", activity.name ?? "Activity"), element("span", "", format.type(activity.type)));
        const facts = [
            show(activity.distanceMeters, format.km),
            format.time(activity.durationSeconds),
            activity.category === "ALPINE" ? activity.runs && `${activity.runs} ${activity.runs === 1 ? "run" : "runs"}`
                : activity.ascentMeters && `${format.meters(activity.ascentMeters)} up`
        ].filter(Boolean);
        link.append(element("span", `swatch ${activity.category}`),
            element("span", "when", step === "DAY" ? time : start.toLocaleDateString("en-GB", { weekday: "short", day: "numeric", month: "short" })),
            name, element("span", "facts", facts.join(" · ")));
        item.append(link);
        return item;
    }));
}

function drawTimeline({ step, bars }, measure) {
    const { key } = measures[measure];
    const highest = Math.max(1, ...bars.map(bar => bar.parts.reduce((sum, part) => sum + part[key], 0)));
    const columns = bars.map((bar, index) => toColumn(bar, {
        step, measure, highest, showYear: index === 0 || bars[index - 1].start.slice(0, 4) !== bar.start.slice(0, 4)
    }));
    const select = index => {
        columns.forEach((column, i) => column.setAttribute("aria-pressed", i === index));
        showBar(bars[index], step);
        byId("bar-details").hidden = false;
    };
    columns.forEach((column, index) => column.addEventListener("click", () => select(index)));
    byId("columns").replaceChildren(...columns);
    byId("bar-details").hidden = true; // the list opens when the user chooses a column
    byId("columns").scrollLeft = byId("columns").scrollWidth; // start with the newest
}
