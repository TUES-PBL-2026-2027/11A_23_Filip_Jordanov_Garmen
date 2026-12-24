// Small helpers for both pages.

async function getJson(url, options) {
    const response = await fetch(url, options);
    if (!response.ok) throw new Error(`${url}: ${response.status}`);
    return response.json();
}

const whole = new Intl.NumberFormat("en-GB", { maximumFractionDigits: 0 });
const oneDecimal = new Intl.NumberFormat("en-GB", { minimumFractionDigits: 1, maximumFractionDigits: 1 });

const format = {
    text: value => value,
    count: value => whole.format(value),
    meters: value => `${whole.format(value)} m`,
    km: value => `${(value < 1e6 ? oneDecimal : whole).format(value / 1000)} km`,
    speed: value => `${oneDecimal.format(value * 3.6)} km/h`,
    heartRate: value => `${whole.format(value)} bpm`,
    type: value => {
        const text = value.replace(/_v\d+$/, "").replaceAll("_", " ");
        return text[0].toUpperCase() + text.slice(1);
    },
    date: value => new Date(value).toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" }),
    time: seconds => {
        const minutes = Math.round(seconds / 60);
        return minutes < 60 ? `${minutes} min` : `${whole.format(Math.floor(minutes / 60))} h ${minutes % 60} min`;
    }
};

/** Formats a value by the unit that Java sends. */
const units = { COUNT: format.count, METERS: format.meters, DISTANCE: format.km, SPEED: format.speed, TIME: format.time };

const activityUrl = id => `activity.html?id=${encodeURIComponent(id)}`;

/** A list of numbers with their names, for dl elements. */
function figure(label, value) {
    const box = element("div");
    box.append(element("dt", "", label), element("dd", "", value));
    return box;
}

/** Shows a dash when Garmin did not send the value. */
function show(value, formatter) {
    return value === null || value === undefined ? "–" : formatter(value);
}

function element(tag, className, text) {
    const result = document.createElement(tag);
    if (className) result.className = className;
    if (text !== undefined) result.textContent = text;
    return result;
}

/** Fills a table body. Each row is a list of texts or elements. Columns from firstNumber on are numbers. */
function fillTable(table, rows, firstNumber) {
    table.tBodies[0].replaceChildren(...rows.map(cells => {
        const row = element("tr");
        cells.forEach((content, index) => {
            const cell = element("td", index >= firstNumber ? "number" : "");
            cell.append(content);
            row.append(cell);
        });
        return row;
    }));
}
