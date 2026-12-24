// Drag and drop for the cards. A copy with a shadow follows the finger or the mouse, and the other cards glide
// out of its way. Works with a mouse, a touch screen, and the arrow keys.

const GLIDE = { duration: 260, easing: "cubic-bezier(0.2, 0.8, 0.2, 1)" };
const calm = matchMedia("(prefers-reduced-motion: reduce)");

/** Changes the order, then lets every item glide from its old place to its new one. */
function glide(list, change) {
    const before = new Map([...list.children].map(item => [item, item.getBoundingClientRect()]));
    change();
    if (calm.matches) return;
    for (const [item, old] of before) {
        const now = item.getBoundingClientRect();
        if (old.left !== now.left || old.top !== now.top) {
            item.animate([{ transform: `translate(${old.left - now.left}px, ${old.top - now.top}px)` }, { transform: "none" }], GLIDE);
        }
    }
}

function makeSortable(list, onDrop) {
    let drag = null;
    const moveTo = (item, target) => {
        const items = [...list.children];
        glide(list, () => items.indexOf(item) < items.indexOf(target) ? target.after(item) : target.before(item));
    };

    function follow() {
        const { copy, item, x, y, left, top } = drag;
        copy.style.translate = `${x - left}px ${y - top}px`;
        const target = document.elementFromPoint(x, y)?.closest("li");
        const over = target && target.parentElement === list ? target : null;
        // Move only when the pointer reaches another card, so cards do not jump back and forth.
        if (over !== drag.over) {
            drag.over = over;
            if (over && over !== item && over.getAnimations().length === 0) moveTo(item, over);
        }
    }

    // Near the top or the bottom of the window, the page scrolls on its own.
    function scroll() {
        if (!drag) return;
        const edge = 80;
        const step = drag.y < edge ? drag.y - edge : drag.y > innerHeight - edge ? drag.y - innerHeight + edge : 0;
        if (step) {
            scrollBy(0, step / 5);
            follow();
        }
        requestAnimationFrame(scroll);
    }

    function drop() {
        const { copy, item } = drag;
        drag = null;
        removeEventListener("pointermove", move);
        removeEventListener("pointerup", drop);
        removeEventListener("pointercancel", drop);
        onDrop(); // save first, the animation is only for the eyes
        const land = () => {
            copy.remove();
            item.classList.remove("away");
        };
        if (calm.matches) return land();
        const home = item.getBoundingClientRect();
        const at = copy.getBoundingClientRect();
        copy.animate([{ transform: "none" },
            { transform: `translate(${home.left - at.left}px, ${home.top - at.top}px)`, boxShadow: "none", scale: 1 }],
            { ...GLIDE, fill: "forwards" });
        setTimeout(land, GLIDE.duration); // a hidden tab never finishes an animation
    }

    function move(event) {
        drag.x = event.clientX;
        drag.y = event.clientY;
        follow();
    }

    list.addEventListener("pointerdown", event => {
        const item = event.target.closest("li.tile");
        const grabbed = event.target.closest(".grip") || (list.classList.contains("editing") && !event.target.closest("a, button"));
        if (drag || !item || !grabbed || event.button !== 0) return;
        event.preventDefault();
        const box = item.getBoundingClientRect();
        const copy = item.cloneNode(true);
        copy.classList.add("lifted");
        copy.setAttribute("aria-hidden", "true");
        Object.assign(copy.style, { left: `${box.left}px`, top: `${box.top}px`, width: `${box.width}px`, height: `${box.height}px` });
        document.body.append(copy);
        item.classList.add("away");
        drag = { item, copy, over: item, x: event.clientX, y: event.clientY, left: event.clientX, top: event.clientY };
        addEventListener("pointermove", move);
        addEventListener("pointerup", drop);
        addEventListener("pointercancel", drop);
        requestAnimationFrame(scroll);
    });

    list.addEventListener("keydown", event => {
        const step = { ArrowLeft: -1, ArrowUp: -1, ArrowRight: 1, ArrowDown: 1 }[event.key];
        const grip = event.target.closest(".grip");
        if (!step || !grip) return;
        event.preventDefault();
        const item = grip.closest("li");
        const target = step < 0 ? item.previousElementSibling : item.nextElementSibling;
        if (!target) return;
        moveTo(item, target);
        grip.focus();
        onDrop();
    });
}
