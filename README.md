# 11A_23_Filip_Jordanov_Garmen
Kinora: a personal ski and bike dashboard that connects to the Garmin Connect Personal API with each user's own API key.

## Run it
| What | Command | Address |
|---|---|---|
| Daily work | `./start.sh` | http://localhost:8080 |
| Any computer, only Docker needed | `./run.sh` | http://localhost:8081 |
| Kubernetes | `k8s/setup.sh`, then a push to `main` | http://localhost:8082 |

Both `./start.sh` and `./run.sh` create the private `.env` file with a database password and an encryption key.

## Install it on another computer
1. Install Docker with Docker Compose. On Windows, also use WSL or Git Bash.
2. Download this project and open a terminal in its folder.
3. Run `./run.sh`. The first start takes a few minutes.
4. Open http://localhost:8081 and create an account with your own Garmin API key.

Java is not needed, because Docker builds the app. Each computer has its own database and its own `.env` file.

- [Plan and decisions](docs/PLAN.md)
- [Containers, Kubernetes, pipeline, and demo](docs/DEFENCE.md)
