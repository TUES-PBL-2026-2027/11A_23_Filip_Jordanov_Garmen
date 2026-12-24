// Draws every day as a mountain. Java sends the days and their meters.

function svg(tag, attributes) {
    const result = document.createElementNS("http://www.w3.org/2000/svg", tag);
    for (const [name, value] of Object.entries(attributes)) result.setAttribute(name, value);
    return result;
}

function gradient(id, top, low) {
    const result = svg("linearGradient", { id, x1: 0, y1: 0, x2: 0, y2: 1 });
    result.append(svg("stop", { offset: "18%", "stop-color": `var(${top})` }), svg("stop", { offset: "62%", "stop-color": `var(${low})` }));
    return result;
}

/** A soft row of hills behind the real peaks. It is only a background. */
function ridge(width, height, base, size, step, color) {
    let path = `M0 ${height} L0 ${base}`;
    for (let x = 0, i = 0; x < width; x += step, i++) {
        const top = base - size * (0.35 + 0.65 * Math.abs(Math.sin(i * 1.9 + step)));
        path += ` Q${x + step * 0.35} ${top} ${x + step * 0.5} ${top} T${x + step} ${base - size * 0.15}`;
    }
    return svg("path", { d: `${path} L${width} ${height} Z`, fill: `var(${color})` });
}

function drawRange(range, tip, peaks) {
    const { clientWidth: width, clientHeight: height } = range;
    const highest = Math.max(1, ...peaks.map(peak => peak.meters));
    const space = width / (peaks.length + 1);
    const defs = svg("defs", {});
    defs.append(gradient("lit", "--peak-top", "--peak-low"), gradient("shade", "--shade-top", "--shade-low"));
    range.setAttribute("viewBox", `0 0 ${width} ${height}`);
    range.replaceChildren(defs,
        ridge(width, height, height * 0.62, height * 0.3, width / 5, "--far"),
        ridge(width, height, height * 0.8, height * 0.26, width / 8, "--near"));

    // High peaks go to the back, so they never hide the small ones.
    // The square root keeps the order, but small days stay visible next to days with many lifts.
    const placed = peaks.map((peak, index) => ({
        peak, x: space * (index + 1), size: 14 + (height - 40) * Math.sqrt(peak.meters / highest)
    }));
    placed.sort((a, b) => b.size - a.size);
    for (const { peak, x, size } of placed) {
        const y = height - size;
        const half = Math.max(size * 0.62, Math.min(space, size));
        const right = `C${x + half * 0.2} ${y + size * 0.3} ${x + half * 0.5} ${height - size * 0.12} ${x + half} ${height}`;
        const link = svg("a", { href: activityUrl(peak.activityId), "aria-label": `${format.date(peak.day)}, ${peak.activityName}, ${format.meters(peak.meters)}` });
        link.append(
            svg("path", { class: "lit", fill: "url(#lit)", d: `M${x - half} ${height} C${x - half * 0.5} ${height - size * 0.12} ${x - half * 0.25} ${y + size * 0.3} ${x} ${y} ${right} Z` }),
            svg("path", { fill: "url(#shade)", d: `M${x} ${y} ${right} L${x + half * 0.1} ${height} Q${x + half * 0.2} ${y + size * 0.62} ${x - half * 0.03} ${y + size * 0.4} Q${x + half * 0.07} ${y + size * 0.2} ${x} ${y} Z` }),
            svg("circle", { class: "dot", cx: x, cy: y, r: 5, fill: `var(--${peak.category.toLowerCase()})`, stroke: "var(--page)", "stroke-width": 2 }));
        const showTip = () => {
            tip.replaceChildren(element("strong", "", format.meters(peak.meters)), element("br"),
                `${format.date(peak.day)}, ${peak.activityName ?? "Activity"}`);
            tip.hidden = false;
            const margin = tip.offsetWidth / 2 + 8;
            tip.style.left = `${Math.min(Math.max(x, margin), width - margin)}px`;
            tip.style.top = `${range.getBoundingClientRect().top - range.closest("header").getBoundingClientRect().top + y - 12}px`;
        };
        link.addEventListener("pointerenter", showTip);
        link.addEventListener("focus", showTip);
        link.addEventListener("pointerleave", () => { tip.hidden = true; });
        link.addEventListener("blur", () => { tip.hidden = true; });
        range.append(link);
    }
}
