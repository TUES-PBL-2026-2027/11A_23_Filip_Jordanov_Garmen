# Защита по ВОТ: сценарий и въпроси

Подробностите и всички команди са в [DEFENCE.md](DEFENCE.md). На 25.12.2026 стъпките са изпробвани на този компютър и минават (без push и без `k8s/copy-data.sh`).

## Един ден преди защитата
- Направи цялата демонстрация веднъж, с push. Така GitHub не изтрива runner-а.
- Запиши видео на демонстрацията, ако интернетът откаже. Носи зарядно и имай hotspot от телефона.
- След репетицията върни стария текст: `git revert --no-edit HEAD && git push`.
- Пусни веднъж `./run.sh` и после `docker compose rm -sf backend frontend`. Така Compose тръгва и без интернет.
- По желание копирай своите данни в клъстера: `k8s/copy-data.sh`. Това заменя данните там.

## Преди да влезеш
```bash
git switch main && git pull && git status
```
```bash
k8s/setup.sh
```
Във втори терминал, и го остави отворен:
```bash
k8s/runner.sh
```
Кратко име за командите:
```bash
alias k="kubectl --context kind-kinora -n kinora"
```
Отвори: http://localhost:8082/welcome.html, страницата Actions в GitHub и VS Code.

## Въведение (около 30 секунди)
„Kinora е табло за ски и колоездене. Има три части в отделни контейнери: frontend с nginx, backend на Java и база PostgreSQL. Работи в локален Kubernetes клъстер с kind. При push в main GitHub Actions тества кода, прави образи и ги инсталира в клъстера.“

## Демонстрация
| Стъпка | Правиш | Казваш |
|---|---|---|
| 1 | Показваш http://localhost:8082/welcome.html | „Ще сменя този текст.“ |
| 2 | В `src/main/resources/static/welcome.html` сменяш изречението под „Kinora“ | |
| 3 | `git commit -am "Change the welcome text"` и `git push` | „Push в main пуска pipeline-а.“ |
| 4 | Отваряш Actions | „Три етапа: build и тестове, образи в GitHub Container Registry с таг номера на commit-а, deploy.“ |
| 5 | `k get pods --watch` | „Rolling update: първо тръгва новият pod и чак тогава спира старият.“ |
| 6 | Презареждаш страницата | „Новият текст е тук.“ |

Pipeline-ът трае около 3 минути. Докато чакаш, покажи `docker/`, `k8s/` и `.github/workflows/pipeline.yml`.

## Проверки в Kubernetes
| Какво | Команда |
|---|---|
| Версия на образа | `k get deployments -o wide` |
| Логове на backend | `k logs -l app=backend -c backend --prefix --tail=15` |
| Заявки във frontend | `k logs deployment/frontend --tail=10` |
| Настройки без тайни | `k exec deployment/backend -c backend -- printenv DB_NAME DB_USER SESSION_COOKIE` |
| Тайните, без стойности | `k describe secret kinora-secrets` |

Frontend не стига до базата:
```bash
k exec deployment/frontend -- nc -z -w 3 database 5432 || echo "no connection"
```
Не показвай стойностите на тайните и не отваряй файла `.env`.

Трайност на данните:
```bash
k exec database-0 -- psql -U garmin garmin -c "select count(*) from activities"
```
```bash
k delete pod database-0
```
```bash
k wait --for=condition=ready pod/database-0 --timeout=90s
```
Преброй пак с първата команда. „Базата е в PersistentVolume, затова записите остават.“ Приложението спира за около 10 секунди, защото базата е една.

Още копия на backend (става за около 10 секунди). Накрая върни две:
```bash
k scale deployment/backend --replicas=3
```
```bash
k get pods -l app=backend
```
```bash
k scale deployment/backend --replicas=2
```

## Docker Compose (ако попитат)
Тръгва за по-малко от минута:
```bash
docker compose up --wait
```
Отвори http://localhost:8081. После покажи контейнерите, мрежите и това, че frontend не вижда базата:
```bash
docker compose ps
```
```bash
docker network ls --filter name=garmen_data --filter name=garmen_web
```
```bash
docker compose exec frontend nc -z -w 3 database 5432 || echo "no connection"
```
```bash
docker compose rm -sf backend frontend
```
Не ползвай `docker compose down`: спира и базата, която ползва `./start.sh`.

## Ако нещо се обърка
| Проблем | Какво правиш |
|---|---|
| Deploy чака дълго | Провери дали `k8s/runner.sh` работи. При бавен интернет образът се тегли няколко минути |
| `localhost:8082` не отговаря | `k8s/setup.sh` и изчакай минута и половина |
| Клъстерът е нов и приложение няма | `k8s/setup.sh`, `k8s/runner.sh`, после в GitHub: Actions → Pipeline → Run workflow |
| Pod-овете имат restarts след рестарт на компютъра | Нормално е: nginx тръгва преди да намери backend-а |
| Тест не минава | Новата версия не се качва. Кажи го: така пази pipeline-ът |
| Няма интернет | Покажи видеото, после проверките в Kubernetes. Те работят без интернет |

## Въпроси и отговори
**Контейнери**
- *Каква е разликата между образ и контейнер?* Образът е готовият пакет. Контейнерът е пуснат образ.
- *Защо multi-stage build?* За компилацията трябва JDK. В крайния образ остава само Java runtime, затова е по-малък и по-сигурен.
- *Защо има `.dockerignore`?* За да не влизат в образа `.git`, `.env`, `target` и други ненужни файлове.
- *Работи ли като root?* Не. Backend е потребител 10001, frontend е `nginx`. Сървърът на базата работи като `postgres`.
- *Мрежи в docker-compose?* Две: `data` и `web`. Frontend няма достъп до базата. Данните са във volume `database`.

**Kubernetes**
- *Защо StatefulSet за базата?* Pod-ът пази името и диска си. Копието е едно, защото два PostgreSQL сървъра не могат да ползват едни и същи файлове.
- *ClusterIP или NodePort?* `database` и `backend` са ClusterIP, видими само в клъстера. `frontend` е NodePort, за да го отворя от браузъра.
- *Как frontend намира backend?* По името на Service-а `backend`. nginx препраща заявките към `/api/`.
- *ConfigMap и Secret?* ConfigMap е за обикновени настройки. Secret е за паролата, ключа за криптиране и connection string-а.
- *Криптиран ли е Secret?* Не, само base64. Затова стойностите не са в GitHub. `k8s/setup.sh` ги взима от `.env`.
- *PV и PVC?* PV е мястото на диска. PVC е заявката на базата за това място.
- *Как се обновява без спиране?* `maxSurge: 1` и `maxUnavailable: 0`: първо тръгва нов pod, старият спира чак когато новият е готов. `preStop` изчаква 5 секунди, за да спрат заявките към стария.
- *Какво са requests и limits?* Requests са ресурсите, които Kubernetes запазва за pod-а. Limit е горната граница на паметта: при превишаване контейнерът се рестартира.
- *Какво прави initContainer?* Чака базата (`pg_isready`), преди да тръгне приложението.
- *Какво е namespace?* Отделно пространство в клъстера. Всичко на Kinora е в `kinora`.
- *Защо `readOnlyRootFilesystem`?* Ако някой пробие приложението, не може да променя файловете му. Писането е само в `/tmp`.
- *Трите проби?* Startup: приложението стартира. Readiness: може да приема заявки. Liveness: ако увисне, Kubernetes го рестартира.
- *Защо два backend pod-а?* Единият отговаря, докато другият се обновява. Сесиите са в базата, затова всеки pod познава потребителя.
- *Какво пази базата?* NetworkPolicy пуска до нея само backend-а.

**CI/CD**
- *Етапите?* Build и тестове, образи и качване, deploy.
- *Защо таг с номера на commit-а?* Знам точно кой код работи и мога да се върна назад.
- *Защо self-hosted runner?* GitHub не вижда клъстера на моя компютър. Runner-ът сам пита GitHub за работа.
- *Ако тест не мине?* Pipeline-ът спира. Няма образи и няма deploy.
- *Ако новата версия не тръгне?* Старите pod-ове продължават да работят и `k8s/deploy.sh` връща предишната версия.
- *Безопасно ли е при публично repo?* Pipeline-ът тръгва само при push в main. Кодът на чужд човек чака одобрение.

**Приложението (ООП, БД, РС)**
- *Как е разделен кодът?* Controller приема заявките, Service смята и решава, Repository говори с базата.
- *Колко теста има?* Над 160. Тестовете с база пускат истински PostgreSQL в контейнер (Testcontainers).
- *Как се променя схемата на базата?* С Flyway миграции при старт. Приложена миграция не се редактира.
- *Как пазите паролите и ключовете?* Паролите са BCrypt хешове. Garmin ключът е криптиран.
