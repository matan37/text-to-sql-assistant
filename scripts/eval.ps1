# Runs the evaluation set against the configured model and writes a report to eval/results.
#   .\scripts\eval.ps1                                              all 50 questions
#   .\scripts\eval.ps1 --eval.limit=10                              first 10 only
#   $env:LLM_MODEL = 'qwen2.5-coder:1.5b'; .\scripts\eval.ps1       another model
$root = Split-Path -Parent $PSScriptRoot
Push-Location $root
try {
    docker compose run --rm --build -e SPRING_PROFILES_ACTIVE=eval -v "${root}/eval:/app/eval" app @args
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
