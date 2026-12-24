// The user's year, one slide at a time. Java does the counting.

const slideSeconds = 7;
const monthNames = ["January", "February", "March", "April", "May", "June", "July", "August", "September",
    "October", "November", "December"];
const dayNames = { MONDAY: "Monday", TUESDAY: "Tuesday", WEDNESDAY: "Wednesday", THURSDAY: "Thursday",
    FRIDAY: "Friday", SATURDAY: "Saturday", SUNDAY: "Sunday" };
const calm = matchMedia("(prefers-reduced-motion: reduce)");
const frame = document.querySelector(".story-frame");
let slides = [];
let current = 0;
let paused = calm.matches;
let timer;

const hours = seconds => Math.round(seconds / 3600);
const plural = (count, one, many = `${one}s`) => `${format.count(count)} ${count === 1 ? one : many}`;
const text = (tag, content, className) => element(tag, className, content);

/** A number that counts up from zero. */
function big(value, formatter = format.count) {
    const result = element("strong", "big", formatter(value));
    if (!calm.matches) {
        const start = performance.now();
        const step = now => {
            const part = Math.min(1, (now - start) / 900);
            result.textContent = formatter(part === 1 ? value : Math.round(value * (1 - (1 - part) ** 3)));
            if (part < 1) requestAnimationFrame(step);
        };
        requestAnimationFrame(step);
    }
    return result;
}

function rows(entries) {
    const list = element("ul", "story-list");
    list.append(...entries.map(([name, value, href]) => {
        const item = element("li");
        const label = href ? element("a", "", name) : element("span", "", name);
        if (href) label.href = href;
        item.append(label, element("strong", "", value));
        return item;
    }));
    return list;
}

function monthChart(values) {
    const most = Math.max(...values);
    const chart = element("ol", "month-chart");
    chart.append(...values.map((value, month) => {
        const item = element("li", value === most ? "top" : "");
        item.title = `${monthNames[month]}: ${format.time(value)}`;
        const bar = element("span", "bar");
        bar.style.height = `${most ? value / most * 100 : 0}%`;
        item.append(bar, element("span", "small", monthNames[month][0]));
        return item;
    }));
    return chart;
}

/** How this year compares with the year before. */
function change(now, before, year) {
    if (!before) return `Your first year here. ${year + 1} has something to beat.`;
    const difference = hours(now) - hours(before);
    return difference === 0 ? `Just as much as in ${year - 1}.`
        : `${plural(Math.abs(difference), "hour")} ${difference > 0 ? "more" : "less"} than in ${year - 1}.`;
}

function toSlides(review) {
    const { year, totals, before, monthSeconds, types, favouriteDay, streak, bests, snow, bike } = review;
    const unfinished = year === new Date().getFullYear() && new Date() < new Date(year, 11, 31);
    const best = monthSeconds.indexOf(Math.max(...monthSeconds));
    const result = [
        ["intro", () => [text("p", "Kinora presents"), text("h1", `Your ${year} in sport`, "big"),
            text("p", unfinished ? "The year so far." : "The whole year.")]],
        ["days", () => [text("p", "You were out on"), big(totals.days), text("h2", totals.days === 1 ? "day" : "days"),
            text("p", `${plural(totals.activities, "activity", "activities")} in total.`)]],
        ["time", () => [text("p", "You moved for"), big(hours(totals.seconds)), text("h2", hours(totals.seconds) === 1 ? "hour" : "hours"),
            text("p", change(totals.seconds, before?.seconds, year))]],
        ["distance", () => [text("p", "Without lifts, you covered"), big(totals.meters, format.km),
            text("p", "and climbed"), big(totals.ascentMeters, format.meters),
            text("p", totals.ascentMeters >= 8849
                ? `That is Everest from the sea, ${(totals.ascentMeters / 8849).toFixed(1)} times.`
                : `That is ${Math.round(totals.ascentMeters / 8849 * 100)}% of Everest from the sea.`)]],
        ["type", () => [text("p", "Your number one"), text("h2", format.type(types[0].type), "big"),
            rows(types.map((share, place) => [`${place + 1}. ${format.type(share.type)}`, format.time(share.seconds)]))]],
        ["month", () => [text("p", "Your biggest month"), text("h2", monthNames[best], "big"),
            monthChart(monthSeconds), text("p", `${format.time(monthSeconds[best])} of activity.`)]],
        ["streak", () => [text("p", "Your longest run of days in a row"), big(streak.days),
            text("h2", streak.days === 1 ? "day" : "days"),
            text("p", streak.days === 1 ? format.date(streak.from) : `${format.date(streak.from)} to ${format.date(streak.to)}`),
            text("p", `Your favourite day is ${dayNames[favouriteDay]}.`)]]
    ];
    if (snow) {
        result.push(["snow", () => [text("p", "On the snow"), big(snow.days), text("h2", snow.days === 1 ? "ski day" : "ski days"),
            rows([["Runs", format.count(snow.runs)], ["Skied down", format.meters(snow.descentMeters)],
                ["Climbed on skis", format.meters(snow.climbedMeters)]])]]);
    }
    if (bike) {
        result.push(["bike", () => [text("p", "On the bike"), big(bike.meters, format.km),
            rows([["Rides", format.count(bike.rides)], ["Climbed", format.meters(bike.ascentMeters)]])]]);
    }
    if (bests.length) {
        result.push(["bests", () => [text("h2", "Your best moments"),
            rows(bests.map(record => [`${record.title}, ${format.date(record.day)}`, units[record.unit](record.value),
                activityUrl(record.activityId)]))]]);
    }
    const summary = [["Active days", format.count(totals.days)], ["Time", `${format.count(hours(totals.seconds))} h`],
        ["Distance", format.km(totals.meters)], ["Climb", format.meters(totals.ascentMeters)],
        ["Number one", format.type(types[0].type)], ["Biggest month", monthNames[best]]];
    result.push(["end", () => {
        const save = element("button", "main", "Save as picture");
        save.type = "button";
        save.addEventListener("click", () => savePicture(year, summary));
        return [text("h2", `${year} in short`), rows(summary), save,
            text("p", "The picture has only these totals. No places and no name.", "small")];
    }]);
    return result;
}

function savePicture(year, summary) {
    const canvas = element("canvas");
    Object.assign(canvas, { width: 1080, height: 1350 });
    const draw = canvas.getContext("2d");
    const sky = draw.createLinearGradient(0, 0, 0, 1350);
    sky.addColorStop(0, "#132a5e");
    sky.addColorStop(1, "#0f6e74");
    draw.fillStyle = sky;
    draw.fillRect(0, 0, 1080, 1350);
    draw.fillStyle = "#ffffff22";
    draw.beginPath();
    [[0, 1350], [0, 1180], [260, 980], [470, 1150], [760, 900], [1080, 1190], [1080, 1350]]
        .forEach(([x, y]) => draw.lineTo(x, y));
    draw.fill();
    const write = (content, x, y, size, color = "#fff", weight = 700) => {
        draw.fillStyle = color;
        draw.font = `${weight} ${size}px system-ui, sans-serif`;
        draw.fillText(content, x, y, 1080 - x - 80);
    };
    write("Kinora", 80, 130, 44, "#ffd166");
    write(`My ${year} in sport`, 80, 230, 84);
    summary.forEach(([name, value], row) => {
        write(name, 80, 340 + row * 140, 36, "#b9d6e8", 500);
        write(value, 80, 405 + row * 140, 68);
    });
    const link = element("a");
    link.href = canvas.toDataURL("image/png");
    link.download = `kinora-${year}.png`;
    link.click();
}

function show(index) {
    current = Math.max(0, Math.min(slides.length - 1, index));
    const [look, content] = slides[current];
    const box = byId("slide");
    frame.dataset.look = look;
    box.replaceChildren(...content());
    box.style.animation = "none";
    void box.offsetWidth; // starts the entrance again
    box.style.animation = "";
    byId("place").textContent = `${current + 1} of ${slides.length}`;
    byId("back").disabled = current === 0;
    byId("next").textContent = current === slides.length - 1 ? "Again" : "Next";
    schedule();
}

/** Fills the bar of this slide, then moves on. The last slide stays. */
function schedule() {
    clearTimeout(timer);
    const moving = !paused && current < slides.length - 1;
    [...byId("progress").children].forEach((part, index) => {
        part.className = index < current || (index === current && !moving) ? "done" : "";
        if (index === current && moving) {
            void part.offsetWidth;
            part.className = "running";
        }
    });
    byId("pause").textContent = paused ? "Play" : "Pause";
    if (moving) timer = setTimeout(() => show(current + 1), slideSeconds * 1000);
}

const next = () => show(current === slides.length - 1 ? 0 : current + 1);
byId("next").addEventListener("click", next);
byId("back").addEventListener("click", () => show(current - 1));
byId("pause").addEventListener("click", () => {
    paused = !paused;
    schedule();
});
byId("slide").addEventListener("click", event => {
    if (!event.target.closest("a, button")) next();
});
addEventListener("keydown", event => {
    if (event.target.closest("select")) return;
    if (event.key === "ArrowRight") next();
    if (event.key === "ArrowLeft") show(current - 1);
});

async function load(year) {
    const review = await getJson(`/api/year${year ? `?year=${year}` : ""}`);
    if (!review.year) {
        byId("slide").replaceChildren(text("h2", "No year to show yet"),
            text("p", "Sync or import your activities first."));
        return;
    }
    byId("years").replaceChildren(...review.years.map(each => new Option(each, each, false, each === review.year)));
    byId("years").hidden = byId("pause").hidden = byId("steps").hidden = false;
    slides = toSlides(review);
    byId("progress").replaceChildren(...slides.map(() => element("span")));
    frame.style.setProperty("--slide-time", `${slideSeconds}s`);
    show(0);
}

const failed = () => byId("slide").replaceChildren(text("p", "The app could not load your year."));
byId("years").addEventListener("change", event => load(event.target.value).catch(failed));
load().catch(failed);
