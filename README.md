# DDIA HW4 - Hadoop, ClickHouse и Redis

HDFS с 3 DataNode,  MapReduce-задача с combiner on/off, ClickHouse с init SQL и Redis с нагрузочным каркасом

## Реализация

- HDFS: 1 NameNode, 3 DataNode, именованные volumes и healthcheck NameNode
- `events-generator`: детерминированный потоковый CSV-генератор, целевой размер по умолчанию 250 MB, 5 типов событий, неравномерные `amount`, настраиваемая доля битых строк
- `hadoop-init`: ждёт регистрации 3 DataNode, создаёт каталоги, загружает файл в `/ddia/input/events.csv` и печатает `fsck -files -blocks -locations`
- Java MapReduce: подсчёт событий и точной суммы `amount` по типам, custom counter `BROKEN_RECORDS`, повторное использование reducer как combiner и флаг `--no-combiner`
- `hadoop/run-mapreduce.sh`: 2 повторяемых режима, отдельные output-каталоги, логи в `experiments/`, печать итоговых агрегатов и counters
- ClickHouse: фиксированная версия, volume, порты 8123/9000, явный порядок init-файлов `01_`, `02_`, `03_`
- SQL: схема, `analyst_ro` с SHA-256-хешем пароля, readonly-профиль, лимиты памяти/времени, квота 100 запросов в час, непустой пароль `default`, seed на 10000000 строк и 3 требуемых запроса
- Redis: AOF `appendonly yes`, `appendfsync everysec`, volume, `maxmemory` и выбранная политика `noeviction`
- Redis rate limiter: атомарный Lua-скрипт `INCR` + `EXPIRE`, независимые counters по пользователям и изолированный UUID-префикс для каждого прогона
- Нагрузка: параллельный `LoadRunner` с точным числом операций, сбором ошибок, расчётом throughput и отдельным подсчётом разрешённых/отклонённых запросов

## Выбранные параметры

| Параметр                    | Значение                            | Обоснование                                                                                                                                                                                              |
| --------------------------- | ----------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `DFS_REPLICATION`           | `3`                                 | Требуемый фактор репликации. После полной репликации потеря одного DataNode оставляет 2 копии блока, но делает его under-replicated до восстановления                                                    |
| `DFS_BLOCKSIZE`             | `16777216` (16 MB)                  | При 250 MB входной файл займёт примерно 16 блоков: разбиение и расположение реплик будут хорошо видны в `fsck`                                                                                           |
| `CH_PARTITION_BY`           | `toYYYYMM(event_time)`              | 90-суточный диапазон затрагивает 4 календарных месяца (получаются крупные месячные партиции без избыточной фрагментации)                                                                                 |
| `CH_ORDER_BY`               | `(event_type, event_time, user_id)` | Сортировка соответствует аналитике по типу и времени, включая фильтр `event_type = 'purchase'`. `user_id` делает порядок внутри интервала детерминированным, но не является ограничением уникальности.   |
| `REDIS_SCENARIO`            | `rate_limiter`                      | Fixed window: атомарные `INCR` + `EXPIRE` через Lua `EVAL`                                                                                                                                               |
| `REDIS_RATE_LIMIT`          | `100`                               | До 100 разрешённых запросов на пользователя за одно окно, последующие увеличивают counter, но отклоняются                                                                                                |
| `REDIS_RATE_WINDOW_SECONDS` | `60`                                | Окно начинается с первого запроса, TTL не продлевается последующими запросами                                                                                                                            |
| `REDIS_RATE_USERS`          | `16`                                | Нагрузка равномерно распределяется по `user-0`...`user-15` -> несколько потоков конкурентно изменяют одни и те же counters                                                                               |
| `REDIS_MAXMEMORY_POLICY`    | `noeviction`                        | Для rate limiter удаление counter под нагрузкой памяти незаметно открыло бы новое окно и нарушило лимит. При заполнении памяти лучше явная ошибка команды (здесь 256 MB достаточно)                      |

Все значения заданы в `.env.example`. Для запуска нужно скопировать его в `.env`:

```bash
cp .env.example .env
```

На Windows:

```powershell
Copy-Item .env.example .env
```

## Сборка и тесты

```bash
./gradlew test installDist
```

На Windows:

```powershell
.\gradlew.bat test installDist
```

`installDist` нужен перед сборкой Docker-образа и после изменений Kotlin-кода: Dockerfile копирует `build/install/ddia-hw4/lib`. Эта же сборка создаёт `build/libs/ddia-hw4-mapreduce-0.1.0-SNAPSHOT.jar` для MapReduce.

MapReduce выделен в отдельный source set и компилируется с `--release 8`, т.к. образ `apache/hadoop:3.4.1` использует Java 8.


## Запуск инфраструктуры

```bash
docker compose up --build
docker compose ps -a
```

Одноразовые `events-generator`, `hadoop-init` и `clickhouse-config` должны завершиться с кодом 0. Постоянные сервисы: NameNode, 3 DataNode, ClickHouse и Redis.

NameNode UI на `http://localhost:9870`.

Для эксперимента с отказом DataNode в `hdfs-site.xml` заданы `dfs.heartbeat.interval=3` и `dfs.namenode.heartbeat.recheck-interval=5000`. NameNode должен признать остановленный узел dead примерно через 40 сек вместо стандартных 10 мин.

## HDFS и MapReduce

Проверить входной файл и повторить `fsck`:

```bash
docker compose --profile tools run --rm --no-deps hdfs-client hdfs dfs -ls -h /ddia/input/events.csv
docker compose --profile tools run --rm --no-deps hdfs-client hdfs fsck /ddia/input/events.csv -files -blocks -locations
```

После успешного `hadoop-init` выполнить 2 прогона:

```bash
docker compose --profile tools run --rm --no-deps hdfs-client bash /opt/hw4/bin/run-mapreduce.sh with-combiner
docker compose --profile tools run --rm --no-deps hdfs-client bash /opt/hw4/bin/run-mapreduce.sh no-combiner
```

Скрипт удаляет только соответствующий старый output-каталог `/ddia/output/event-stats-<mode>`, запускает Job и печатает `part-r-00000`. Полные логи в `experiments/mapreduce-with-combiner.log` и `experiments/mapreduce-no-combiner.log`

Дополнительно после Job печатаются:

- `BROKEN_RECORDS` - число пропущенных битых строк
- `MAP_OUTPUT_RECORDS` - записи на выходе mapper
- `REDUCE_INPUT_RECORDS` - записи на входе reducer

Результаты прогонов и эксперимента с отказом DataNode: см [experiments/hdfs-experiment.md](experiments/hdfs-experiment.md).

## ClickHouse

`CLICKHOUSE_DEFAULT_ACCESS_MANAGEMENT=1` обязателен для создания SQL-пользователя, профиля и квоты из `02_users.sql`. Пароль `default` задаёт entrypoint образа, `analyst_ro` получает SHA-256-хеш пароля, readonly-профиль и доступ только на `SELECT` из `default.events`

Каталог `clickhouse/queries` монтируется в `/queries`:

```bash
docker compose exec clickhouse sh -c 'clickhouse-client --password "$CLICKHOUSE_PASSWORD" --format TSVWithNames --queries-file /queries/01_events_by_hour.sql'
docker compose exec clickhouse sh -c 'clickhouse-client --password "$CLICKHOUSE_PASSWORD" --format TSVWithNames --queries-file /queries/02_top_purchasers.sql'
docker compose exec clickhouse sh -c 'clickhouse-client --password "$CLICKHOUSE_PASSWORD" --format TSVWithNames --queries-file /queries/03_amount_quantiles.sql'
```

Результаты seed и всех 3 запросов с полными TSV см [experiments/clickhouse-experiment.md](experiments/clickhouse-experiment.md)

## Redis

Перед запуском нагрузки пересобрать distribution и образ:

```bash
./gradlew installDist
docker compose build redis-load
docker compose --profile tools run --rm redis-load
```

`RedisRateLimiter` вызывает 1 Lua `EVAL` на каждую операцию. Скрипт атомарно делает `INCR`. Если значение стало равно 1, дополнительно устанавливает `EXPIRE` -> TTL появляется на первом запросе и не продлевается последующими. Запрос разрешён, пока returned counter не превышает `REDIS_RATE_LIMIT`.

Нагрузка распределяет sequence номера по `REDIS_RATE_USERS` пользователям. Несколько потоков работают с одними и теми же ключами, а потокобезопасный `JedisPooled` используется всеми worker'ами. Каждый запуск получает UUID-префикс `ddia:hw4:rate-limiter:<run-id>` -> данные предыдущего запуска из AOF не влияют на результат. Ключи автоматически исчезают по TTL.

В выводе:

- `allowed` - запросы в пределах лимита
- `rejected` - корректно обработанные запросы сверх лимита, а не ошибки нагрузочного клиента
- `failed` - исключения Redis/клиента
- `succeeded = allowed + rejected`

При значениях по умолчанию 5000 операций, 16 пользователей и лимите 100 ожидаются `allowed=1600` и `rejected=3400`, если все запросы каждого пользователя попали в одно окно. Если выполнение пересекло границу TTL, разрешённых запросов будет больше.

Результаты нагрузочного прогона, counters и TTL: [experiments/redis-experiment.md](experiments/redis-experiment.md).

## Очистка

```bash
docker compose down -v
```

## Структура

| Путь                             | Назначение                                                                       |
| -------------------------------- |----------------------------------------------------------------------------------|
| `src/main/kotlin/.../generator/` | Настройки, модель события, фабрика и потоковый CSV-генератор                     |
| `src/main/kotlin/.../load/`      | Rate limiter, настройки Redis и параллельный нагрузочный запускатель             |
| `src/main/java/.../mapreduce/`   | CSV parser, mapper, reducer/combiner, Writable и Job                             |
| `hadoop/conf/`                   | HDFS и local MapReduce конфиги                                                   |
| `hadoop/init-hdfs.sh`            | Ожидание DataNode, загрузка CSV и `fsck`                                         |
| `hadoop/run-mapreduce.sh`        | Повторяемые прогоны combiner on/off и сохранение логов                           |
| `clickhouse/init/`               | Шаблоны схемы/пользователей и seed                                               |
| `clickhouse/queries/`            | 3 запроса                                                                        |
| `experiments/`                   | Логи, TSV-результаты, отчёты HDFS/ClickHouse/Redis и снимки вывода экспериментов |
| `docker-compose.yaml`            | Все сервисы и init-зависимости                                                   |

## Эксперименты

### HDFS

Гипотеза перед экспериментом: при `dfs.replication=3` остановка 1 DataNode оставит по 2 живые копии каждого блока. Файл останется доступным для чтения и MapReduce, но блоки станут under-replicated. После возврата узла репликация восстановится до 3

- До отказа: 3 live DataNode, 16 блоков, по 3 реплики, under-replicated 0
- После остановки DataNode-3: 2 live / 1 dead, по 2 live реплики, under-replicated 16, missing 0
- Во время отказа `hdfs dfs -cat` прочитал все 262144026 байт, а MapReduce с combiner успешно завершился. Его output совпал с baseline
- После восстановления: снова 3 live и 3 реплики каждого блока
- MapReduce: `REDUCE_INPUT_RECORDS` 80 с combiner vs 3031769 без него (результаты идентичны). Combiner объединяет записи внутри каждой map-задачи до передачи по сети -> reducer получает 16 задач x 5 типов = 80 записей вместо всех 3031769, а shuffle падает с 75309255 до 2160 байт
- [Полный отчёт и подробности экспериментов](experiments/hdfs-experiment.md).

![Три DataNode до отказа](experiments/screenshots/hdfs-01-datanodes-before.png)

![FSCK до отказа](experiments/screenshots/hdfs-02-fsck-before.png)

![DataNode-3 признан неработающим](experiments/screenshots/hdfs-03-datanode-dead.png)

![FSCK после отказа DataNode](experiments/screenshots/hdfs-04-fsck-after-failure.png)

![FSCK после восстановления](experiments/screenshots/hdfs-05-after-recovery.png)

![MapReduce с combiner](experiments/screenshots/hdfs-06-mapreduce-with-combiner.png)

![MapReduce без combiner](experiments/screenshots/hdfs-07-mapreduce-no-combiner.png)

![Чтение и MapReduce во время отказа DataNode](experiments/screenshots/hdfs-08-read-mapreduce-during-failure.png)

### ClickHouse

- Загружено 10000000 событий в 4 месячных партициях, `analyst_ro`, readonly-профиль и квота проверены в системных таблицах
- Выполнены все 3 запроса: 10805 почасовых групп, топ-10 покупателей и квантили по 6 странам. Сумма почасовой статистики = числу загруженных событий
- [Полный отчёт и TSV-результаты](experiments/clickhouse-experiment.md).

![Схема и число строк ClickHouse](experiments/screenshots/clickhouse-01-init.png)

![События по типам и часам](experiments/screenshots/clickhouse-02-events-by-hour.png)

![Топ-10 покупателей](experiments/screenshots/clickhouse-03-top-purchasers.png)

![Квантили amount по странам](experiments/screenshots/clickhouse-04-amount-quantiles.png)

### Redis

- Rate limiter реализован на атомарном Lua `INCR` + `EXPIRE`
- Нагрузка: 5000 операций по 16 пользователям при лимите 100/мин - 1600 разрешено, 3400 отклонено, 0 ошибок, все запросы уложились в одно окно
- У всех counters наблюдался TTL, после истечения окна ключи удалились автоматически (`SCAN` нашёл 0). [Полный отчёт и логи](experiments/redis-experiment.md).

![Нагрузочный тест Redis](experiments/screenshots/redis-01-load.png)

![Counters и TTL](experiments/screenshots/redis-02-counters-ttl.png)

![AOF, maxmemory и истечение окна](experiments/screenshots/redis-03-persistence-expiration.png)