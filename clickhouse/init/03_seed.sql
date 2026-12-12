INSERT INTO default.events
SELECT
    event_time,
    event_type,
    user_id,
    country,
    toDecimal64(
        if(
            event_type IN ('view', 'click'),
            0,
            round(100 * exp(4 * rand() / 4294967295.0), 2)
        ),
        2
    ) AS amount
FROM
(
    SELECT
        rand() % 100 AS type_draw,
        now() - toIntervalDay(90) + toIntervalSecond(rand() % 7776000) AS event_time,
        multiIf(
            type_draw < 45, 'view',
            type_draw < 70, 'click',
            type_draw < 85, 'add_to_cart',
            type_draw < 97, 'purchase',
            'refund'
        ) AS event_type,
        (rand64() % 100000) + 1 AS user_id,
        arrayElement(['RU', 'DE', 'FR', 'US', 'BR', 'IN'], (rand() % 6) + 1) AS country
    FROM numbers(10000000)
);