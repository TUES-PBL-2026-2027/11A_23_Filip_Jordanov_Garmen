// Draws the charts. Java calculates all the numbers.

const color = name => getComputedStyle(document.documentElement).getPropertyValue(name).trim();

function drawChart(id, config) {
    Chart.getChart(id)?.destroy();
    new Chart(id, config);
}

function baseOptions() {
    Chart.defaults.font.family = "system-ui, sans-serif";
    Chart.defaults.color = color("--muted");
    return { responsive: true, maintainAspectRatio: false, animation: false };
}

function drawWeeks(weeks) {
    const series = [
        ["Alpine", "alpineMeters", "--alpine"],
        ["Backcountry", "backcountryMeters", "--backcountry"],
        ["Other", "otherMeters", "--other"]
    ];
    const day = date => new Date(date).toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "2-digit" });
    drawChart("weeks", {
        type: "bar",
        data: {
            labels: weeks.map(week => day(week.monday)),
            datasets: series.map(([label, key, token]) => ({
                label,
                data: weeks.map(week => week[key] / 1000),
                backgroundColor: color(token),
                borderColor: color("--card"),
                borderWidth: { top: 1 },
                borderRadius: { topLeft: 2, topRight: 2 },
                maxBarThickness: 24
            }))
        },
        options: {
            ...baseOptions(),
            interaction: { mode: "index", intersect: false },
            scales: {
                x: { stacked: true, grid: { display: false }, border: { color: color("--line") }, ticks: { maxRotation: 0, autoSkipPadding: 16 } },
                y: { stacked: true, grid: { color: color("--line") }, border: { display: false }, ticks: { callback: value => `${value} km` } }
            },
            plugins: {
                legend: { display: false },
                tooltip: {
                    filter: item => item.raw > 0,
                    callbacks: {
                        title: items => items.length ? `Week of ${items[0].label}` : "",
                        label: item => ` ${item.dataset.label}: ${oneDecimal.format(item.raw)} km`
                    }
                }
            }
        }
    });
    fillTable(document.getElementById("weeks-table"), weeks.map(week =>
        [day(week.monday), ...series.map(([, key]) => format.km(week[key]))]).reverse(), 1);
}

/** Writes the time next to the end of each bar. */
const barLabels = {
    id: "barLabels",
    afterDatasetsDraw(chart) {
        const { ctx } = chart;
        ctx.save();
        ctx.fillStyle = color("--text");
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
                y: { grid: { display: false }, border: { color: color("--line") }, ticks: { color: color("--text"), autoSkip: false } }
            },
            plugins: {
                legend: { display: false },
                tooltip: { callbacks: { label: item => ` ${format.time(item.raw * 3600)}` } }
            }
        },
        plugins: [barLabels]
    });
}
