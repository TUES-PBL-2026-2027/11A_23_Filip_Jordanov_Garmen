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

## Five weeks
1. Repo setup and data model
2. Sign-in and encrypted API key storage
3. Garmin sync and activity import
4. Ready dashboards
5. Custom dashboards, tests, Docker, and documentation

## After the pilot
- Add Strava as a second data source.
- Add more features.

## Activity sync
- The page reads activities from the database, not from Garmin. The Sync button copies them from Garmin.
- The first sync reads the full history. Later syncs read at least the last 30 days.
- Until sign-in exists, all activities belong to one local user, and the API key is in `.env`.

## Dashboard
- Kinora is mostly for skiing. It has three tabs: Skiing, Cycling, and All activities.
- The title uses the first name from Garmin. Each sync updates it.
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

## Garmin access
- We use the official Garmin Personal API. Each user has one API key.
- The app exchanges the key for an access token. The token lasts up to 24 hours. There is no refresh token, so the app requests a new one with the key.
- A key expires after 30 days, 90 days, 180 days, or one year. The app must tell the user when a new key is needed.
- Access is read-only. The app must handle rate limits.
- Garmin intends this API for personal, non-commercial use of your own data. The pilot stays non-commercial.

## Open question
- Does Garmin allow one hosted app where several users each enter their own key? Its pages do not say. Until we know, the pilot runs with Filip's own account only.
