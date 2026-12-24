// One drop-down menu for all pages. It works with a mouse, a finger and the keyboard.

/** Builds a menu inside the box. Call set() to fill it. onChange gets the chosen value. */
function dropdown(box, label, onChange) {
    const button = element("button", "menu-button");
    const list = element("ul", "menu");
    let options = [];
    let value = "";
    button.type = "button";
    button.setAttribute("aria-haspopup", "listbox");
    button.setAttribute("aria-expanded", "false");
    list.id = `${box.id}-list`;
    list.setAttribute("role", "listbox");
    list.setAttribute("aria-label", label);
    list.hidden = true;
    button.setAttribute("aria-controls", list.id);
    box.classList.add("dropdown");
    box.replaceChildren(button, list);

    function close(focusButton) {
        list.hidden = true;
        button.setAttribute("aria-expanded", "false");
        if (focusButton) button.focus();
    }

    function open() {
        list.hidden = false;
        button.setAttribute("aria-expanded", "true");
        // Open to the left when there is no space on the right.
        list.classList.remove("left");
        list.classList.toggle("left", list.getBoundingClientRect().right > document.documentElement.clientWidth - 8);
        (list.querySelector('[aria-selected="true"]') ?? list.firstElementChild)?.focus();
    }

    function draw() {
        const chosen = options.find(option => option.value === value) ?? options[0];
        button.replaceChildren(element("span", "menu-label", label), element("span", "", chosen?.text ?? ""));
        list.replaceChildren(...options.map(option => {
            const item = element("li");
            item.setAttribute("role", "option");
            item.setAttribute("aria-selected", option === chosen);
            item.tabIndex = -1;
            item.dataset.value = option.value;
            item.append(element("span", "", option.text));
            if (option.hint) item.append(element("span", "hint", option.hint));
            return item;
        }));
    }

    function choose(item) {
        if (!item) return;
        const changed = item.dataset.value !== value;
        value = item.dataset.value;
        draw();
        close(true);
        if (changed) onChange(value);
    }

    button.addEventListener("click", () => list.hidden ? open() : close(true));
    button.addEventListener("keydown", event => {
        if (event.key === "ArrowDown" || event.key === "ArrowUp") {
            event.preventDefault();
            open();
        }
    });
    list.addEventListener("click", event => choose(event.target.closest("li")));
    list.addEventListener("keydown", event => {
        const items = [...list.children];
        const index = items.indexOf(document.activeElement);
        const next = { ArrowDown: index + 1, ArrowUp: index - 1, Home: 0, End: items.length - 1 }[event.key];
        if (next !== undefined) items[(next + items.length) % items.length].focus();
        else if (event.key === "Enter" || event.key === " ") choose(document.activeElement);
        else if (event.key === "Escape") close(true);
        else if (event.key.length === 1) items.find(item => item.textContent.toLowerCase().startsWith(event.key.toLowerCase()))?.focus();
        else return;
        event.preventDefault();
    });
    box.addEventListener("focusout", event => { if (!box.contains(event.relatedTarget)) close(false); });

    return {
        set(newOptions, newValue) {
            options = newOptions;
            value = newValue;
            draw();
        }
    };
}
