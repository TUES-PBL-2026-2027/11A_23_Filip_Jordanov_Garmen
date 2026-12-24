# Kinora: описание на проекта

## Цел
Спортист ползва няколко приложения и данните му са разпръснати. Kinora ги събира на едно място: какво съм направил, какви са рекордите ми, какво да тренирам тази седмица.

## Функции
Профили с вход с парола или passkey, синхронизация с Garmin, импорт на GPX и FIT с откриване на повторения, табла по спорт, собствени карти и раздели, цел и седмичен план, група с приятели, преглед на годината, карта на маршрута, бележки, време и екипировка.

## Архитектура
Браузър → nginx (страниците и препращане на `/api`) → Java приложение (controller, service, repository) → PostgreSQL.

## Технологии
Java 25, Spring Boot, Spring Security, PostgreSQL 18, Flyway, JUnit и Testcontainers, HTML, CSS, JavaScript, Chart.js, Leaflet, Docker, Kubernetes (kind), GitHub Actions.

## Сигурност
BCrypt за пароли, криптирани ключове и маршрути, защита от CSRF, ограничение на опитите за вход, Content-Security-Policy. Подробности: [SECURITY.md](SECURITY.md).

## Стартиране
`./run.sh` (само с Docker) и после http://localhost:8081.

## Какво остава
Публикуване в интернет, тестов профил за журито, инсталиране на iPhone.

## Лиценз
GNU GPL v3, файл `LICENSE`.
