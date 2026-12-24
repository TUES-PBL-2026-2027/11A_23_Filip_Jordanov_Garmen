# Security review (24 December 2026)

A reading of the sign-in, data access, file upload, and page code. It is not a penetration test.

## Fixed

- **A small FIT file could fill the server's memory.** The reader now stops after 500,000 kept values.
- **No Content-Security-Policy.** The app and nginx now allow only the app's own scripts, and pictures only from the map services.
- **Three odd requests gave a server error** (an empty tab in the list, a date far outside any calendar). They now get "bad request".

## Checked, no change

- Every data query is limited to the signed-in user.
- Passwords use BCrypt. API keys are encrypted. Recovery codes are stored as hashes.
- A sign-in gives a new session id. Changes need a CSRF token.
- GPX reading has DTD and external entities turned off. Uploads and archives have size limits.
- The pages put user text in with `textContent`. Saved links allow only `http` and `https`.

## Open: decide before the app goes online

- **Sign-up has no limit.** A program could create many accounts or send many keys to Garmin. Options: an invite code, or a limit per address.
- **The sign-in limit is per email.** Somebody who knows your email can block your sign-in for 15 minutes.
- **HTTPS** must end in front of nginx, and the session cookie must then be `secure`.
