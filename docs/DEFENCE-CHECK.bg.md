# Проверка на изискванията по ВОТ

Направена на 24.12.2026 чрез четене на файловете. На 25.12.2026 стъпките от сценария са изпробвани на живо и минават. Сценарият за самата защита е в [DEFENCE.bg.md](DEFENCE.bg.md).

| Изискване | Къде | Състояние |
|---|---|---|
| Отделни контейнери за приложението и базата | `docker-compose.yml`, `k8s/` | Изпълнено |
| Собствени Dockerfile | `docker/backend/Dockerfile`, `docker/frontend/Dockerfile` | Изпълнено. Базата ползва официалния образ `postgres:18` |
| Multi-stage build | `docker/backend/Dockerfile` | Изпълнено за backend. Frontend няма компилация |
| `.dockerignore` | `.dockerignore` | Изпълнено |
| Потребител без root | `USER 10001`, `USER nginx` | Изпълнено за приложението. PostgreSQL тръгва като root и сам преминава към `postgres` |
| Compose с мрежи и volumes | мрежи `data` и `web`, volume `database` | Изпълнено |
| Deployment / StatefulSet | `k8s/backend.yaml`, `k8s/frontend.yaml`, `k8s/database.yaml` | Изпълнено |
| ClusterIP и NodePort | `database`, `backend` са ClusterIP; `frontend` е NodePort 30080 | Изпълнено |
| ConfigMap | `k8s/config.yaml` | Изпълнено |
| Secret, без тайни в кода | `k8s/setup.sh` го създава от `.env`; `secret.example.yaml` е само пример | Изпълнено |
| PV и PVC | `k8s/storage.yaml` | Изпълнено |
| CI/CD при push в main | `.github/workflows/pipeline.yml`: тестове, образи с таг SHA, deploy | Изпълнено |

## Въпроси, за които да си готов
- *Защо `serviceName: database` сочи към обикновен Service, а не към headless?* Имаме едно копие и се свързваме по името на Service-а. Headless Service трябва, когато всяко копие има нужда от собствен адрес.
- *Защо паролата на базата не е в ConfigMap?* ConfigMap е за несекретни настройки.
- *Защо `latest` стои в `kustomization.yaml`?* `deploy.sh` го заменя с номера на commit-а преди да приложи файловете.
