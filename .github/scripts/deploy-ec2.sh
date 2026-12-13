
#!/usr/bin/env bash
set -Eeuo pipefail

: "${AWS_REGION:=ap-southeast-2}"
: "${EC2_INSTANCE_ID:?EC2_INSTANCE_ID is required}"
: "${ECR_REGISTRY:=116550941373.dkr.ecr.ap-southeast-2.amazonaws.com}"
: "${IMAGE_TAG:?IMAGE_TAG is required}"
: "${ALB_URL:=http://LuxeRetail-ALB-1465896889.ap-southeast-2.elb.amazonaws.com}"

if [[ ! "$IMAGE_TAG" =~ ^[0-9a-f]{40}$ ]]; then
    echo "Invalid IMAGE_TAG: expected a 40-character Git commit SHA."
    exit 1
fi

echo "--- Preparing EC2 deployment ---"
echo "Commit: $IMAGE_TAG"
echo "Instance: $EC2_INSTANCE_ID"

REMOTE_SCRIPT="$(cat <<'REMOTE'
#!/usr/bin/env bash
set -Eeuo pipefail

AWS_REGION="ap-southeast-2"
ECR_REGISTRY="116550941373.dkr.ecr.ap-southeast-2.amazonaws.com"
IMAGE_TAG="__IMAGE_TAG__"
ROLLBACK_TAG="rollback-previous"
APP_DIR="/home/ssm-user/LuxeRetailGroup-Cloud"
COMPOSE_FILE="compose.aws.yaml"

cd "$APP_DIR"

echo "--- Validate deployment configuration ---"

test -f .env
test -f "$COMPOSE_FILE"

for variable in DB_HOST DB_USERNAME DB_PASSWORD; do
    if ! grep -Eq "^${variable}=.+" .env; then
        echo "Missing required variable: $variable"
        exit 1
    fi
done

export IMAGE_TAG

docker compose -f "$COMPOSE_FILE" config --quiet

echo "--- Preserve current images for rollback ---"

OLD_INVENTORY_IMAGE=$(docker inspect --format '{{.Image}}' luxeretail-inventory)
OLD_ORDER_IMAGE=$(docker inspect --format '{{.Image}}' luxeretail-order)

docker tag "$OLD_INVENTORY_IMAGE" \
    "$ECR_REGISTRY/luxeretail-inventory:$ROLLBACK_TAG"

docker tag "$OLD_ORDER_IMAGE" \
    "$ECR_REGISTRY/luxeretail-order:$ROLLBACK_TAG"

rollback_ready=1
deployment_started=0

on_exit() {
    exit_code=$?

    if [[ "$exit_code" -ne 0 && "$deployment_started" -eq 1 && "$rollback_ready" -eq 1 ]]; then
        echo "--- Deployment failed. Rolling back both services ---"

        set +e
        export IMAGE_TAG="$ROLLBACK_TAG"

        docker compose -f "$COMPOSE_FILE" up -d --no-deps inventory-service
        inventory_rollback_status=$?

        docker compose -f "$COMPOSE_FILE" up -d --no-deps order-service
        order_rollback_status=$?

        echo "--- Rollback health checks ---"
        curl -fsS http://localhost:8081/actuator/health || true
        curl -fsS http://localhost:8082/actuator/health || true

        if [[ "$inventory_rollback_status" -ne 0 || "$order_rollback_status" -ne 0 ]]; then
            echo "WARNING: One or more rollback commands failed."
        fi
    fi

    docker logout "$ECR_REGISTRY" >/dev/null 2>&1 || true
    exit "$exit_code"
}

trap on_exit EXIT

echo "--- Authenticate with ECR ---"

aws ecr get-login-password --region "$AWS_REGION" |
    docker login --username AWS --password-stdin "$ECR_REGISTRY"

echo "--- Pull both deployment images ---"

docker compose -f "$COMPOSE_FILE" pull inventory-service order-service

wait_for_health() {
    local service="$1"
    local port="$2"
    local container="$3"
    local health_file="/tmp/${container}-health.json"

    echo "--- Waiting for $service health ---"

    for attempt in $(seq 1 45); do
        if curl -fsS "http://127.0.0.1:${port}/actuator/health" \
            -o "$health_file" 2>/dev/null &&
            python3 -c 'import json,sys; f=open(sys.argv[1]); sys.exit(0 if json.load(f).get("status") == "UP" else 1)' "$health_file"; then

            cat "$health_file"
            echo
            echo "$service is healthy."
            return 0
        fi

        sleep 2
    done

    echo "ERROR: $service failed its health check."
    docker logs --tail 80 "$container" || true
    return 1
}

deployment_started=1

echo "--- Deploy Inventory Service ---"

docker compose -f "$COMPOSE_FILE" up -d --no-deps inventory-service

wait_for_health inventory-service 8081 luxeretail-inventory

echo "--- Deploy Order Service ---"

docker compose -f "$COMPOSE_FILE" up -d --no-deps order-service

wait_for_health order-service 8082 luxeretail-order

echo "--- Verify deployed image versions ---"

EXPECTED_INVENTORY="$ECR_REGISTRY/luxeretail-inventory:$IMAGE_TAG"
EXPECTED_ORDER="$ECR_REGISTRY/luxeretail-order:$IMAGE_TAG"

ACTUAL_INVENTORY=$(docker inspect --format '{{.Config.Image}}' luxeretail-inventory)
ACTUAL_ORDER=$(docker inspect --format '{{.Config.Image}}' luxeretail-order)

if [[ "$ACTUAL_INVENTORY" != "$EXPECTED_INVENTORY" ]]; then
    echo "Inventory image verification failed."
    exit 1
fi

if [[ "$ACTUAL_ORDER" != "$EXPECTED_ORDER" ]]; then
    echo "Order image verification failed."
    exit 1
fi

echo "--- Final running containers ---"

docker ps --format 'table {{.Names}}\t{{.Image}}\t{{.Status}}'

echo "LuxeRetail deployment completed successfully."
REMOTE
)"

REMOTE_SCRIPT="${REMOTE_SCRIPT//__IMAGE_TAG__/$IMAGE_TAG}"

export REMOTE_SCRIPT

PARAM_FILE="$(mktemp)"
trap 'rm -f "$PARAM_FILE"' EXIT

python3 - "$PARAM_FILE" <<'PY'
import json
import os
import sys

with open(sys.argv[1], "w", encoding="utf-8") as file:
    json.dump({
        "commands": [os.environ["REMOTE_SCRIPT"]],
        "executionTimeout": ["900"]
    }, file)
PY

echo "--- Submit deployment through AWS SSM ---"

COMMAND_ID=$(aws ssm send-command \
    --region "$AWS_REGION" \
    --instance-ids "$EC2_INSTANCE_ID" \
    --document-name AWS-RunShellScript \
    --comment "Automated LuxeRetail deployment: $IMAGE_TAG" \
    --timeout-seconds 600 \
    --max-concurrency "1" \
    --max-errors "0" \
    --parameters "file://$PARAM_FILE" \
    --query "Command.CommandId" \
    --output text)

echo "SSM Command ID: $COMMAND_ID"

echo "--- Monitor deployment ---"

DEPLOYMENT_OK=0

for attempt in $(seq 1 90); do

    INVOCATION=$(aws ssm get-command-invocation \
        --region "$AWS_REGION" \
        --command-id "$COMMAND_ID" \
        --instance-id "$EC2_INSTANCE_ID" \
        --output json 2>/dev/null || true)

    if [[ -z "$INVOCATION" ]]; then
        sleep 10
        continue
    fi

    STATUS=$(printf '%s' "$INVOCATION" | jq -r '.Status // "Unknown"')

    case "$STATUS" in
        Success)
            echo "$INVOCATION" | jq -r '.StandardOutputContent // ""'
            DEPLOYMENT_OK=1
            break
            ;;

        Failed|Cancelled|TimedOut|Cancelling|Undeliverable|Terminated|DeliveryTimedOut|ExecutionTimedOut|Incomplete|RateExceeded)
            echo "EC2 deployment failed: $STATUS"
            echo "$INVOCATION" | jq .
            exit 1
            ;;

        *)
            sleep 10
            ;;
    esac
done

if [[ "$DEPLOYMENT_OK" -ne 1 ]]; then
    echo "ERROR: Timed out waiting for EC2 deployment."
    exit 1
fi

echo "--- Verify public APIs through ALB ---"

curl --fail --silent --show-error \
    --retry 12 --retry-delay 5 --retry-connrefused \
    "$ALB_URL/api/products" > /dev/null

echo "Inventory API: HTTP verification passed."

curl --fail --silent --show-error \
    --retry 12 --retry-delay 5 --retry-connrefused \
    "$ALB_URL/api/orders" > /dev/null

echo "Order API: HTTP verification passed."

echo "LuxeRetail CI/CD deployment successful."
