# Containers, Kubernetes, and pipeline

The practice sheet in Bulgarian, with the demo script and the questions, is [DEFENCE.bg.md](DEFENCE.bg.md).

## Overview
```
browser -> frontend (nginx, 2 pods) -> backend (Java, 2 pods) -> database (PostgreSQL, 1 pod) -> volume
```

## Where each requirement is
| Requirement | Where |
|---|---|
| Separate containers | `docker-compose.yml`, `k8s/` |
| Official images | `postgres:18`, `nginx:1.30-alpine`, `eclipse-temurin:25` |
| Own Dockerfile for each part | `docker/backend/Dockerfile`, `docker/frontend/Dockerfile` |
| Multi-stage build | Backend: the JDK builds the app, and the final image has only the Java runtime |
| `.dockerignore` | `.dockerignore` |
| Not root (bonus) | Backend runs as user 10001, frontend as `nginx` |
| Networks and volume | `docker-compose.yml`: networks `data` and `web`, volume `database` |
| Deployment and StatefulSet | `k8s/backend.yaml`, `k8s/frontend.yaml`, `k8s/database.yaml` |
| ClusterIP and NodePort | `database` and `backend` are ClusterIP, `frontend` is NodePort |
| ConfigMap and Secret | `k8s/config.yaml`; `k8s/setup.sh` creates the Secret from `.env`, with the connection string |
| Database only for the backend | `k8s/network.yaml` (NetworkPolicy); in Docker Compose, two networks |
| PV and PVC | `k8s/storage.yaml` |
| Pipeline | `.github/workflows/pipeline.yml` |

## In simple words
- **Container:** a box with one program and everything it needs. It runs the same on every computer.
- **Image:** the recipe result, a finished box that you can copy. A Dockerfile is the recipe.
- **Docker Compose:** starts several boxes together on one computer.
- **Kubernetes:** a manager that keeps the boxes running. You say "two copies of the backend", and it replaces a copy that stops.
- **Pod:** one running copy in Kubernetes.
- **Pipeline:** a robot on GitHub. After each push it tests the code, builds the boxes, and gives them to Kubernetes.

## Before the defence
The day before, do the whole live demo once. This also keeps the runner registered and up to date.
Record it with a screen recorder, in case the internet fails.
After the rehearsal, put the old text back: `git revert --no-edit HEAD && git push`.
Also run `./run.sh` once, then `docker compose rm -sf backend frontend`. After that, Compose starts without the internet.
If the cluster is new, it has no app yet: start the runner, then run the pipeline on GitHub (Actions, Pipeline, Run workflow).

On the day, check `git switch main`, `git pull`, and `git status` first. You need the internet.

1. Start the cluster. After the computer was off, it needs about 1.5 minutes. Some pods then show restarts, which is normal:
   ```bash
   k8s/setup.sh
   ```
2. Start the runner in a second terminal and leave it open:
   ```bash
   k8s/runner.sh
   ```
3. Optional: copy your own data into the cluster. This replaces the data that is there:
   ```bash
   k8s/copy-data.sh
   ```
4. Set a short name for the commands below:
   ```bash
   alias k="kubectl --context kind-kinora -n kinora"
   ```

## Live demo
1. Open http://localhost:8082/welcome.html. The main address shows the dashboard when you are signed in.
2. Change a visible text, for example "Your ski days, rides, and gear in one place." in `src/main/resources/static/welcome.html`.
3. Commit and push to `main`.
4. Open the Actions tab on GitHub and show the three stages: build and test, images, deploy. All take about 3 minutes.
5. Watch the rolling update: a new pod starts first, and only then an old one stops.
   ```bash
   kubectl --context kind-kinora -n kinora get pods --watch
   ```
6. Reload the page. The new text is there.

## Checks in Kubernetes
Image tag, which is the commit:
```bash
kubectl --context kind-kinora -n kinora get deployments -o wide
```
Logs of both backend pods. The frontend log shows each request:
```bash
kubectl --context kind-kinora -n kinora logs -l app=backend -c backend --prefix --tail=15
```
```bash
kubectl --context kind-kinora -n kinora logs deployment/frontend --tail=10
```
Variables. This shows only the names, because the values of the Secret must stay private:
```bash
kubectl --context kind-kinora -n kinora exec deployment/backend -c backend -- sh -c 'env | cut -d= -f1 | sort'
```
The settings from the ConfigMap, which are not secret, and the Secret without its values:
```bash
kubectl --context kind-kinora -n kinora exec deployment/backend -c backend -- printenv DB_NAME DB_USER SESSION_COOKIE
```
```bash
kubectl --context kind-kinora -n kinora describe secret kinora-secrets
```
The frontend cannot reach the database:
```bash
kubectl --context kind-kinora -n kinora exec deployment/frontend -- nc -z -w 3 database 5432 || echo "no connection"
```
Saved data. Count, delete the database pod, wait, and count again. With one database, the app pauses for about 10 seconds, but nothing is lost. If `wait` says `NotFound`, run it again:
```bash
kubectl --context kind-kinora -n kinora exec database-0 -- psql -U garmin garmin -c "select count(*) from activities"
```
```bash
kubectl --context kind-kinora -n kinora delete pod database-0
```
```bash
kubectl --context kind-kinora -n kinora wait --for=condition=ready pod/database-0 --timeout=90s
```
Go back to the previous version. Kubernetes prints a warning about `last-applied-configuration`. It is expected, and the next pipeline run installs the files again:
```bash
kubectl --context kind-kinora -n kinora rollout undo deployment/backend deployment/frontend
```

More copies of the backend. It takes about 10 seconds. Go back to two at the end:
```bash
kubectl --context kind-kinora -n kinora scale deployment/backend --replicas=3
```
```bash
kubectl --context kind-kinora -n kinora get pods -l app=backend
```
```bash
kubectl --context kind-kinora -n kinora scale deployment/backend --replicas=2
```

## Docker Compose
Start it, then open http://localhost:8081:
```bash
docker compose up --wait
```
```bash
docker compose ps
```
The frontend cannot reach the database:
```bash
docker compose exec frontend nc -z -w 3 database 5432 || echo "no connection"
```
Stop only the two app containers. `docker compose down` would also stop the database that `./start.sh` uses:
```bash
docker compose rm -sf backend frontend
```

## Questions the teacher can ask
- **What if a backend pod stops?** Kubernetes starts a new one. The other pod answers meanwhile, and users stay signed in, because sessions are in the database.
- **Which user runs in each container?** Backend: 10001. Frontend: nginx. The database server runs as `postgres`.
- **Why two backend pods?** One can stop or update while the other one answers.
- **Why a StatefulSet for the database?** The pod keeps its name and its volume. There is only one copy, because two PostgreSQL servers cannot share the same files.
- **Where does the data stay?** In the PersistentVolume. In kind it is a folder inside the cluster node. `kind delete cluster --name kinora` deletes it.
- **Is a Secret encrypted?** No, only base64 encoded. So the real values are not in the repo. `k8s/secret.example.yaml` shows only the names.
- **How does the sign-in without a password work?** The device keeps a secret key and signs a random challenge. The server checks it with the public key from the database.
- **Why a self-hosted runner?** GitHub cannot reach a cluster on this computer. The runner asks GitHub for work and runs only the deploy step.
- **Is that safe with a public repo?** The pipeline starts only from a push to `main`. A pipeline from an outside contributor needs an approval first.
- **What happens if the new version is broken?** Failed tests stop the pipeline. If the pods do not start, the old ones keep working and `k8s/deploy.sh` goes back.
- **How do the pods download the images?** The deploy step gives the cluster a token from GitHub that is valid only during the pipeline.
- **What is the difference between the probes?** Startup: the app may need time. Readiness: the pod can get requests. Liveness: Kubernetes restarts a pod that hangs.
