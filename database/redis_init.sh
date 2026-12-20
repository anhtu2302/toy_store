#!/bin/sh
set -eu

redis_cmd() {
  if [ -n "${REDIS_PASSWORD:-}" ]; then
    redis-cli -a "$REDIS_PASSWORD" --no-auth-warning "$@"
  else
    redis-cli "$@"
  fi
}

# Keep examples in a dedicated namespace so they do not overwrite app data.
redis_cmd DEL \
  nosql:demo:status \
  nosql:demo:cart:DEMO001 \
  nosql:demo:recent:DEMO001 \
  nosql:demo:rank:bestseller

redis_cmd SET nosql:demo:status ready EX 3600
redis_cmd HSET nosql:demo:cart:DEMO001 TOY001 2 TOY002 1
redis_cmd EXPIRE nosql:demo:cart:DEMO001 3600
redis_cmd LPUSH nosql:demo:recent:DEMO001 TOY001 TOY002
redis_cmd EXPIRE nosql:demo:recent:DEMO001 86400
redis_cmd ZADD nosql:demo:rank:bestseller 10 TOY001 5 TOY002
redis_cmd EXPIRE nosql:demo:rank:bestseller 86400
