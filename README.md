# 11A_23_Filip_Jordanov_Garmen
Kinora: a personal ski and bike dashboard that connects to the Garmin Connect Personal API with each user's own API key.

## Run it
| What | Command | Address |
|---|---|---|
| Daily work | `./start.sh` | http://localhost:8080 |
| All containers with Docker Compose | `docker compose up --build --wait` | http://localhost:8081 |
| Kubernetes | `k8s/setup.sh`, then a push to `main` | http://localhost:8082 |

Run `./start.sh` once first. It creates the private `.env` file with a database password and an encryption key.

- [Plan and decisions](docs/PLAN.md)
- [Containers, Kubernetes, pipeline, and demo](docs/DEFENCE.md)
