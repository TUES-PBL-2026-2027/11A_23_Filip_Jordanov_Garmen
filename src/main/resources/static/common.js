// Small helpers for all pages.

const byId = id => document.getElementById(id);

/** Reads JSON. Without a sign-in, it opens the welcome page. */
async function getJson(url, options) {
    const response = await fetch(url, options);
    if (response.status === 401 && !location.pathname.endsWith("/welcome.html")) {
        location.replace("welcome.html");
        return new Promise(() => {}); // the page is closing
    }
    if (!response.ok) throw Object.assign(new Error(`${url}: ${response.status}`), { status: response.status });
    return response.status === 204 ? null : response.json();
}

/** Sends a change, or a file as it is. The token from the cookie proves that the request comes from this page. */
function send(url, method, body) {
    const token = document.cookie.match(/(?:^|; )XSRF-TOKEN=([^;]*)/)?.[1] ?? "";
    return getJson(url, {
        method,
        headers: { "Content-Type": body instanceof Blob ? "application/octet-stream" : "application/json", "X-XSRF-TOKEN": decodeURIComponent(token) },
        body: body === undefined || body instanceof Blob ? body : JSON.stringify(body)
    });
}

/** A passkey needs a browser that can use the face, the fingerprint, or the PIN of the device. */
const canUsePasskeys = () => "parseCreationOptionsFromJSON" in (window.PublicKeyCredential ?? {});

/** The device creates a secret key and keeps it. Kinora gets only the public key. */
async function addPasskey() {
    const options = await send("/api/passkeys/options", "POST");
    const publicKey = PublicKeyCredential.parseCreationOptionsFromJSON(options);
    await send("/api/passkeys", "POST", await navigator.credentials.create({ publicKey }));
}

async function signInWithPasskey(remember) {
    const options = await send("/api/signin/passkey/options", "POST");
    const publicKey = PublicKeyCredential.parseRequestOptionsFromJSON(options);
    await send(`/api/signin/passkey?remember=${remember}`, "POST", await navigator.credentials.get({ publicKey }));
}

/** The text for a problem that the user can understand, or nothing. */
const passkeyProblem = error => ({
    NotAllowedError: "The device stopped the check. Try again.",
    InvalidStateError: "This device already has a passkey for your account.",
    SecurityError: "Passkeys do not work on this address."
})[error.name];

const protectionProblems = {
    WRONG_LENGTH: "Use a password with 8 to 72 characters.",
    TOO_MANY: "Too many wrong attempts. Wait 15 minutes, then try again."
};

/** Shows a new recovery code. Kinora cannot show it again. */
function showCode(box, code) {
    const copy = element("button", "", "Copy");
    copy.type = "button";
    copy.addEventListener("click", async () => {
        try {
            await navigator.clipboard.writeText(code);
            copy.textContent = "Copied";
        } catch {
            copy.textContent = "Select the code and copy it";
        }
    });
    const row = element("div", "row spaced");
    row.append(element("code", "code", code), copy);
    box.replaceChildren(row, element("p", "small", "If you forget your password, this code sets a new one. Save it in a safe place, not in Kinora. You see it only now, and it works once."));
}

const garminProblems = {
    NO_KEY: "Import your files, or add your Garmin API key in your profile.",
    KEY_REJECTED: "This Garmin key did not work. Check that you copied all of it, or create a new one.",
    RATE_LIMITED: "Garmin received too many requests. Wait a few minutes, then try again.",
    UNAVAILABLE: "Garmin did not send usable data. Try again later."
};
const categoryNames = { ALPINE: "Alpine", BACKCOUNTRY: "Backcountry", CYCLING: "Cycling", OTHER: "Other" };
const sourceNames = { GARMIN: "Garmin", FILE: "File" };
const dayCount = days => `${days} ${days === 1 ? "day" : "days"}`;

const whole = new Intl.NumberFormat("en-GB", { maximumFractionDigits: 0 });
const oneDecimal = new Intl.NumberFormat("en-GB", { minimumFractionDigits: 1, maximumFractionDigits: 1 });

const format = {
    text: value => value,
    count: value => whole.format(value),
    degrees: value => String(Math.round(value) || 0).replace("-", "−"),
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
const units = { COUNT: format.count, METERS: format.meters, DISTANCE: format.km, SPEED: format.speed, TIME: format.time, HEART_RATE: format.heartRate };

/** The link remembers the tab, the season, and the source, for the previous, next, and back links. */
const activityUrl = (id, { sport, period, source, tab } = {}) =>
    `activity.html?${new URLSearchParams({ id, sport: sport ?? "ALL", period: period || "all", ...(source && { source }), ...(tab && { tab }) })}`;

/** A list of numbers with their names, for dl elements. */
function figure(label, value) {
    const box = element("div");
    box.append(element("dt", "", label), element("dd", "", value));
    return box;
}

/** The best three activities. Each place has its own row, and the first one is the biggest. */
function places(unit, best, from) {
    const list = element("ol", "places");
    list.append(...best.map(({ value, activityId, activityName, type, day }, index) => {
        const row = element("li");
        const link = element("a");
        link.href = activityUrl(activityId, from);
        const result = element("span", "result");
        result.append(element("strong", "", units[unit](value)),
            element("span", "where", `${activityName ?? format.type(type)}, ${format.date(day)}`));
        link.append(element("span", "medal", index + 1), result);
        row.append(link);
        return row;
    }));
    return list;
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
