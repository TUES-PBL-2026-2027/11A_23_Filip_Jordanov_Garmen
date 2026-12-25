# Project plan (draft)

## Goal
A web app that shows a user's Garmin data in personal dashboards.

## Decision: data source
- The pilot uses Garmin.
- Strava comes after the pilot works. It needs a paid subscription.
- Garmin code stays behind one common interface, so another source can be added without changing the dashboards.

## Technology
- Backend: Java with Spring Boot and Maven, three layers (web, service, data access)
- School rule: at least 51% of the code must be Java. We check this before each merge into main.
- Database: PostgreSQL
- Frontend: HTML, CSS, JavaScript, Chart.js
- Running the app: Docker

## Security
- Each user enters their own API key.
- API keys are encrypted before they are saved in the database.
- App secrets stay in a local `.env` file, never in the repo.
- `ENCRYPTION_KEY` in `.env` encrypts the API keys (AES-256-GCM). `start.sh` creates it. Without it, saved keys cannot be read.
- Passwords are saved only as BCrypt hashes.
- Before the app runs on the internet, it needs HTTPS and a limit for wrong passwords. Now only this computer can open it.

## Five weeks
1. Repo setup and data model
2. Sign-in and encrypted API key storage
3. Garmin sync and activity import
4. Ready dashboards
5. Custom dashboards, tests, Docker, and documentation

## After the pilot
- Add Strava as a second data source.
- Add more features.

## Accounts
- Sign-up has two steps: the Garmin API key, then name, email, and password.
- Garmin sends the name. It does not send the email, so the user enters it.
- Each user has one key per service. Garmin works now. Strava needs its own sign-in and a paid subscription.
- Every read and change checks that the data belongs to the signed-in user.
- The first account can take over the activities from before accounts existed, if they come from the same Garmin account.

## Passkeys
- A passkey signs the user in with Face ID, a fingerprint, or the PIN of the device. The password stays as a second way.
- The device keeps a secret key. Kinora saves only the public key, so a stolen database cannot sign anybody in.
- The server sends a random challenge and the device signs it. Each challenge works for one try.
- Spring Security checks the signature. Our code connects it to the accounts, the sessions, and the pages.
- A passkey belongs to one web address. `WEB_ADDRESSES` lists the addresses. Outside localhost, passkeys need HTTPS.
- After a move to a new address, users sign in with the password once and add the device again.
- Each copy of the app on this computer has its own cookie name (`SESSION_COOKIE`), because browsers share cookies between ports.

## Remember me
- With "Remember me", a sign-in lasts until the user does not open Kinora for 30 days.
- Without it, the sign-in ends when the browser closes, or after 2 hours without use. This is for shared computers.

## Protected accounts
- After 5 wrong passwords for one email, Kinora refuses more tries for 15 minutes. The count is in the database, so all copies of the backend share it.
- Somebody else can block the password sign-in of a user this way. The user can still sign in with a passkey.
- At sign-up, the user gets a recovery code. It sets a new password without an email server. It works once, and then the user gets a new one.
- The code has 16 random characters. Kinora saves only its SHA-256 hash. A password needs the slow BCrypt, because people choose weak ones.
- A new password signs the user out on all other devices.
- A new password, a new code, a new passkey, and deleting the account need the password again. A sign-in with a passkey replaces it for 10 minutes.
- Deleting an account deletes all its data. The foreign keys in the database do this.

## Own names and gear
- The user can rename an activity. The name exists only in Kinora, and a sync keeps it.
- The user adds gear and chooses the kinds of activities for it. Kinora asks about it on each of these activities.
- Kinora never guesses. Totals count only the activities where the user answered "yes".

## Notes and weather
- The user can write a text and save one link for each activity, for example to race results. A sync keeps them.
- Links must start with http or https, so a link cannot run code in the page.
- Garmin Connect shows weather, but the Personal API does not send it. We checked this on 24 December 2026: the official documentation has no request for it, and the original watch files have no weather messages.
- The watch can measure temperature, but the body warms the sensor. So Kinora does not use it as weather.
- Kinora reads the weather from Open-Meteo, which is free for non-commercial use.
- Weather is off until the user turns it on, because Open-Meteo gets the date, the height, and the place of the activity.
- Kinora saves the start of an activity rounded to about 1 km, and never the exact point.
- The weather is calculated by a model for the highest point. It is not a measurement.

## Trophies
- Each trophy shows the best three activities. A menu chooses the kind of activity.
- Boats and motors do not compete with sport on land for distance, climb, and speed. Water has its own trophies.
- Speed on foot does not count in the shared trophies, because GPS errors give impossible values.

## Files

- A user can add activities from GPX and FIT files. This works without Garmin, also for a new account.
- ZIP and GZ files work too. A file can have 20 MB, and 60 MB when it is unpacked.
- Kinora reads both formats with its own Java code. The Garmin library for FIT has its own license, and this project needs GPL v3.
- Kinora keeps the totals and the route. It does not keep the file.
- A FIT file has totals from the watch. For a GPX file, Kinora calculates distance, climb, top speed, ski runs, and lift rides.
- If the file does not say what kind of activity it is, Kinora asks the user.
- Kinora compares each file with the activities of the user. There are three answers:
  - Same: they share more than half of their time, and the distances differ by 10% at most. Kinora does not add it.
  - Maybe the same: they share the time but not the distance, or they have the same day, distance, time, and kind but another hour. Kinora shows both, and the user decides.
  - Different: Kinora adds it.
- Only the page of an activity shows its source. A menu at the top filters the whole tab by source.
- If Garmin later sends the same activity, it replaces the one from the file. Notes, gear, and the own name stay.

## Map
- The page of an activity shows its route. Ski runs and lifts have their own colors.
- A file gives the route at the import. For Garmin, Kinora asks for the activity file when you open the activity for the first time.
- Routes show exact places, so Kinora encrypts them.
- Behind the route: satellite (EOX Sentinel-2 cloudless), terrain (OpenTopoMap), or streets (OpenStreetMap). Ski runs, MTB trails, cycle routes, and hiking trails come from Waymarked Trails.
- These pictures are off until you turn them on.
- EOX and Waymarked Trails allow only use that earns no money. Waymarked Trails also asks for open source.
- Sharper satellite pictures, for example from Esri, need an account and a key.

## Activity sync
- The page reads activities from the database, not from Garmin. The Sync button copies them from Garmin.
- The first sync reads the full history. Later syncs read at least the last 30 days.

## Dashboard
- Kinora is mostly for skiing. It has three main tabs: Skiing, Cycling, and All activities. All pages share one plain look.
- The title uses the first name from the profile.
- Alpine distance counts only ski runs. Backcountry distance counts the whole tour.
- Cycling is one group: road, mountain, enduro, and all other bike types.
- Two activities on one day are one day. A ski season runs from 1 September to 31 August. The other tabs use calendar years.
- The main chart has one column per day, week, or month. It shows distance, time, climb, or descent. A click lists the activities.
- Java calculates all numbers. The browser only draws them.

### What is a real day
- Backcountry: at least 100 m of climbing or height difference in one day. This removes short visits to a city park.
- Cycling: at least 5 km in one day.
- Alpine: every day counts.
- The user can change the result on the page of each activity. A sync keeps this choice.
- Activities that do not count stay in the table, but not in the totals, trophies, and charts.
- Garmin sends no lift data for bike rides, so a day in a bike park can show too much climbing.

## My dashboard

- The user builds this page from cards. A card shows one number, one chart, or a top 3.
- For each card, the user chooses the activities, the measure, and the time.
- The user can add, change, move, and remove cards. The limit is 30 cards.
- The table `cards` keeps only these choices. Java calculates the numbers from the activities each time.
- Skiing cards use seasons. All other cards use calendar years.
- The page offers only choices that make sense. The server checks them again.

## Readiness

The dashboard says if the user is ready to train hard: Tired, Ready, Fresh, or Start gently. Java calculates it in `Readiness`.

- Each activity has a load: the minutes in each heart rate zone, times the number of the zone (Edwards' method).
  Without zones, the average heart rate gives the zone. Without any heart rate, the zone is 1 for alpine skiing and 2 for the rest.
- Fitness is an exponential average of the daily load with a time of 42 days, and fatigue with 7 days (Banister's model).
- Fatigue divided by fitness gives the answer: above 1.3 tired, from 0.8 ready, from 0.4 fresh, below that start gently.
- It needs six weeks of activities. A tired user gets no session today.
- It is an estimate, not medical advice. Sleep and illness are not in it.

## Containers and delivery
- The app has three parts: `frontend` (nginx with the pages), `backend` (Java API), and `database` (PostgreSQL). Each one runs in its own container.
- Only the frontend is open to the computer. It sends `/api` requests to the backend.
- Sign-ins are in the database, so every copy of the backend knows them.
- The local Kubernetes cluster runs in kind. It has two copies of the frontend and the backend, and one database.
- A push to `main` starts the pipeline: test, build and push the images, deploy. The commit is the image tag.
- See `docs/DEFENCE.md` for the commands and the demo.

## Olympiad (НОИТ 2026/2027)
From the official rules: https://edusoft.fmi.uni-sofia.bg/archive/it2027/Reglament_NOIT_2026-2027.pdf

| Date | What |
|---|---|
| 12.12.2026, extended to 15.12.2026 | Registration of the project idea |
| 09.01.2027 | List of the projects for the regional round |
| 25.02.2027 | Documentation and declarations on paper to the school |
| 01.03.2027 | Upload of the code, the documentation, and the presentation |
| by 06.03.2027 | Regional round |
| 17.04.2027 | List of the projects for the national round |
| 08.05.2027 | National round: test and defence |

A project must meet all of these rules, or it cannot take part:
- It is online from one week before the regional round until one month after the final.
- The documentation has test accounts for every role.
- The license is GNU GPL v3, and the full code is included.
- A declaration describes how AI tools helped (appendix 5), with the prompts and the results.

## Garmin access
- We use the official Garmin Personal API. Each user has one API key.
- The app exchanges the key for an access token. The token lasts up to 24 hours. There is no refresh token, so the app requests a new one with the key.
- A key expires after 30 days, 90 days, 180 days, or one year. The app must tell the user when a new key is needed.
- Access is read-only. The app must handle rate limits.
- Garmin intends this API for personal, non-commercial use of your own data. The pilot stays non-commercial.

## Open question
- Does Garmin allow one hosted app where several users each enter their own key? Its pages do not say. Until we know, the pilot runs with Filip's own account only.
