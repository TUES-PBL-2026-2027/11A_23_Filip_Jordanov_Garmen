// The tab row, the same on all pages. The user decides which tabs are before "All activities".

const tabKey = tab => tab.preset ?? `T${tab.id}`;
const presetNames = { SKIING: "Skiing", CYCLING: "Cycling" };
const shortNames = { ALL: "All", MINE: "Dashboard" };

/** The pictures of the tabs on a phone, drawn with lines. */
const tabPictures = {
    SKIING: "M12 2v20M3.3 7l17.4 10M20.7 7L3.3 17M9.5 3.5L12 6l2.5-2.5M9.5 20.5L12 18l2.5 2.5M3.4 9.9L6.8 9L5.9 5.6M20.6 9.9L17.2 9l.9-3.4M3.4 14.1L6.8 15l-.9 3.4M20.6 14.1L17.2 15l.9 3.4",
    CYCLING: "M6 19.5a4 4 0 1 0 0-8 4 4 0 0 0 0 8ZM18 19.5a4 4 0 1 0 0-8 4 4 0 0 0 0 8ZM6 15.5l4-7h6l2 7M10 8.5l3 7H6M14.5 5H17",
    ALL: "M2.5 12.5H7l3-8 4.5 15 2.5-7h4.5",
    MINE: "M4 4h6.5v6.5H4ZM13.5 4H20v6.5h-6.5ZM4 13.5h6.5V20H4ZM13.5 13.5H20V20h-6.5Z",
    FRIENDS: "M9 11a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7ZM2.5 20c0-3.6 2.9-6 6.5-6s6.5 2.4 6.5 6M16 4.3a3.5 3.5 0 0 1 0 6.4M17.5 14.3c2.4.6 4 2.7 4 5.7",
    CUSTOM: "M6 4h12v17l-6-4-6 4Z"
};

function picture(d) {
    const svg = document.createElementNS("http://www.w3.org/2000/svg", "svg");
    const path = document.createElementNS(svg.namespaceURI, "path");
    svg.setAttribute("viewBox", "0 0 24 24");
    svg.setAttribute("aria-hidden", "true");
    path.setAttribute("d", d);
    svg.append(path);
    return svg;
}

/**
 * The button with three dots and its menu. A phone has no room for the links in the header.
 * The browser closes the menu when the user touches the page beside it.
 */
function addMoreMenu(header) {
    if (!header || header.querySelector(".more-button")) return;
    const button = element("button", "more-button push");
    button.type = "button";
    button.setAttribute("popovertarget", "more-menu");
    button.setAttribute("aria-label", "More");
    button.append(picture("M5 12h.01M12 12h.01M19 12h.01"));
    const menu = element("nav", "more-menu");
    menu.id = "more-menu";
    menu.popover = "auto";
    menu.setAttribute("aria-label", "More pages");
    menu.append(...[["Your year", "year.html"], ["Profile and gear", "profile.html"],
        ["Import files", "import.html"], ["Settings", "settings.html"]].map(([text, href]) => {
        const link = element("a", "", text);
        link.href = href;
        return link;
    }));
    header.append(button, menu);
}

function gearIcon() {
    const svg = document.createElementNS("http://www.w3.org/2000/svg", "svg");
    const path = document.createElementNS(svg.namespaceURI, "path");
    svg.setAttribute("viewBox", "0 0 24 24");
    svg.setAttribute("aria-hidden", "true");
    path.setAttribute("d", "M19.1 9.8L21.9 10.4L21.9 13.6L19.1 14.2L18.5 15.5L20.1 17.9L17.9 20.1L15.5 18.5L14.2 19.1L13.6 21.9L10.4 21.9L9.8 19.1L8.5 18.5L6.1 20.1L3.9 17.9L5.5 15.5L4.9 14.2L2.1 13.6L2.1 10.4L4.9 9.8L5.5 8.5L3.9 6.1L6.1 3.9L8.5 5.5L9.8 4.9L10.4 2.1L13.6 2.1L14.2 4.9L15.5 5.5L17.9 3.9L20.1 6.1L18.5 8.5Z M15.2 12a3.2 3.2 0 1 1-6.4 0a3.2 3.2 0 1 1 6.4 0Z");
    svg.append(path);
    return svg;
}

/**
 * Fills the row. On the start page the sport tabs are buttons that change the page, elsewhere they are links.
 * Returns the tabs.
 */
async function showNav(box, { current, buttons = false } = {}) {
    const { tabs } = await getJson("/api/tabs");
    const item = (key, text, look, href) => {
        const isButton = buttons && !href;
        const result = element(isButton ? "button" : "a", "button");
        if (isButton) {
            result.type = "button";
            result.className = "";
            result.dataset.key = key;
        } else {
            result.href = href ?? (key === "ALL" ? "./?sport=ALL" : key.startsWith("T") ? `./?sport=ALL&tab=${key.slice(1)}` : `./?sport=${key}`);
            if (key === current) result.setAttribute("aria-current", "page");
        }
        result.dataset.sport = look;
        // A wide screen shows the whole name. A phone shows the picture and a short name.
        const icon = element("span", "icon");
        icon.append(picture(tabPictures[look] ?? tabPictures.CUSTOM));
        result.append(icon, element("span", "full", text), element("span", "short", shortNames[key] ?? text));
        return result;
    };
    const edit = element("a", "edit-tabs");
    edit.href = "settings.html";
    edit.title = "Settings";
    edit.setAttribute("aria-label", "Settings"); // the picture alone has no name
    edit.append(gearIcon());
    box.replaceChildren(
        ...tabs.map(tab => item(tabKey(tab), tab.name, tab.preset ?? "CUSTOM")),
        item("ALL", "All activities", "ALL"),
        item("MINE", "My dashboard", "MINE", "my.html"),
        item("FRIENDS", "Friends", "FRIENDS", "friends.html"),
        edit);
    addMoreMenu(document.querySelector(".hero > .row"));
    return tabs;
}
