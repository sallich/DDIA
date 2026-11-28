# DDIA HW3 — Очередь Kafka

3 Kafka-продюсера, consumer group из 3 экземпляров, PostgreSQL sink, dead letter topic для poison-событий и CLI-проверка `verify`. Реализованы at-least-once обработка, дедупликация и DLT; результаты экспериментов с отказами и ключами партиционирования приведены ниже.

## Стек

| | |
|---|---|
| Язык | Kotlin 2.4.21 |
| Сборка | Gradle 9.2.0 |
| JDK | 21 |
| Kafka | Apache Kafka 3.9.1, KRaft |
| Sink | PostgreSQL 16 через JDBC |
| Тесты | JUnit 5 + `kotlin-test` + Kafka mock clients |

## Реализация

- 3 брокера Kafka в KRaft, внутренние и host listeners
- одноразовый `kafka-init` для `events` и `events.dlt`, автосоздание топиков отключено
- 3 продюсера с `acks=all`, idempotence, `KEY_MODE=user_id|none`, логированием ошибок и flush при SIGTERM
- модель `UserEvent`, json и генератор с непрерывным `seq` для каждого пользователя
- идентификатор пользователя содержит id продюсера, поэтому один и тот же `user_id` не генерируется разными подами
- 3 консьюмера группы `events-processor` с отключённым автокоммитом
- идемпотентная запись в PostgreSQL по `event_id` и атомарный общий счётчик дублей
- 3 попытки для poison-события, синхронная отправка в DLT с причиной и исходными координатами в заголовках
- коммит следующего offset после batch, а также перед отдачей партиций при ребалансе
- безопасная обработка `onPartitionsLost`: потерянные партиции не коммитятся
- `verify`: snapshot PostgreSQL и DLT, проверка пропусков `seq`, счётчик дублей и нарушения порядка
- единый Docker-образ с командами `producer`, `consumer`, `verify`

## Доставка

Система использует at-least-once: сначала результат становится durable в PostgreSQL или `events.dlt`, затем коммитится `record.offset() + 1`. Сбой между этими шагами приводит к повторной доставке; повторная запись в sink подавляется по `event_id` и увеличивает счётчик `duplicates`.

`AUTO_OFFSET_RESET=earliest` выбран, чтобы новая consumer group читала уже накопленные события с начала топика. Эта настройка применяется только при отсутствии committed offset.

## Сборка и тесты

```bash
./gradlew test installDist
```

На Windows:

```powershell
.\gradlew.bat test installDist
```

`installDist` обязателен перед сборкой Docker-образа и после изменений кода: Dockerfile копирует готовый `build/install/ddia-events`, поэтому сборке контейнера не нужен доступ к Maven Central.

## Запуск

Скопировать `.env.example` в `.env` и заполнить `GITHUB_LOGIN`. Для текущего сценария используется `AUTO_OFFSET_RESET=earliest`.

```bash
docker compose up -d --build
docker compose ps -a
```

Команда поднимает Kafka, PostgreSQL, 3 продюсера и 3 консьюмера. `kafka-init` должен завершиться с кодом `0`.

Kafka доступна с хоста через `localhost:19092`, `localhost:19093`, `localhost:19094`.

## Проверка

```bash
docker compose build verify
docker compose --profile tools run --rm --no-deps verify
```

Первая строка содержит GitHub-логин и время. Затем печатается общая сводка и 1 строка на пользователя. `verify` читает DLT через ручное назначение партиций, без отдельной consumer group и без коммитов; повторный запуск не мешает обработчикам.

Нарушение порядка - пара записей одного пользователя, у которых более поздняя по `processed_at` имеет меньший `seq`. Записи с одинаковым `processed_at` не считаются нарушением. Повторные копии одного DLT-события схлопываются по `event_id`.

## Эксперименты

Каждый эксперимент начинается с чистых volumes: после перезапуска продюсера его in-memory `seq` начинается заново, поэтому разные запуски нельзя смешивать в одном наборе данных. Перед итоговым `verify` продюсеры останавливаются штатно, чтобы flush завершился и события в обработке дошли до sink/DLT.

### Baseline

После остановки нагрузки: `users=300`, `users_with_seq_gaps=0`, `missing_seq=0`, `dlt_events=3363`, `duplicates_discarded=0`, `order_violations=0`.

### 4.1. `kill -9` одного консьюмера

Гипотеза: После SIGKILL group coordinator потеряет связь с `consumer-1` и передаст его партицию оставшимся консьюмерам. Обработка продолжится с последнего committed offset. Повторные доставки возможны в окне между записью результата и коммитом, но дедупликация должна их подавить. После остановки нагрузки не должно быть пропусков и нарушений порядка.

Наблюдения: До отказа `events-0` принадлежала `consumer-1`, committed offset был 440 при log end 442. Примерно через 51 секунду `consumer-2` получил `events-0` в дополнение к `events-1`; первое poison-сообщение из переданной партиции в логах имеет исходный offset 503. После rebalance все 3 партиции обслуживались `consumer-2` и `consumer-3`, lag оставался небольшим.

Результат: `users=300`, `users_with_seq_gaps=0`, `missing_seq=0`, `dlt_events=103`, `duplicates_discarded=0`, `order_violations=0`.

Вывод: Обработка восстановилась без потерь и нарушения порядка. Дублей не возникло: завершение процесса не попало в окно между durable записью и commit; их отсутствие не отменяет at-least-once семантику.

Артефакты: `experiments/experiment-1-offsets-before.txt`, `experiments/experiment-1-offsets-after.txt`, `experiments/experiment-1-rebalance.log`, `experiments/experiment-1-verify.txt`.

![Партиции и offsets после перераспределения](screenshots/experiment-1-rebalance.png)

![Итоговая проверка после отказа консьюмера](screenshots/experiment-1-verify.png)

### 4.2. Остановка двух из трёх брокеров

Гипотеза: При отказе одного брокера в ISR останутся две реплики, поэтому после выборов нового лидера запись с `acks=all` и `min.insync.replicas=2` продолжится. При отказе второго брокера ISR сократится до одной реплики и запись станет недоступной. Кроме того, один оставшийся KRaft-контроллер не сможет обеспечить кворум. После восстановления кластера обработка уже принятых событий продолжится, но записи, для которых истечёт `delivery.timeout.ms=120000`, завершатся ошибкой у продюсера и создадут пропуски `seq`.

Наблюдения: До отказа лидерами партиций `events-0`, `events-1`, `events-2` были брокеры 3, 1, 2 соответственно, а каждый ISR содержал `1,2,3`. После остановки `kafka-1` все ISR сократились до `2,3`; лидер `events-1` сменился с брокера 1 на брокера 2, обработка продолжилась. После остановки `kafka-2` продюсеры получали `NOT_ENOUGH_REPLICAS` и `REQUEST_TIMED_OUT`, а команда описания топиков через `kafka-3` завершилась `TimeoutException`. В логах появились окончательные `Send failed` с причиной `TimeoutException: Expiring ... 120000 ms has passed since batch creation`. После возврата обоих брокеров ISR всех партиций восстановились до трёх реплик.

Результат: `users=300`, `users_with_seq_gaps=300`, `missing_seq=2602`, `dlt_events=131`, `duplicates_discarded=0`, `order_violations=0`.

Вывод: Отказ одного брокера кластер пережил, а при двух недоступных брокерах гарантированно подтвердить запись с заданными `acks=all` и `min.insync.replicas=2` невозможно. Продюсер не подтверждает такие записи как успешные: после исчерпания delivery timeout он сообщает об ошибке. Поскольку durable outbox и повторная отправка после окончательной ошибки не реализованы, часть событий так и не попала в Kafka, что объясняет пропуски `seq`. At-least-once на пути Kafka -> consumer -> sink/DLT сам по себе не защищает события, потерянные до записи в Kafka; для этого нужен durable outbox или иная надёжная стратегия повторной отправки.

Артефакты: `experiments/experiment-2-topics-before.txt`, `experiments/experiment-2-topics-one-down.txt`, `experiments/experiment-2-topics-two-down.txt`, `experiments/experiment-2-topics-recovered.txt`, `experiments/experiment-2-producers-two-down.log`, `experiments/experiment-2-consumers-two-down.log`, `experiments/experiment-2-verify.txt`.

![ISR и лидеры партиций после отказа первого брокера](screenshots/experiment-2-isr.png)

![Итоговая проверка после отказа двух брокеров](screenshots/experiment-2-verify.png)

### 4.3. Сравнение `KEY_MODE=user_id` и `KEY_MODE=none`

Гипотеза: С ключом `user_id` все события пользователя попадают в одну партицию при неизменном числе партиций, поэтому консьюмер обрабатывает их в порядке Kafka offsets. Без ключа события одного пользователя могут распределяться между партициями; при конкурентной обработке более поздний `seq` может быть записан раньше предыдущего. В обоих случаях после остановки нагрузки не должно быть пропусков.

Методика: 2 прогона начались с чистых volumes. Для каждого использовались 3 продюсера с нагрузкой 50 событий/с на экземпляр, 60 сек генерации, штатная остановка продюсеров и 60 сек на завершение обработки. Нагрузка была повышена по сравнению со штатной, чтобы сравнение проверяло конкурентную обработку, а не только редкие события, которые консьюмеры успевают обрабатывать по одному. Ошибок `Send failed` не было; стартовые логи подтвердили режимы `USER_ID` и `NONE`.

Результат:

| Метрика | `KEY_MODE=user_id` | `KEY_MODE=none` |
|---|---:|---:|
| `users` | 300 | 300 |
| `users_with_seq_gaps` | 0 | 0 |
| `missing_seq` | 0 | 0 |
| `dlt_events` | 52 | 73 |
| `duplicates_discarded` | 0 | 0 |
| `order_violations` | 0 | 3355 |

Вывод: В обоих режимах все сгенерированные последовательности достигли sink или DLT без пропусков и дублей. При `user_id` нарушений порядка нет, а при `none` зафиксировано 3355 пар с нарушением порядка. Следовательно, для требования сохранять порядок событий пользователя нужен ключ `user_id`; отключение ключа допускает независимую обработку его событий в разных партициях. Разное число DLT-событий связано со случайным poison rate и не влияет на этот вывод.

Артефакты: `experiments/experiment-3-user-id-producers.log`, `experiments/experiment-3-user-id-verify.txt`, `experiments/experiment-3-none-producers.log`, `experiments/experiment-3-none-verify.txt`.

![Режимы ключей и итоговое сравнение](screenshots/experiment-3-comparison.png)

## Структура

| Путь | Назначение |
|---|---|
| `src/main/kotlin/.../Event.kt` | модель события |
| `producer/` | настройки, генерация и отправка событий |
| `consumer/` | poll loop, повторы, DLT, rebalance listener и offsets |
| `sink/` | идемпотентный JDBC sink и PostgreSQL-схема |
| `verify/` | snapshot PostgreSQL/DLT и проверки |
| `docker-compose.yaml` | Kafka, PostgreSQL и экземпляры приложений |