# Security review

Date: 24 December 2026. Scope: `src/main/java`, `src/main/resources/static` and `docker/frontend/nginx.conf`.
It is a review of the code with tests, not a penetration test of a running server. The libraries were not checked
for known vulnerabilities, and the files in `k8s/` were not reviewed.

## What was already good

- **Other users' data:** every query for activities, notes, routes, weather, gear, cards, tabs, goals, layout,
  passkeys and imports uses the id of the signed-in user. The race shows the group only nicknames, join dates and
  totals.
- **Passwords and codes:** BCrypt for passwords, a random recovery code saved only as a hash, the same answer and
  about the same time for a wrong password and an unknown email.
- **Sessions:** a new session id at sign-in, a password change or recovery ends the other sessions, the session
  cookie is `HttpOnly` and `SameSite=Strict`.
- **CSRF:** every change needs the token.
- **Passkeys:** Spring Security checks them, the device must verify the user, each challenge works once, and
  adding one needs the password again.
- **GPX:** DTDs and external entities are off.
- **API keys and routes:** encrypted with AES-256-GCM, never sent back to the browser, not written to logs.
- **XSS:** the pages put data in with `textContent`. A note link can only be `http` or `https`.

## Found and fixed

| # | Level | Finding | Fix | Test |
|---|-------|---------|-----|------|
| 1 | High | A small FIT file could use all the memory: a message takes one byte in the file and much more in memory. | At most 200 000 messages, 3 000 000 values and 20 sports in one FIT file. | `UploadLimitTest` |
| 2 | High, only with `GARMIN_API_KEY` set and old data | On a public copy, any visitor could sign up with the owner's saved Garmin key and take over the data from before accounts. | The saved key is offered only when all `WEB_ADDRESSES` are on this computer. | `SecurityTest` |
| 3 | Medium | Files inside a ZIP that the app skips were unpacked without a limit. | They count towards the 60 MB limit. | `UploadLimitTest` |
| 4 | Medium | One upload could hold a huge number of activities, each with database work. | At most 200 activities in one upload. | `UploadLimitTest` |
| 5 | Medium | A very long email could keep a processor busy in the email pattern, without an account. | Email at most 254 characters, checked before the pattern. First name at most 100. | `SecurityTest` |
| 6 | Medium | Behind nginx, the session and CSRF cookies had no `Secure` flag. | With only `https://` addresses in `WEB_ADDRESSES`, both cookies are `Secure`. | `CookieTest` |
| 7 | Medium | No `Content-Security-Policy`, `Referrer-Policy` or `Permissions-Policy`. nginx pages had no HSTS. | Added in Spring Security and nginx. | `SecurityTest`, `NginxTest` |
| 8 | Medium | No limit per network address, so one computer could try one password on many emails, or send many sign-ups. | nginx: 30 requests a minute to `/api/signin` and `/api/signup`, 20 at once. | `NginxTest` |
| 9 | Low | Parallel requests passed the limit for recovery codes, because one transaction hid the count. | The recovery is no longer one transaction. | `SecurityTest` |
| 10 | Low | A correct race code reset the count of wrong codes, so an own group allowed endless guessing. | The count stays for 15 minutes. | `SecurityTest` |
| 11 | Low | Any `/api/` request could be 21 MB, also without an account. | 21 MB only for `/api/import`, 64 kB for sign-in and sign-up, 256 kB for the rest. | `NginxTest` |
| 12 | Low | `[null]` in tabs or gear categories, or a wrong FIT header, gave a server error. Gear and activity names had no limit. | Refused. Gear names at most 100 characters, activity names at most 120. | `SecurityTest`, `UploadLimitTest` |

`/api/layout`, `/api/year` and `/api/race` accept only known values and nicknames of 2 to 20 characters. No change
was needed in them.

## What is left

### Do before going online

- Set `WEB_ADDRESSES=https://the-domain`. Fixes 2 and 6 depend on it.
- Do not set `GARMIN_API_KEY` on the public server.
- Use HTTPS in front of nginx. If that is another proxy, nginx sees only its address, so **all visitors share the
  limit of fix 8**. Add `set_real_ip_from <address of the proxy>;` and `real_ip_header X-Forwarded-For;`.
- **Anybody who knows an email can lock its password sign-in for 15 minutes** with 5 wrong passwords, again and
  again. This also works against the jury test account. Keep its email out of the repository and other public
  places. A passkey sign-in is not locked. A limit for each email and address together would need the app to trust
  the address from the proxy.

### Accepted for now

- The limits of fix 8 are only in nginx. `./run.sh` and Kubernetes use it, a copy started with `./start.sh` does
  not.
- Sign-up tells if an email has an account. There is no email check, so anybody can create many accounts.
- A new password or a recovery does not delete passkeys. After a stolen account, the user must check the list.
- Changing the Garmin key and deleting a passkey do not ask for the password again.
- There is no limit for the number of uploads, activities or gear of one account, or for uploads at the same time.
  Several large uploads together can use much memory.
- Only one Garmin sync runs at a time, so a slow one delays the others.
- A race member cannot be removed and the group code cannot be changed.
- `/api/status` shows the names of the database tables to any signed-in user.
- The policy allows inline styles, because the pages use `style` attributes.
- The secret `ENCRYPTION_KEY` cannot be changed without losing the saved keys and routes.

## How to run the tests

`./mvnw test` needs Java 25, and Docker for the tests with a database or nginx.
