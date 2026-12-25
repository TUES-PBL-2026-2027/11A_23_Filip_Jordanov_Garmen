// Shows the training week, the goal, and the plan. Java calculates all of it.

const goalForm = byId("goal-form");
const effortTexts = { THRESHOLD: "Threshold", LONG: "Long and easy", HARD: "Hard", TEST: "Test", REST: "Rest" };
const readinessTexts = { TIRED: "Tired", READY: "Ready", FRESH: "Fresh", RESTED: "Start gently" };

/** Today where the user is, as 2026-12-24. */
const localToday = () => new Date().toLocaleDateString("sv-SE");

function toDay({ date, activities, suggestion }) {
    const item = element("li", date === localToday() ? "today" : "");
    item.append(element("strong", "", dateText(date, { weekday: "short", day: "numeric" })));
    for (const activity of activities) {
        const link = element("a", "", `${format.type(activity.type)} · ${format.time(activity.seconds)}`);
        link.href = activityUrl(activity.id);
        link.prepend(element("span", `swatch ${activity.category}`));
        item.append(link);
    }
    if (suggestion && suggestion.effort !== "REST") {
        item.classList.add("suggested");
        item.append(element("span", `effort ${suggestion.effort}`, effortTexts[suggestion.effort]),
            element("span", "muted", suggestion.what));
    } else if (activities.length === 0) {
        item.classList.add("rest");
        item.append(element("span", "muted", "Rest"));
    }
    return item;
}

/** The week at a glance on a phone: one small column per day, with a dot per activity. The list says the rest. */
function toStripDay({ date, activities, suggestion }) {
    const item = element("li", date === localToday() ? "today" : "");
    item.append(element("span", "muted", dateText(date, { weekday: "narrow" })),
        element("strong", "", dateText(date, { day: "numeric" })));
    const dots = element("span", "strip-dots");
    dots.append(...activities.map(activity => element("span", `swatch ${activity.category}`)));
    if (activities.length === 0 && suggestion && suggestion.effort !== "REST") {
        dots.append(element("span", `ahead ${suggestion.effort}`));
    }
    item.append(dots);
    return item;
}

function toRecord({ title, unit, value, activityId, type, allTime }) {
    const item = element("li");
    const link = element("a");
    link.href = activityUrl(activityId);
    link.append(element("span", "small", `${title} this week`), element("strong", "", units[unit](value)),
        element("span", "small", allTime ? `Your best ${format.type(type).toLowerCase()} so far` : format.type(type)));
    item.append(link);
    return item;
}

function showGoal(goal) {
    byId("goal-delete").hidden = !goal;
    byId("goal-summary").textContent = goal ? "Change the goal" : "Set a goal";
    if (!goal) {
        byId("goal").replaceChildren(element("p", "", "Choose what you want to reach. Kinora estimates how far you are and plans your week."));
        return;
    }
    const { target, weeksLeft, best, usualMinutes, reached } = goal;
    for (const name of ["climbMeters", "minutes", "due"]) goalForm.elements[name].value = target[name];
    const title = element("p", "big", `${format.meters(target.climbMeters)} in under ${target.minutes} min`);
    const lines = [`Until ${format.date(target.due)}: ${weeksLeft} ${weeksLeft === 1 ? "week" : "weeks"} left.`];
    if (best) {
        const minutes = Math.round(best.goalMinutes);
        lines.push(`Estimate now: about ${minutes} min, from your fastest climb of the last 90 days (${format.date(best.day)}).`);
        lines.push(reached ? "You reached it." : minutes <= target.minutes
            ? "You were fast enough before. Do it again to reach the goal."
            : `You need ${minutes - target.minutes} min less.`);
    } else {
        lines.push("No estimate yet. It needs a ski tour with at least 300 m of climbing in the last 90 days.");
    }
    if (usualMinutes) lines.push(`Your usual speed would need about ${Math.round(usualMinutes)} min.`);
    byId("goal").replaceChildren(title, ...lines.map(line => element("p", "", line)));
}

function toSession({ title, what, done }) {
    const item = element("li", done ? "done" : "");
    item.append(element("strong", "", `${done ? "✓ " : ""}${title}`), element("span", "", what));
    if (done) {
        const link = element("a", "small", `Done: ${format.type(done.type)}, ${format.time(done.seconds)}`);
        link.href = activityUrl(done.id);
        item.append(link);
    }
    return item;
}

function showReadiness(readiness) {
    byId("readiness").hidden = !readiness;
    if (!readiness) return;
    const { state, advice, fitness, fatigue } = readiness;
    byId("readiness-state").textContent = readinessTexts[state];
    byId("readiness-state").dataset.state = state;
    byId("readiness-advice").textContent = advice;
    byId("readiness-fitness").textContent = format.count(fitness);
    byId("readiness-fatigue").textContent = format.count(fatigue);
}

function showTraining({ monday, days, week, lastWeek, records, goal, plan, lightWeek, readiness }) {
    byId("week-dates").textContent = `${dateText(monday, { day: "numeric", month: "short" })} – ${dateText(days[6].date, { day: "numeric", month: "short" })}`;
    showReadiness(readiness);
    byId("week-strip").replaceChildren(...days.map(toStripDay));
    byId("week-totals").replaceChildren(...[
        ["training days", format.count(week.days), format.count(lastWeek.days)],
        ["active", format.time(week.seconds), format.time(lastWeek.seconds)],
        ["climbed", format.meters(week.climbMeters), format.meters(lastWeek.climbMeters)],
        ["moved", format.km(week.distanceMeters), format.km(lastWeek.distanceMeters)]
    ].map(([label, value, before]) => {
        const box = figure(label, value);
        box.prepend(element("dd", "before", `last week ${before}`));
        return box;
    }));
    byId("week-days").replaceChildren(...days.map(toDay));
    byId("week-records").replaceChildren(...records.map(toRecord));
    showGoal(goal);
    byId("plan-box").hidden = plan.length === 0;
    byId("plan").replaceChildren(...plan.map(toSession));
    byId("plan-note").textContent = `${lightWeek ? "A lighter week. " : ""}On skis, or uphill on foot without snow. A long enough activity ticks off the long session. Your other training days tick off the rest.`;
    byId("week-band").hidden = false;
}

async function loadTraining() {
    try {
        showTraining(await getJson(`/api/training?today=${localToday()}&open=${new Date().getHours() < 18}`));
    } catch (error) {
        console.error(error);
        message.textContent = "The app could not load your training week.";
    }
}

goalForm.addEventListener("submit", async event => {
    event.preventDefault();
    const { climbMeters, minutes, due } = goalForm.elements;
    try {
        await send("/api/training/goal", "PUT", {
            climbMeters: Number(climbMeters.value), minutes: Number(minutes.value), due: due.value, created: localToday()
        });
        byId("goal-edit").open = false;
        await loadTraining();
    } catch (error) {
        console.error(error);
        message.textContent = "The goal was not saved. Choose a date after today.";
    }
});

byId("goal-delete").addEventListener("click", async () => {
    await send("/api/training/goal", "DELETE");
    byId("goal-edit").open = false;
    await loadTraining();
});

// The next 31 March, the end of the ski season.
const now = new Date();
goalForm.elements.due.value = `${now.getFullYear() + (now.getMonth() > 1 ? 1 : 0)}-03-31`;
goalForm.elements.due.min = localToday();
