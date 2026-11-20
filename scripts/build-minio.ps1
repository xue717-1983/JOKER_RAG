param([string]$SourceZip = (Join-Path $PSScriptRoot '../offline/minio-RELEASE.2025-09-07T16-13-09Z.zip'))
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Push-Location -LiteralPath $projectRoot
try {
    & python (Join-Path $PSScriptRoot 'prepare-minio-source.py') $SourceZip
    if ($LASTEXITCODE -ne 0) { throw 'MinIO source extraction failed' }
    & docker build --pull=false --progress=plain --file docker/minio/Dockerfile.source --tag joker-rag-minio-source:RELEASE.2025-09-07T16-13-09Z .tools/minio-source-20250907
    if ($LASTEXITCODE -ne 0) { throw 'MinIO source build failed' }
    & docker run --rm --network none joker-rag-minio-source:RELEASE.2025-09-07T16-13-09Z --version
    if ($LASTEXITCODE -ne 0) { throw 'MinIO image version verification failed' }
}
finally { Pop-Location }
