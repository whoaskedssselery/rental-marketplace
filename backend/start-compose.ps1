$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

if (-not (Test-Path '.env')) {
    throw 'backend/.env not found. Copy .env.example to .env and set passwords and JWT_SECRET_BASE64.'
}

docker compose --env-file .env up -d --wait
if ($LASTEXITCODE -ne 0) {
    docker compose --env-file .env logs backend --tail 40
    exit $LASTEXITCODE
}

Write-Host 'Web:     http://localhost:8080/'
Write-Host 'Swagger: http://localhost:8080/swagger-ui.html'
Write-Host 'Health:  http://localhost:8080/actuator/health'
