// The tab row, the same on all pages. The user decides which tabs are before "All activities".

const tabKey = tab => tab.preset ?? `T${tab.id}`;
const presetNames = { SKIING: "Skiing", CYCLING: "Cycling" };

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
        const result = element(isButton ? "button" : "a", "button", text);
        if (isButton) {
            result.type = "button";
            result.className = "";
            result.dataset.key = key;
        } else {
            result.href = href ?? (key === "ALL" ? "./?sport=ALL" : key.startsWith("T") ? `./?sport=ALL&tab=${key.slice(1)}` : `./?sport=${key}`);
            if (key === current) result.setAttribute("aria-current", "page");
        }
        result.dataset.sport = look;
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
    return tabs;
}
