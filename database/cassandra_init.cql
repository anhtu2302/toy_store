CREATE KEYSPACE IF NOT EXISTS toystore_log
WITH replication = {'class': 'SimpleStrategy', 'replication_factor': 1}
AND durable_writes = true;

CREATE TABLE IF NOT EXISTS toystore_log.order_status_history (
    order_code  TEXT,
    changed_at  TIMESTAMP,
    event_id    UUID,
    from_status TEXT,
    to_status   TEXT,
    changed_by  TEXT,
    note        TEXT,
    PRIMARY KEY (order_code, changed_at, event_id)
) WITH CLUSTERING ORDER BY (changed_at DESC, event_id ASC);

CREATE TABLE IF NOT EXISTS toystore_log.user_activity_by_month (
    user_code   TEXT,
    month       TEXT,
    event_time  TIMESTAMP,
    event_id    UUID,
    action      TEXT,
    target_code TEXT,
    detail      TEXT,
    PRIMARY KEY ((user_code, month), event_time, event_id)
) WITH CLUSTERING ORDER BY (event_time DESC, event_id ASC);

CREATE TABLE IF NOT EXISTS toystore_log.product_views_by_day (
    toy_code  TEXT,
    day       TEXT,
    viewed_at TIMESTAMP,
    event_id  UUID,
    user_code TEXT,
    PRIMARY KEY ((toy_code, day), viewed_at, event_id)
) WITH CLUSTERING ORDER BY (viewed_at DESC, event_id ASC)
AND default_time_to_live = 7776000;

CREATE TABLE IF NOT EXISTS toystore_log.view_counts_by_day (
    day        TEXT,
    toy_code   TEXT,
    view_count COUNTER,
    PRIMARY KEY (day, toy_code)
);

CREATE TABLE IF NOT EXISTS toystore_log.search_logs_by_day (
    day          TEXT,
    searched_at  TIMESTAMP,
    event_id     UUID,
    keyword      TEXT,
    user_code    TEXT,
    result_count INT,
    PRIMARY KEY (day, searched_at, event_id)
) WITH CLUSTERING ORDER BY (searched_at DESC, event_id ASC)
AND default_time_to_live = 2592000;
