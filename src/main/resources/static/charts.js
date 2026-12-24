// Draws the chart of activity types. Java calculates all the numbers.

/** Turns a CSS variable into a real colour, because a canvas cannot read variables. */
function color(name) {
    const probe = element("span");
    probe.style.color = `var(${name})`;
    document.body.append(probe);
    const result = getComputedStyle(probe).color;
    probe.remove();
    return result;
}

function drawChart(id, config) {
    Chart.getChart(id)?.destroy();
    new Chart(id, config);
}

function baseOptions() {
    Chart.defaults.font.family = "system-ui, sans-serif";
    Chart.defaults.color = color("--muted");
    return { responsive: true, maintainAspectRatio: false, animation: false };
}

/** Writes the time next to the end of each bar. */
const barLabels = {
    id: "barLabels",
    afterDatasetsDraw(chart) {
        const { ctx } = chart;
        ctx.save();
        ctx.fillStyle = color("--ink");
        ctx.font = "13px system-ui, sans-serif";
        ctx.textBaseline = "middle";
        chart.getDatasetMeta(0).data.forEach((bar, index) =>
            ctx.fillText(format.time(chart.data.datasets[0].data[index] * 3600), bar.x + 6, bar.y));
        ctx.restore();
    }
};

function drawTypes(types) {
    drawChart("types", {
        type: "bar",
        data: {
            labels: types.map(({ type }) => format.type(type)),
            datasets: [{
                data: types.map(({ seconds }) => seconds / 3600),
                backgroundColor: types.map(({ category }) => color(`--${category.toLowerCase()}`)),
                borderRadius: 4,
                maxBarThickness: 20
            }]
        },
        options: {
            ...baseOptions(),
            indexAxis: "y",
            layout: { padding: { right: 84 } },
            scales: {
                x: { display: false },
                y: { grid: { display: false }, border: { color: color("--line") }, ticks: { color: color("--ink"), autoSkip: false } }
            },
            plugins: {
                legend: { display: false },
                tooltip: { callbacks: { label: item => ` ${format.time(item.raw * 3600)}` } }
            }
        },
        plugins: [barLabels]
    });
}
