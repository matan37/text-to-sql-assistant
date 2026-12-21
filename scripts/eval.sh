#!/usr/bin/env sh
# Runs the evaluation set against the configured model and writes a report to eval/results.
#   ./scripts/eval.sh                              all 50 questions
#   ./scripts/eval.sh --eval.limit=10              first 10 only
#   LLM_MODEL=qwen2.5-coder:1.5b ./scripts/eval.sh another model
set -e
cd "$(dirname "$0")/.."
docker compose run --rm --build \
  --user "$(id -u):$(id -g)" \
  -e SPRING_PROFILES_ACTIVE=eval \
  -v "$(pwd)/eval:/app/eval" \
  app "$@"
