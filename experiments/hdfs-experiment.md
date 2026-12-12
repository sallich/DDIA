# Эксперимент HDFS и MapReduce

Кластер: NameNode и 3 DataNode на apache/hadoop:3.4.1, MapReduce LocalJobRunner

## Входные данные

- 262144026 байт (чуть больше 250 MB)
- 3031769 корректных событий и 3030 битых строк
- Репликация 3, размер блока 16777216 байт (16 MB)
- Получилось 16 блоков: 15 полных и последний размером 10485786 байт

См `generator.log`

## HDFS до отказа

После стабилизации репликации:

- 3 live DataNode
- 16 блоков, у каждого `Live_repl=3`
- средняя репликация 3.0
- under-replicated 0, missing 0, corrupt 0
- `Status: HEALTHY`

Каждый блок размещён на всех 3 DataNode. См `hdfs-datanodes-before.log`, `hdfs-before.log`.

Сразу после `dfs -put` первый `fsck` ещё показывал 2 under-replicated блока. Повторная проверка после обработки block reports показала нужное состояние. Для baseline используется стабильный `hdfs-before.log`

## Отказ DataNode-3

Контейнер `hw4-datanode-3` остановлен. Примерно через минуту NameNode показал:

- live DataNode: 2
- dead DataNode: 1 (`datanode-3`)
- все 16 блоков имеют `Live_repl=2`
- under-replicated: 16 (100%)
- средняя репликация: 2.0
- missing blocks: 0, missing replicas: 16
- blocks queued for replication: 0

Очередь репликации пуста, т.к. на 2 оставшихся узлах уже находятся обе доступные копии каждого блока, а третий живой DataNode отсутствует. `Status: HEALTHY` - отсутствие missing/corrupt блоков и доступность файла, но не выполнение целевой репликации 3.

См `hdfs-datanodes-after-failure.log`, `hdfs-after-failure.log`

## Чтение и MapReduce во время отказа

Эксперимент повторен с остановленным `datanode-3`, перед проверкой NameNode сообщил `Live datanodes (2)` и `Dead datanodes (1)`.

- `hdfs dfs -cat /ddia/input/events.csv | wc -c` вернул `READ_BYTES=262144026`: файл прочитан целиком, а не только проверен через метаданные
- MapReduce с combiner запущен с output-каталогом `/ddia/output/event-stats-datanode-failure` и завершился сообщением `Job ... completed successfully`
- Итоговые counters совпали с baseline: `MAP_OUTPUT_RECORDS=3031769`, `REDUCE_INPUT_RECORDS=80`, `BROKEN_RECORDS=3030`
- Файл результата прочитан из HDFS и совпал с `mapreduce-output-with-combiner.txt`

Для повторения Job при уже признанном dead DataNode используется отдельный output и отдельный лог -> baseline не перезаписывается:

```bash
docker compose --profile tools run --rm --no-deps \
  -e OUTPUT_PATH=/ddia/output/event-stats-datanode-failure \
  -e LOG_FILE=/opt/hw4/experiments/mapreduce-during-datanode-failure.log \
  hdfs-client bash /opt/hw4/bin/run-mapreduce.sh with-combiner
```

См `hdfs-datanodes-during-job.log`, `hdfs-read-during-failure.log`, `mapreduce-during-datanode-failure.log`, `mapreduce-output-during-datanode-failure.txt`

## Восстановление

После `docker compose start datanode-3`:

- снова 3 live DataNode
- каждый узел сообщил по 16 блоков
- все блоки снова имеют `Live_repl=3`
- under-replicated 0, missing 0, средняя репликация 3.0

Существующие реплики на DataNode-3 сохранились в named volume и снова стали доступны. См `hdfs-datanodes-after-recovery.log`, `hdfs-after-recovery.log`

## MapReduce: combiner on/off

Оба Job обработали один и тот же файл, 16 splits и 1 reducer.

| Counter                | С combiner   | Без combiner   |
| ---------------------- | -----------: | -------------: |
| Map input records      | 3034799      | 3034799        |
| Map output records     | 3031769      | 3031769        |
| Combine input records  | 3031769      | 0              |
| Combine output records | 80           | 0              |
| Reduce input records   | 80           | 3031769        |
| Reduce input groups    | 5            | 5              |
| Reduce output records  | 5            | 5              |
| Reduce shuffle bytes   | 2160         | 75309255       |
| `BROKEN_RECORDS`       | 3030         | 3030           |

80 (16 map tasks x 5 типов событий). Combiner объединяет значения внутри каждого map task до передачи reducer. Без combiner reducer получает все 3031769 промежуточных записей. Число входных записей mapper совпадает с 3031769 + 3030, а custom counter совпадает с числом битых строк генератора.
Итоговые файлы совпали.

```text
add_to_cart  454302   609439897.23
click        757276   0.00
purchase     364704   489570116.77
refund       91133    122144757.94
view         1364354  0.00
```

См `mapreduce-with-combiner.log`, `mapreduce-no-combiner.log`, `mapreduce-output-with-combiner.txt`, `mapreduce-output-no-combiner.txt`