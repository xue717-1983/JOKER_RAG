param([string]$OfflineDirectory = (Join-Path $PSScriptRoot '../offline'))
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $projectRoot

function Invoke-Docker {
    param([string[]]$DockerArguments)
    & docker @DockerArguments
    if ($LASTEXITCODE -ne 0) { throw "Docker command failed: docker $($DockerArguments -join ' ')" }
}

Write-Host 'Checking Docker. If this hangs, restart Windows and open Docker Desktop first.'
Invoke-Docker -DockerArguments @('info', '--format', '{{.ServerVersion}}')
$offlineImages = @(
    @{ Image = 'joker-rag-minio-source:RELEASE.2025-09-07T16-13-09Z'; Archive = 'minio-source-2025-09-07.tar' },
    @{ Image = 'maven:3.9.9-eclipse-temurin-21'; Archive = 'maven-3.9.9-java21.tar' },
    @{ Image = 'cars10/elasticvue:latest'; Archive = 'elasticvue-latest.tar' },
    @{ Image = 'docker.elastic.co/elasticsearch/elasticsearch:8.15.3'; Archive = 'elasticsearch-8.15.3.tar' },
    @{ Image = 'ollama/ollama:latest'; Archive = 'ollama-latest.tar' }
)
foreach ($item in $offlineImages) {
    & docker image inspect --format '{{.Id}}' $item.Image 2>$null | Out-Null
    if ($LASTEXITCODE -eq 0) { Write-Host "Already installed: $($item.Image)"; continue }
    $archivePath = Join-Path $OfflineDirectory $item.Archive
    if (-not (Test-Path -LiteralPath $archivePath)) { throw "Offline image archive not found: $archivePath" }
    Invoke-Docker -DockerArguments @('load', '--input', $archivePath)
}
Invoke-Docker -DockerArguments @('compose', 'config', '--quiet')
if (-not (Test-Path -LiteralPath (Join-Path $projectRoot '.tools/minio-source-20250907/go.mod'))) {
    & python (Join-Path $PSScriptRoot 'prepare-minio-source.py')
    if ($LASTEXITCODE -ne 0) { throw 'MinIO source extraction failed' }
}
Invoke-Docker -DockerArguments @('compose', '--progress', 'plain', 'build', '--pull=false', 'minio', 'elasticsearch')
Invoke-Docker -DockerArguments @('compose', 'up', '-d', '--no-build', '--pull', 'never', 'postgres', 'elasticsearch', 'minio', 'ollama')
$ollamaReady = $false
for ($attempt = 0; $attempt -lt 15; $attempt++) {
    & docker exec joker-rag-ollama ollama list 2>$null | Out-Null
    if ($LASTEXITCODE -eq 0) { $ollamaReady = $true; break }
    Start-Sleep -Seconds 2
}
if (-not $ollamaReady) { throw 'Ollama did not become ready. Check: docker compose logs ollama' }
$embeddingPath = Join-Path $OfflineDirectory 'embedding\models'
if (Test-Path -LiteralPath $embeddingPath) {
    Invoke-Docker -DockerArguments @('cp', $embeddingPath, 'joker-rag-ollama:/root/.ollama/')
}
Invoke-Docker -DockerArguments @('compose', 'up', '-d', '--no-build', '--pull', 'never')
Invoke-Docker -DockerArguments @('compose', 'ps', '-a')
Write-Host 'Frontend: http://localhost:5173/login'
Write-Host 'Backend health: http://localhost:18080/actuator/health'
Write-Host 'First startup still downloads Maven dependencies and runs npm install.'
Write-Host 'Logs: docker compose logs -f backend frontend'
