// The tab row, the same on all pages. The user decides which tabs are before "All activities".

const tabKey = tab => tab.preset ?? `T${tab.id}`;
const presetNames = { SKIING: "Skiing", CYCLING: "Cycling" };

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
    const edit = element("a", "edit-tabs", "Settings");
    edit.href = "settings.html";
    box.replaceChildren(
        ...tabs.map(tab => item(tabKey(tab), tab.name, tab.preset ?? "CUSTOM")),
        item("ALL", "All activities", "ALL"),
        item("MINE", "My dashboard", "MINE", "my.html"),
        item("FRIENDS", "Friends", "FRIENDS", "friends.html"),
        edit);
    return tabs;
}
