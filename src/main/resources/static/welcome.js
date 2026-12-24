const signUpProblems = {
    EMAIL_WRONG: "Check your email address.",
    EMAIL_TAKEN: "This email already has an account. Sign in instead.",
    NAME_MISSING: "Enter your first name.",
    PASSWORD_WRONG_LENGTH: "Use a password with 8 to 72 characters."
};
const forms = ["signin", "recover", "key-step", "account-step", "code-step"];
let usesGarmin = true;
let afterCode = () => location.replace("./");

function showForm(name) {
    for (const form of forms) byId(form).hidden = form !== name;
    for (const button of byId("ways").children) {
        button.setAttribute("aria-pressed", (button.dataset.form === "signin") === ["signin", "recover"].includes(name));
    }
    byId("message").textContent = "";
    byId(name).querySelector("input")?.focus();
}

/** Sends a form once. The action gets the values and returns a problem text, or nothing. */
async function submit(form, action) {
    const buttons = form.querySelectorAll("button");
    buttons.forEach(button => { button.disabled = true; });
    byId("message").textContent = "";
    try {
        byId("message").textContent = await action(Object.fromEntries(new FormData(form))) ?? "";
    } catch (error) {
        console.error(error);
        byId("message").textContent = error.status === 429
            ? "Too many requests from your network. Wait a minute, then try again." : "This did not work. Try again.";
    }
    buttons.forEach(button => { button.disabled = false; });
}

async function checkKey(values) {
    const { state, firstName } = await send("/api/signup/key", "POST", values);
    byId("key-step").reset();
    if (state !== "READY") return garminProblems[state];
    usesGarmin = true;
    showForm("account-step");
    const form = byId("account-step");
    form.elements.firstName.value = firstName;
    byId("found").textContent = firstName
        ? `Garmin says that you are ${firstName}. You can change the name. Garmin does not share your email, so enter it here.`
        : "Garmin did not send a name or an email, so enter them here.";
    form.elements[firstName ? "email" : "firstName"].focus();
}

byId("ways").addEventListener("click", event => {
    const button = event.target.closest("button");
    if (button) showForm(button.dataset.form);
});

byId("signin").addEventListener("submit", event => {
    event.preventDefault();
    submit(event.target, async values => {
        try {
            await send(`/api/signin?remember=${byId("remember").checked}`, "POST", values);
            location.replace("./");
        } catch (error) {
            if (error.status === 401) return "The email or the password is wrong.";
            if (error.status === 429) return protectionProblems.TOO_MANY;
            throw error;
        }
    });
});

/** The user is signed in now, so the tabs for signing in are not useful. */
function showCodeStep(code) {
    showCode(byId("code"), code);
    showForm("code-step");
    byId("ways").hidden = true;
}

byId("forgot").addEventListener("click", () => {
    const { value } = byId("signin").elements.email;
    showForm("recover");
    byId("recover").elements.email.value = value;
});

byId("recover").addEventListener("submit", event => {
    event.preventDefault();
    submit(event.target, async values => {
        const { result, recoveryCode } = await send("/api/signin/recover", "POST", values);
        if (result === "WRONG") return "The email or the code is wrong.";
        if (result !== "DONE") return protectionProblems[result];
        showCodeStep(recoveryCode);
    });
});

byId("code-step").addEventListener("submit", event => {
    event.preventDefault();
    submit(event.target, () => afterCode());
});

byId("passkey").addEventListener("click", () => submit(byId("signin"), async () => {
    try {
        await signInWithPasskey(byId("remember").checked);
        location.replace("./");
    } catch (error) {
        const problem = error.status === 401 ? "Kinora does not know this passkey. Use your password." : passkeyProblem(error);
        if (problem) return problem;
        throw error;
    }
}));

byId("key-step").addEventListener("submit", event => {
    event.preventDefault();
    submit(event.target, checkKey);
});

byId("saved-key").addEventListener("click", () => submit(byId("key-step"), () => checkKey({ useSavedKey: true })));

byId("without-garmin").addEventListener("click", () => submit(byId("key-step"), async () => {
    await send("/api/signup/without-garmin", "POST");
    usesGarmin = false;
    showForm("account-step");
    byId("found").textContent = "After this, you can add activities from GPX and FIT files. You can still connect Garmin later.";
}));

byId("account-step").addEventListener("submit", event => {
    event.preventDefault();
    submit(event.target, async values => {
        const { problem, recoveryCode } = await send("/api/signup/account", "POST", values);
        if (problem) return signUpProblems[problem];
        // Garmin needs some seconds, so the sync starts while the user saves the code.
        const sync = usesGarmin ? send("/api/garmin/sync", "POST", {}).catch(console.error) : null; // the dashboard can sync again
        afterCode = async () => {
            if (usesGarmin) byId("message").textContent = "Getting your activities from Garmin…";
            await sync;
            location.replace(usesGarmin ? "./" : "import.html");
        };
        showCodeStep(recoveryCode);
    });
});

byId("passkey-part").hidden = !canUsePasskeys();
drawScenery("SKIING");
getJson("/api/signup/options").then(({ savedKey }) => {
    byId("saved-key").hidden = !savedKey;
    if (savedKey) showForm("key-step");
});
