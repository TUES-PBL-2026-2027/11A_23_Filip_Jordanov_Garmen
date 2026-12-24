// The map of one activity. It uses Leaflet from the vendor folder.

/** The line of skiing has two directions. Other sports have one line. */
const lineNames = {
    ALPINE: { DOWN: "Runs", UP: "Lifts", NONE: "Other" },
    BACKCOUNTRY: { DOWN: "Descents", UP: "Climbs", NONE: "Other" }
};
// Bright colors with a dark edge show on a satellite picture, and differ from the colors of the ski runs.
const lineStyles = {
    DOWN: { color: "#ff3ea5" },
    UP: { color: "#ffd60a", dashArray: "8 7" },
    NONE: { color: "#ffffff" }
};
const endColors = { Finish: "#111827", Start: "#15803d" };
const routeProblems = {
    NONE: "This activity has no recorded route, for example indoor sport.",
    NOT_SAVED: "Kinora has no route for this file yet. Import the same file again to add it.",
    UNAVAILABLE: "The route is not available now. Try again later."
};

const osm = '&copy; <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener">OpenStreetMap</a> contributors';

/** The pictures under the route. maxNativeZoom is the most detail that a service has. */
const backgrounds = {
    Satellite: ["https://tiles.maps.eox.at/wmts/1.0.0/s2cloudless-2025_3857/default/GoogleMapsCompatible/{z}/{y}/{x}.jpg",
        { maxNativeZoom: 14, attribution: '<a href="https://cloudless.eox.at" target="_blank" rel="noopener">EOxCloudless</a> by EOX IT Services GmbH (Contains modified Copernicus Sentinel data 2025)' }],
    Terrain: ["https://{s}.tile.opentopomap.org/{z}/{x}/{y}.png",
        { maxNativeZoom: 17, attribution: `${osm}, SRTM | &copy; <a href="https://opentopomap.org" target="_blank" rel="noopener">OpenTopoMap</a> (CC-BY-SA)` }],
    Streets: ["https://tile.openstreetmap.org/{z}/{x}/{y}.png", { maxNativeZoom: 19, attribution: osm }]
};

/** Marked ways from Waymarked Trails. Its terms allow open-source apps that earn no money. */
const trails = { slopes: "Ski runs", mtb: "MTB trails", cycling: "Cycle routes", hiking: "Hiking trails" };

/** The trails that fit an activity. The first one shows at the start. */
function trailsFor(category, type) {
    if (category === "ALPINE" || category === "BACKCOUNTRY") return ["slopes"];
    if (category === "CYCLING") return /mountain|mtb|enduro|downhill/.test(type) ? ["mtb", "cycling"] : ["cycling", "mtb"];
    return /hik|walk|run|mountaineering|rucking/.test(type) ? ["hiking"] : [];
}

let routeMap;

function toggleButton(text, pressed) {
    const button = element("button", "", text);
    button.type = "button";
    button.setAttribute("aria-pressed", pressed);
    return button;
}

/** Shows the pictures and the buttons that choose them. The browser remembers the last background. */
function addBackground(category, type) {
    const layer = ([address, options], order) => L.tileLayer(address, { maxZoom: 18, zIndex: order, ...options });
    let saved = localStorage.getItem("mapBackground");
    let name = Object.hasOwn(backgrounds, saved) ? saved : "Satellite";
    let shown = layer(backgrounds[name], 1).addTo(routeMap);

    const choices = element("div", "choices");
    for (const other of Object.keys(backgrounds)) {
        const button = toggleButton(other, other === name);
        button.addEventListener("click", () => {
            shown.remove();
            shown = layer(backgrounds[other], 1).addTo(routeMap);
            localStorage.setItem("mapBackground", other);
            for (const each of choices.children) each.setAttribute("aria-pressed", each === button);
        });
        choices.append(button);
    }

    const overlays = element("div", "choices");
    trailsFor(category, type).forEach((kind, index) => {
        const overlay = layer([`https://tile.waymarkedtrails.org/${kind}/{z}/{x}/{y}.png`, {
            maxNativeZoom: 17,
            attribution: `${osm}, <a href="https://${kind}.waymarkedtrails.org" target="_blank" rel="noopener">Waymarked Trails</a> (CC BY-SA)`
        }], 2);
        if (index === 0) overlay.addTo(routeMap);
        const button = toggleButton(trails[kind], index === 0);
        button.addEventListener("click", () => {
            const show = !routeMap.hasLayer(overlay);
            if (show) overlay.addTo(routeMap);
            else overlay.remove();
            button.setAttribute("aria-pressed", show);
        });
        overlays.append(button);
    });
    byId("map-choices").replaceChildren(choices, overlays);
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

    // All dark edges come first, so that no edge covers another line.
    for (const { points } of parts) {
        L.polyline(points, { color: "#111827", weight: 7, opacity: 0.8, interactive: false }).addTo(routeMap);
    }
    const lines = parts.map(({ direction, points }) =>
        L.polyline(points, { ...lineStyles[names ? direction : "DOWN"], weight: 4, opacity: 1, interactive: false }).addTo(routeMap));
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

async function showMap(url, category, type) {
    try {
        const { state, parts, background } = await getJson(`${url}/route`);
        const ready = state === "READY";
        byId("map-text").textContent = ready ? "" : routeProblems[state];
        byId("map-text").hidden = ready;
        byId("map-import").hidden = state !== "NOT_SAVED";
        byId("map-box").hidden = byId("map-legend").hidden = !ready;
        byId("map-consent").hidden = !ready || background;
        if (!ready) return;
        drawRoute(parts, category);
        if (background) addBackground(category, type);
    } catch (error) {
        console.error(error);
        byId("map-text").hidden = false;
        byId("map-text").textContent = routeProblems.UNAVAILABLE;
    }
    byId("map-on").addEventListener("click", async () => {
        try {
            await send("/api/profile/map", "PUT", { allowed: true });
            addBackground(category, type);
            byId("map-consent").hidden = true;
        } catch (error) {
            console.error(error);
            byId("map-consent-problem").textContent = "This did not work. Try again.";
        }
    });
}
