#!/usr/bin/env sh

BASE_URL="${BASE_URL:-http://localhost:8080}"
ACTUATOR="$BASE_URL/actuator"
LOGGER="${LOGGER:-genius.project.orchestrate.audit}"
ADMIN_USER="${ADMIN_USER:-dev.admin@orchestrate.test}"
ADMIN_PASSWORD="${ADMIN_PASSWORD:-dev-password-123}"
USER_EMAIL="${USER_EMAIL:-dev.resident@orchestrate.test}"
USER_PASSWORD="${USER_PASSWORD:-dev-password-123}"
OWNER_EMAIL="${OWNER_EMAIL:-dev.owner@orchestrate.test}"
OWNER_PASSWORD="${OWNER_PASSWORD:-dev-password-123}"
FAILED=0

json_field() {
    printf '%s' "$1" | tr -d '\r\n' | sed -n "s/.*\"$2\"[[:space:]]*:[[:space:]]*\"\([^\"]*\)\".*/\1/p"
}

check() {
    if [ "$2" = "$3" ]; then
        printf 'OK    %-62s %s\n' "$1" "$3"
    else
        printf 'FAIL  %-62s очікувалось %s, отримано %s\n' "$1" "$2" "$3"
        FAILED=1
    fi
}

status() {
    curl -s -o /dev/null -w '%{http_code}' "$@"
}

echo "== Частина 1. Доступ до Actuator ($ACTUATOR) =="

check "GET /health без пароля (публічний)"            200 "$(status "$ACTUATOR/health")"
check "GET /info без пароля (публічний)"              200 "$(status "$ACTUATOR/info")"
check "GET /loggers без пароля"                       401 "$(status "$ACTUATOR/loggers")"
check "GET /metrics без пароля"                       401 "$(status "$ACTUATOR/metrics")"
check "GET /env без пароля (не експонований)"         401 "$(status "$ACTUATOR/env")"
check "GET /loggers з хибним паролем"                 401 "$(status -u "$ADMIN_USER:wrong-password" "$ACTUATOR/loggers")"

check "GET /loggers від звичайного користувача (Basic)" 403 "$(status -u "$USER_EMAIL:$USER_PASSWORD" "$ACTUATOR/loggers")"
check "GET /loggers від ADMIN"                        200 "$(status -u "$ADMIN_USER:$ADMIN_PASSWORD" "$ACTUATOR/loggers")"
check "GET /metrics від ADMIN"                        200 "$(status -u "$ADMIN_USER:$ADMIN_PASSWORD" "$ACTUATOR/metrics")"
check "GET /env від ADMIN (не експонований)"          404 "$(status -u "$ADMIN_USER:$ADMIN_PASSWORD" "$ACTUATOR/env")"
check "GET /api/v1/households без токена"             401 "$(status "$BASE_URL/api/v1/households")"

echo
echo "GET /actuator/health (анонімно):"
curl -s "$ACTUATOR/health"; echo
echo "GET /actuator/health (ADMIN, деталі показано when-authorized):"
curl -s -u "$ADMIN_USER:$ADMIN_PASSWORD" "$ACTUATOR/health"; echo

echo
echo "== Частина 2. Динамічна зміна рівня логування ($LOGGER) =="

OWNER_LOGIN="$(curl -s -X POST "$BASE_URL/api/v1/auth/login" -H 'Content-Type: application/json' \
    -d "{\"username\":\"$OWNER_EMAIL\",\"password\":\"$OWNER_PASSWORD\"}")"
TOKEN="$(json_field "$OWNER_LOGIN" token)"
[ -z "$TOKEN" ] && TOKEN="$(json_field "$OWNER_LOGIN" accessToken)"
if [ -z "$TOKEN" ]; then
    echo "FAIL  не вдалося отримати JWT власника; відповідь: $OWNER_LOGIN"
    exit 1
fi

business_operation() {
    status -X POST "$BASE_URL/api/v1/households" \
        -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
        -d "{\"name\":\"Actuator check $(date +%s)\"}"
}

echo "1) Поточний рівень:"
curl -s -u "$ADMIN_USER:$ADMIN_PASSWORD" "$ACTUATOR/loggers/$LOGGER"; echo
echo "2) Бізнес-операція на INFO (DEBUG-рядків аспекту в консолі бути не має)"
echo "   >>> MARK: операція до зміни рівня"
check "POST /api/v1/households" 201 "$(business_operation)"

echo "3) Зміна рівня на DEBUG без перезапуску:"
check "POST /loggers/$LOGGER {DEBUG}" 204 "$(status -X POST -u "$ADMIN_USER:$ADMIN_PASSWORD" \
    -H 'Content-Type: application/json' -d '{"configuredLevel":"DEBUG"}' "$ACTUATOR/loggers/$LOGGER")"
curl -s -u "$ADMIN_USER:$ADMIN_PASSWORD" "$ACTUATOR/loggers/$LOGGER"; echo

echo "4) Бізнес-операція на DEBUG (у консолі мають з'явитись 'Audited operation started/finished')"
echo "   >>> MARK: операція після зміни рівня"
check "POST /api/v1/households" 201 "$(business_operation)"

echo "5) Скидання рівня:"
check "POST /loggers/$LOGGER {null}" 204 "$(status -X POST -u "$ADMIN_USER:$ADMIN_PASSWORD" \
    -H 'Content-Type: application/json' -d '{"configuredLevel":null}' "$ACTUATOR/loggers/$LOGGER")"
curl -s -u "$ADMIN_USER:$ADMIN_PASSWORD" "$ACTUATOR/loggers/$LOGGER"; echo

echo
if [ "$FAILED" -eq 0 ]; then
    echo "Усі перевірки пройдені."
else
    echo "Є невдалі перевірки."
    exit 1
fi
