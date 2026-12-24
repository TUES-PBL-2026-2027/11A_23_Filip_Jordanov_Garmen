# Containers, Kubernetes, and pipeline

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
| ConfigMap and Secret | `k8s/config.yaml`; `k8s/setup.sh` creates the Secret from `.env` |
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
1. Start the cluster:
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
1. Open http://localhost:8082.
2. Change a visible text, for example "Your ski days, rides, and gear in one place." in `src/main/resources/static/welcome.html`.
3. Commit and push to `main`.
4. Open the Actions tab on GitHub and show the three stages: build and test, images, deploy.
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
Logs:
```bash
kubectl --context kind-kinora -n kinora logs deployment/backend --tail=30
```
Variables. This shows only the names, because the values of the Secret must stay private:
```bash
kubectl --context kind-kinora -n kinora exec deployment/backend -c backend -- sh -c 'env | cut -d= -f1 | sort'
```
Saved data. Count, delete the database pod, wait, and count again:
```bash
kubectl --context kind-kinora -n kinora exec database-0 -- psql -U garmin garmin -c "select count(*) from activities"
```
```bash
kubectl --context kind-kinora -n kinora delete pod database-0
```
```bash
kubectl --context kind-kinora -n kinora wait --for=condition=ready pod/database-0 --timeout=90s
```
Go back to the previous version:
```bash
kubectl --context kind-kinora -n kinora rollout undo deployment/backend deployment/frontend
```

## Questions the teacher can ask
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
