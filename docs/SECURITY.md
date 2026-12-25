# Security review

Dates: 24 and 25 December 2026. Scope: `src/main/java`, `src/main/resources/static` and `docker/frontend/nginx.conf`.
It is a review of the code with tests, not a penetration test of a running server. The libraries were not checked
for known vulnerabilities, and the files in `k8s/` were not reviewed.

## What was already good

- **Other users' data:** every query uses the id of the signed-in user. Friends see only nicknames, join dates and
  totals.
- **Passwords and codes:** BCrypt for passwords, a random recovery code saved only as a hash, the same answer for a
  wrong password and an unknown email.
- **Sessions:** a new session id at sign-in, a password change ends the other sessions, the session cookie is
  `HttpOnly` and `SameSite=Strict`.
- **CSRF:** every change needs the token.
- **GPX:** DTDs and external entities are off.
- **API keys and routes:** encrypted with AES-256-GCM, never sent back to the browser, not written to logs.
- **XSS:** the pages put data in with `textContent`. A note link can only be `http` or `https`.

## Found and fixed

| # | Level | Finding | Fix | Test |
|---|-------|---------|-----|------|
| 1 | High | A small FIT file could use all the memory. | At most 200,000 messages, 3,000,000 values and 20 sports in one FIT file. | `UploadLimitTest`, `SecurityTest` |
| 2 | High, only with `GARMIN_API_KEY` set and old data | On a public copy, a visitor could sign up with the owner's saved Garmin key. | The saved key is offered only when all `WEB_ADDRESSES` are on this computer. | `SecurityTest` |
| 3 | Medium | Files inside a ZIP that the app skips were unpacked without a limit. | They count towards the 60 MB limit. | `UploadLimitTest` |
| 4 | Medium | One upload could hold a huge number of activities. | At most 200 activities in one upload. | `UploadLimitTest` |
| 5 | Medium | A very long email could keep a processor busy, without an account. | Email at most 254 characters, first name at most 100. | `SecurityTest` |
| 6 | Medium | Behind nginx, the cookies had no `Secure` flag. | With only `https://` addresses in `WEB_ADDRESSES`, both cookies are `Secure`. | `CookieTest` |
| 7 | Medium | No `Content-Security-Policy`, `Referrer-Policy`, `Permissions-Policy` or HSTS. | Added in Spring Security and nginx. | `SecurityTest`, `NginxTest` |
| 8 | Medium | No limit per network address for sign-in and sign-up. | nginx: 30 requests a minute, 20 at once. | `NginxTest` |
| 9 | Low | Parallel requests passed the limit for recovery codes. | The recovery is no longer one transaction. | `SecurityTest` |
| 10 | Low | A correct race code reset the count of wrong codes. | The count stays for 15 minutes. | `SecurityTest` |
| 11 | Low | Any `/api/` request could be 21 MB. | 21 MB only for `/api/import`, 64 kB for sign-in and sign-up, 256 kB for the rest. | `NginxTest` |
| 12 | Low | Some odd requests gave a server error. Gear and activity names had no limit. | Refused. Gear names at most 100 characters, activity names at most 120. | `SecurityTest`, `UploadLimitTest`, `TabTest` |

## What is left

### Do before going online

- Set `WEB_ADDRESSES=https://the-domain`. Fixes 2 and 6 depend on it.
- Do not set `GARMIN_API_KEY` on the public server.
- Use HTTPS in front of nginx. nginx takes the visitor's address from a proxy on the same computer or a private
  network, so each visitor has an own limit. Open only the proxy to the internet. A client that reaches nginx from a
  private address can claim any address and pass the limit of fix 8.
- **Anybody who knows an email can lock its password sign-in for 15 minutes** with 5 wrong passwords. Keep the
  email of the jury test account private. A passkey sign-in is not locked.

### Accepted for now

- The limits of fix 8 are only in nginx. A copy started with `./start.sh` does not have them.
- Sign-up tells if an email has an account. There is no email check, so anybody can create many accounts.
- A new password does not delete passkeys. After a stolen account, the user must check the list.
- Changing the Garmin key and deleting a passkey do not ask for the password again.
- There is no limit for the number of uploads, activities or gear of one account.
- Only one Garmin sync runs at a time, so a slow one delays the others.
- A group member cannot be removed and the group code cannot be changed.
- `/api/status` shows the names of the database tables to any signed-in user.
- The policy allows inline styles, because the pages use `style` attributes.
- `ENCRYPTION_KEY` cannot be changed without losing the saved keys and routes.
