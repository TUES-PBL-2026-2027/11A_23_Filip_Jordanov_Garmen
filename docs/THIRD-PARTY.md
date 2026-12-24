# Чужд код и лицензи

Kinora е с лиценз GNU GPL v3 ([LICENSE](../LICENSE)). В repo-то има копия на тези библиотеки, в `src/main/resources/static/vendor/`. Не сме ги променяли. При Chart.js липсва само последният ред, който сочи към source map.

| Библиотека | Версия | За какво | Лиценз | Текст на лиценза |
|---|---|---|---|---|
| [Chart.js](https://www.chartjs.org) | 4.6.4 | Диаграми | MIT | `vendor/chart.LICENSE.md` |
| [@kurkle/color](https://github.com/kurkle/color) | 0.6.6 | Цветове, вградена в Chart.js | MIT | по-долу |
| [Leaflet](https://leafletjs.com) | 1.9.4 | Карта | BSD 2-Clause | `vendor/leaflet.LICENSE` |

MIT и BSD 2-Clause са съвместими с GPL v3.

Java библиотеките (Spring Boot, Spring Security, Flyway, PostgreSQL JDBC и други) не са копирани в repo-то. Maven ги изтегля по `pom.xml` и всяка има свой лиценз.

## Външни услуги за картата и времето
Това не са библиотеки, а услуги, които приложението вика само ако потребителят ги включи.

| Услуга | За какво | Условие |
|---|---|---|
| EOX Sentinel-2 cloudless | Сателитни снимки | Само за използване без печалба |
| OpenTopoMap | Релеф | CC-BY-SA |
| OpenStreetMap | Улици и данни за картата | Посочва се авторството |
| Waymarked Trails | Писти и маршрути | Без печалба и с отворен код |
| Open-Meteo | Времето | Безплатно за некомерсиална употреба |

## Лиценз на @kurkle/color
```
The MIT License (MIT)

Copyright (c) 2018-2024 Jukka Kurkela

Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.

```
