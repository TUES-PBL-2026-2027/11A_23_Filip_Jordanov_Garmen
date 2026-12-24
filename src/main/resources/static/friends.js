// The friends page. Java ranks the group, the page only shows it.

const message = byId("message");
const problems = {
    WRONG_NICKNAME: "Use 2 to 20 letters, numbers, or spaces for the nickname.",
    NICKNAME_TAKEN: "Somebody in this group has that nickname. Choose another one.",
    WRONG_CODE: "No group has this code.",
    ALREADY_MEMBER: "You are in a group already.",
    FULL: "This group is full.",
    TOO_MANY: "Too many wrong codes. Wait 15 minutes, then try again."
};

/** One row per person, the best one first, with a bar that shows how far the others are. */
function showRanking(box, places, show) {
    const highest = Math.max(1, ...places.map(({ value }) => value));
    const list = element("ol", "standings");
    list.append(...places.map(({ place, nickname, me, value }) => {
        const row = element("li", `${me ? "me" : ""}${place === 1 ? " leader" : ""}`);
        const track = element("span", "track");
        track.append(element("span", "fill"));
        track.firstChild.style.width = `${value / highest * 100}%`;
        row.append(element("span", "place", place || "–"), element("strong", "", nickname), element("span", "push", show(value)), track);
        return row;
    }));
    box.replaceChildren(list);
}

function toPerson({ nickname, me, gold, silver, bronze, bestSeconds, bestClimbMeters }) {
    const item = element("li", me ? "me" : "");
    const medals = element("p", "medals", [[gold, "1st"], [silver, "2nd"], [bronze, "3rd"]]
        .map(([count, place]) => `${count} × ${place}`).join("   "));
    item.append(element("h3", "", me ? `${nickname} (you)` : nickname), medals,
        element("p", "small muted", `Best week: ${format.time(bestSeconds)} · ${format.meters(bestClimbMeters)} climbed`));
    return item;
}

async function load() {
    const race = await getJson("/api/race");
    byId("outside").hidden = race !== null;
    byId("inside").hidden = race === null;
    if (race === null) return;
    byId("code").textContent = race.code;
    byId("rule").textContent = `The ranking starts again every Monday. ${race.countsFiles ? "Synced and imported activities count." : "Only activities synced from Garmin count."} A friend's numbers change when they sync.`;
    byId("this-week-title").textContent = `This week, from ${format.date(race.monday)}`;
    showRanking(byId("time"), race.thisWeek.time, format.time);
    showRanking(byId("climb"), race.thisWeek.climb, format.meters);
    showRanking(byId("last-time"), race.lastWeek.time, format.time);
    showRanking(byId("last-climb"), race.lastWeek.climb, format.meters);
    byId("people").replaceChildren(...race.profiles.map(toPerson));
}

async function attempt(action) {
    message.textContent = "";
    try {
        await action();
    } catch (error) {
        console.error(error);
        message.textContent = "This did not work. Try again.";
    }
}

for (const [id, path] of [["join", "/api/race/join"], ["create", "/api/race/group"]]) {
    byId(id).addEventListener("submit", event => {
        event.preventDefault();
        const form = event.currentTarget;
        attempt(async () => {
            const { result } = await send(path, "POST", Object.fromEntries(new FormData(form)));
            if (result === "DONE") await load();
            else message.textContent = problems[result];
        });
    });
}

byId("copy").addEventListener("click", async event => {
    await navigator.clipboard.writeText(byId("code").textContent);
    event.target.textContent = "Copied";
});

byId("leave").addEventListener("click", () => {
    if (!confirm("Leave the group? Your friends will not see you any more.")) return;
    attempt(async () => {
        await send("/api/race", "DELETE");
        await load();
    });
});

drawScenery("FRIENDS");
attempt(async () => {
    await showNav(byId("sports"), { current: "FRIENDS" });
    await load();
});
