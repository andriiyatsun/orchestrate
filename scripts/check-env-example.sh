#!/usr/bin/env sh
# Звіряє змінні docker-compose.yml із шаблоном .env.example:
#   1) кожна обов'язкова змінна Compose (${ІМ'Я:?}) є в .env.example;
#   2) кожен ключ .env.example використовується в docker-compose.yml (немає мертвих змінних).
# Запуск: sh scripts/check-env-example.sh [docker-compose.yml] [.env.example]

set -eu

COMPOSE_FILE="${1:-docker-compose.yml}"
ENV_EXAMPLE="${2:-.env.example}"

# $${ІМ'Я} — екранування для shell усередині контейнера, а не підстановка Compose, тож його пропускаємо.
compose_vars() {
  sed 's/\$\$[{][A-Za-z_][A-Za-z0-9_]*[}]//g' "$COMPOSE_FILE" \
    | grep -oE "[\$][{][A-Za-z_][A-Za-z0-9_]*$1" \
    | sed -E 's/^[$][{]//; s/[^A-Za-z0-9_].*$//' \
    | sort -u
}

required=$(compose_vars ':[?]')
referenced=$(compose_vars '')
example=$(grep -E '^[A-Za-z_][A-Za-z0-9_]*=' "$ENV_EXAMPLE" | cut -d= -f1 | sort -u)

status=0

for name in $required; do
  if ! printf '%s\n' "$example" | grep -qx "$name"; then
    echo "Немає в $ENV_EXAMPLE: $name (обов'язкова в $COMPOSE_FILE)" >&2
    status=1
  fi
done

for name in $example; do
  if ! printf '%s\n' "$referenced" | grep -qx "$name"; then
    echo "Не використовується в $COMPOSE_FILE: $name (є в $ENV_EXAMPLE)" >&2
    status=1
  fi
done

if [ "$status" -eq 0 ]; then
  echo "$ENV_EXAMPLE узгоджений з $COMPOSE_FILE"
fi
exit "$status"
