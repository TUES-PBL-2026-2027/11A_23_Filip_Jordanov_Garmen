// The map of one activity. It uses Leaflet from the vendor folder.

/** The line of skiing has two directions. Other sports have one line. */
const lineNames = {
    ALPINE: { DOWN: "Runs", UP: "Lifts", NONE: "Other" },
    BACKCOUNTRY: { DOWN: "Descents", UP: "Climbs", NONE: "Other" }
};
const lineStyles = {
    DOWN: { color: "#1d4ed8" },
    UP: { color: "#c2410c", dashArray: "8 7" },
    NONE: { color: "#52525b" }
};
const endColors = { Finish: "#111827", Start: "#15803d" };
const routeProblems = {
    NONE: "This activity has no recorded route, for example indoor sport.",
    NOT_SAVED: "Kinora has no route for this file yet. Import the same file again to add it.",
    UNAVAILABLE: "The route is not available now. Try again later."
};

let routeMap;

function addBackground(tiles) {
    L.tileLayer(tiles, {
        maxZoom: 19,
        attribution: '&copy; <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener">OpenStreetMap</a> contributors'
    }).addTo(routeMap);
}

function legendItem(className, color, text) {
    const item = element("li");
    const sign = element("span", className);
    sign.style.color = color;
    item.append(sign, text);
    return item;
}

function drawRoute(parts, category) {
    const names = lineNames[category];
    // The mouse wheel zooms only after a click on the map, so that the page can scroll past it.
    routeMap = L.map("map", { scrollWheelZoom: false });
    routeMap.on("focus", () => routeMap.scrollWheelZoom.enable());
    routeMap.on("blur", () => routeMap.scrollWheelZoom.disable());
    L.control.scale({ imperial: false }).addTo(routeMap);

    const lines = parts.map(({ direction, points }) =>
        L.polyline(points, { ...lineStyles[names ? direction : "DOWN"], weight: 4, interactive: false }).addTo(routeMap));
    routeMap.fitBounds(L.featureGroup(lines).getBounds(), { padding: [24, 24] });

    // The start is smaller and on top, so both show when a tour ends where it began.
    const ends = [["Finish", parts.at(-1).points.at(-1), 9], ["Start", parts[0].points[0], 6]];
    for (const [name, point, radius] of ends) {
        L.circleMarker(point, { radius, color: "#fff", weight: 2, fillColor: endColors[name], fillOpacity: 1 })
            .bindTooltip(name).addTo(routeMap);
    }

    const kinds = names ? Object.keys(names).filter(kind => parts.some(part => part.direction === kind)) : [];
    byId("map-legend").replaceChildren(
        ...kinds.map(kind => legendItem(kind === "UP" ? "line dashed" : "line", lineStyles[kind].color, names[kind])),
        ...["Start", "Finish"].map(name => legendItem("dot", endColors[name], name)));
}

async function loadMap(url, category) {
    const { state, parts, tiles } = await getJson(`${url}/route`);
    const ready = state === "READY";
    byId("map-text").textContent = ready ? "" : routeProblems[state];
    byId("map-text").hidden = ready;
    byId("map-import").hidden = state !== "NOT_SAVED";
    byId("map").hidden = byId("map-legend").hidden = !ready;
    byId("map-consent").hidden = !ready || tiles !== null;
    if (!ready) return;
    drawRoute(parts, category);
    if (tiles) addBackground(tiles);
}

function showMap(url, category) {
    const fail = error => {
        console.error(error);
        byId("map-text").hidden = false;
        byId("map-text").textContent = routeProblems.UNAVAILABLE;
    };
    byId("map-on").addEventListener("click", async () => {
        try {
            await send("/api/profile/map", "PUT", { allowed: true });
            addBackground((await getJson(`${url}/route`)).tiles);
            byId("map-consent").hidden = true;
        } catch (error) {
            console.error(error);
            byId("map-consent-problem").textContent = "This did not work. Try again.";
        }
    });
    loadMap(url, category).catch(fail);
}
