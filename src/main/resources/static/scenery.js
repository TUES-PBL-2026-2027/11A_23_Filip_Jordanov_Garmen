// Draws a landscape behind the top of the page. Every tab has its own one.

const pine = (x, y, size) => `M${x} ${y - size} l${size * 0.34} ${size * 0.5} h${-size * 0.14} l${size * 0.24} ${size * 0.5}`
    + ` h${-size * 0.88} l${size * 0.24} ${-size * 0.5} h${-size * 0.14} Z`;

const forest = Array.from({ length: 46 }, (_, i) =>
    pine(i * 36 - 10, 612 - 22 * Math.sin(i * 0.45), 74 + 34 * Math.abs(Math.sin(i * 2.3)))).join(" ");

const landscapes = {
    RACE: `
        <circle fill="var(--sun)" cx="1300" cy="140" r="54"/>
        <path fill="var(--far)" d="M0 480 L320 420 L560 300 L700 300 L700 380 L860 380 L860 230 L1020 230 L1020 340 L1160 340 L1300 440 L1600 400 V600 H0 Z"/>
        <path fill="var(--near)" d="M0 530 C260 470 520 560 820 500 S1340 450 1600 500 V600 H0 Z"/>`,
    SKIING: `
        <path fill="var(--far)" d="M0 470 L150 380 L260 430 L420 330 L560 410 L690 350 L830 420 L960 300 L1040 350 L1210 120 L1340 280 L1420 220 L1600 380 V600 H0 Z"/>
        <path fill="var(--snow)" d="M1210 120 L1136 220 L1172 206 L1200 244 L1234 202 L1272 232 L1282 208 Z M1420 220 L1366 260 L1398 254 L1418 278 L1444 252 L1476 270 Z"/>
        <path fill="var(--near)" d="M0 520 L160 400 L300 490 L460 350 L640 500 L800 410 L960 510 L1150 360 L1330 490 L1480 400 L1600 470 V600 H0 Z"/>`,
    CYCLING: `
        <circle fill="var(--sun)" cx="1290" cy="170" r="74"/>
        <path fill="var(--far)" d="M0 400 C200 250 380 260 560 370 S920 420 1100 300 S1440 260 1600 350 V600 H0 Z"/>
        <path fill="var(--near)" d="M0 500 C180 400 420 380 640 470 S1060 530 1260 430 S1520 410 1600 440 V600 H0 Z"/>
        <path fill="none" stroke="var(--snow)" stroke-width="13" stroke-linecap="round" d="M1130 600 C1010 560 1230 535 1190 505 S1090 480 1180 462 S1262 440 1258 432"/>`,
    ALL: `
        <circle fill="var(--sun)" cx="1080" cy="300" r="118"/>
        <path fill="var(--far)" d="M0 430 L200 310 L340 390 L520 270 L720 410 L900 340 L1100 430 L1290 300 L1450 380 L1600 320 V600 H0 Z"/>
        <path fill="var(--near)" d="${forest} M0 580 H1600 V600 H0 Z"/>`,
    MINE: `
        <circle fill="var(--sun)" cx="1300" cy="150" r="58"/>
        <path fill="var(--far)" d="M0 440 L180 300 L300 380 L470 230 L640 400 L820 310 L980 420 L1160 260 L1320 390 L1470 310 L1600 400 V600 H0 Z"/>
        <path fill="var(--near)" d="M0 500 C160 450 330 470 520 500 S900 530 1080 490 S1440 440 1600 480 V600 H0 Z"/>
        <path fill="none" stroke="var(--snow)" stroke-width="5" stroke-linecap="round" opacity="0.7" d="M620 556 H860 M700 576 H1010 M1090 552 H1230 M380 572 H520"/>`
};

function drawScenery(sport) {
    const header = document.querySelector(".hero");
    header.querySelector(".scenery")?.remove();
    header.insertAdjacentHTML("afterbegin", `<svg class="scenery" viewBox="0 0 1600 600"
        preserveAspectRatio="xMidYMax slice" aria-hidden="true">${landscapes[sport]}</svg>`);
    document.body.dataset.sport = sport;
}
