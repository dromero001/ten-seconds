#!/bin/sh
# Pays through the running programs, stops the paying bank in the middle of a payment and checks that nothing is lost.
set -eu

ready() { curl -fsS --retry 60 --retry-delay 1 --retry-all-errors "$1" > /dev/null 2>&1; }
ready http://localhost:8100/actuator/health; ready http://localhost:8101/api/bank; ready http://localhost:8102/api/bank
ready http://localhost:8111/actuator/health

ANE=ES7090010000000000000001
JON=ES4590020000000000000001

# signs in as each one: the cookie goes in a file and the token in a header
signed_in() { # port, username
  jar=$(mktemp)
  token=$(curl -fsS -c "$jar" -b "$jar" "http://localhost:$1/api/session" | jq -r .token)
  curl -fsS -c "$jar" -b "$jar" "http://localhost:$1/api/session" -H 'Content-Type: application/json' -H "X-CSRF-TOKEN: $token" \
    -d "{\"username\":\"$2\",\"password\":\"ten-seconds\"}"
  echo "$jar"
}
as_ane() { # path and the rest for curl
  path=$1; shift
  curl -sS -c "$ane_jar" -b "$ane_jar" "http://localhost:8101$path" -H 'Content-Type: application/json' -H "X-CSRF-TOKEN: $ane_token" "$@"
}
ane_comes_in() {
  ane_jar=$(signed_in 8101 ane)
  ane_token=$(curl -fsS -c "$ane_jar" -b "$ane_jar" http://localhost:8101/api/session | jq -r .token)
}
# the controls of the demonstration go through the bank, and only Operations may use them
operations_come_in() {
  ops_jar=$(signed_in 8101 operations)
  ops_token=$(curl -fsS -c "$ops_jar" -b "$ops_jar" http://localhost:8101/api/session | jq -r .token)
}
ane_comes_in
operations_come_in
jon_jar=$(signed_in 8102 jon)

order() { # cents, and the payee's name if not Jon's
  what="\"payer\":\"$ANE\",\"payee\":\"$JON\",\"payeeName\":\"${2:-Jon Goikoetxea}\",\"amountInCents\":$1"
  code=$(as_ane /api/codes -d "{$what}" | jq -r '"\"codeId\":\"\(.id)\",\"code\":\"\(.simulatedCode)\""')
  as_ane /api/payments -H "Idempotency-Key: $(cat /proc/sys/kernel/random/uuid)" -d "{$what,$code}"
}
pay() { order "$1" | jq -r .id; }
says() { # cents, what the answer must contain, and the payee's name if not Jon's
  answer=$(order "$1" "${3:-Jon Goikoetxea}")
  case "$answer" in *"$2"*) echo "$1: $2" ;; *) echo "$1: expected $2 and got $answer"; exit 1 ;; esac
}
misbehave() {
  curl -fsS -X PUT http://localhost:8101/api/operations/faults -c "$ops_jar" -b "$ops_jar" -H 'Content-Type: application/json' \
    -H "X-CSRF-TOKEN: $ops_token" -d "{\"lossPercent\":$1,\"duplicatePercent\":0,\"delayMillis\":0,\"roles\":[\"PAYMENT_RESULT\"]}" > /dev/null
}
wait_for() {
  for _ in $(seq 60); do
    status=$(as_ane "/api/payments/$1" 2> /dev/null | jq -r .status 2> /dev/null || true)
    if [ "$status" = "$2" ]; then echo "$1 $2"; return; fi
    sleep 0.5
  done
  echo "$1 is ${status:-not answering}, not $2"; exit 1
}
balance() { curl -fsS -b "$2" "http://localhost:$1/api/accounts" | jq ".[0].balanceInCents"; }

wait_for "$(pay 1000)" COMPLETED

misbehave 100
lost=$(pay 2000)
docker compose kill bank-a
docker compose start bank-a
ready http://localhost:8101/api/bank
ane_comes_in # sessions live in the bank's memory
operations_come_in
wait_for "$lost" UNCONFIRMED
misbehave 0
wait_for "$lost" COMPLETED_LATE

# the first question may find the fraud check still waking up
for _ in $(seq 20); do case "$(order 210000)" in *HIGH_AMOUNT*) break ;; esac; sleep 0.5; done
says 210000 HIGH_AMOUNT_TO_NEW_PAYEE
# nobody here checked the name: the bank does it by itself
says 210000 NAME_DOES_NOT_MATCH "Otra Persona"
docker compose kill kafka
wait_for "$(pay 500)" COMPLETED
docker compose kill fraud-a
wait_for "$(pay 500)" COMPLETED
says 210000 CANNOT_BE_CHECKED
docker compose start kafka fraud-a
for _ in $(seq 120); do
  learnt=$(docker compose exec -T database-fraud-a psql -U app -d books -Atc "select count(*) from movement where kind = 'SENT'" || true)
  [ "$learnt" = 4 ] && break
  sleep 0.5
done
[ "$learnt" = 4 ] || { echo "the fraud check knows of $learnt payments, not 4"; exit 1; }
echo "nothing was lost while Kafka and the fraud check were down"

[ "$(balance 8101 "$ane_jar")" = 246000 ] && [ "$(balance 8102 "$jon_jar")" = 254000 ] && echo "the books agree"
