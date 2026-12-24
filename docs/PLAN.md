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

## Own names and gear
- The user can rename an activity. The name exists only in Kinora, and a sync keeps it.
- The user adds gear and chooses the kinds of activities for it. Kinora asks about it on each of these activities.
- Kinora never guesses. Totals count only the activities where the user answered "yes".

## Notes and weather
- The user can write a text and save one link for each activity, for example to race results. A sync keeps them.
- Links must start with http or https, so a link cannot run code in the page.
- Garmin's Personal API has no weather. Kinora reads it from Open-Meteo, which is free for non-commercial use.
- Weather is off until the user turns it on, because Open-Meteo gets the date, the height, and the place of the activity.
- Kinora saves the start of an activity rounded to about 1 km, and never the exact point.
- The weather is calculated by a model for the highest point. It is not a measurement.

## Trophies
- Each trophy shows the best three activities. A menu chooses the kind of activity.
- Boats and motors do not compete with sport on land for distance, climb, and speed. Water has its own trophies.
- Speed on foot does not count in the shared trophies, because GPS errors give impossible values.

## Activity sync
- The page reads activities from the database, not from Garmin. The Sync button copies them from Garmin.
- The first sync reads the full history. Later syncs read at least the last 30 days.

## Dashboard
- Kinora is mostly for skiing. It has three tabs with their own landscapes: Skiing, Cycling, and All activities.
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

## Containers and delivery
- The app has three parts: `frontend` (nginx with the pages), `backend` (Java API), and `database` (PostgreSQL). Each one runs in its own container.
- Only the frontend is open to the computer. It sends `/api` requests to the backend.
- Sign-ins are in the database, so every copy of the backend knows them.
- The local Kubernetes cluster runs in kind. It has two copies of the frontend and the backend, and one database.
- A push to `main` starts the pipeline: test, build and push the images, deploy. The commit is the image tag.
- See `docs/DEFENCE.md` for the commands and the demo.

## Garmin access
- We use the official Garmin Personal API. Each user has one API key.
- The app exchanges the key for an access token. The token lasts up to 24 hours. There is no refresh token, so the app requests a new one with the key.
- A key expires after 30 days, 90 days, 180 days, or one year. The app must tell the user when a new key is needed.
- Access is read-only. The app must handle rate limits.
- Garmin intends this API for personal, non-commercial use of your own data. The pilot stays non-commercial.

## Open question
- Does Garmin allow one hosted app where several users each enter their own key? Its pages do not say. Until we know, the pilot runs with Filip's own account only.
