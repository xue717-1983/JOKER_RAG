param([string]$OutputPath = (Join-Path $PSScriptRoot '../.env'))
$ErrorActionPreference = 'Stop'
$localTarget = [System.IO.Path]::GetFullPath($OutputPath)
if (Test-Path -LiteralPath $localTarget) {
    throw 'Local environment file already exists. It was not overwritten; preserve the encryption key for existing model connections.'
}
function New-LocalSecret {
    $secretBytes = New-Object byte[] 32
    $secretGenerator = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $secretGenerator.GetBytes($secretBytes) }
    finally { $secretGenerator.Dispose() }
    return [Convert]::ToBase64String($secretBytes).TrimEnd('=').Replace('+', '-').Replace('/', '_')
}
$localValues = [ordered]@{
    POSTGRES_DB = 'joker_rag'
    POSTGRES_USER = 'joker_rag'
    POSTGRES_PASSWORD = (New-LocalSecret)
    MINIO_ROOT_USER = 'joker-rag-storage'
    MINIO_ROOT_PASSWORD = (New-LocalSecret)
    JOKER_RAG_JWT_SECRET = (New-LocalSecret)
    JOKER_RAG_API_KEY_ENCRYPTION_SECRET = (New-LocalSecret)
    JOKER_RAG_DEV_ADMIN_ENABLED = 'false'
    JOKER_RAG_DEV_ADMIN_USERNAME = 'admin'
    JOKER_RAG_DEV_ADMIN_EMAIL = 'admin@example.invalid'
    JOKER_RAG_DEV_ADMIN_DISPLAY_NAME = 'Administrator'
    JOKER_RAG_DEV_ADMIN_USER_CODE = 'admin'
    JOKER_RAG_DEV_ADMIN_PASSWORD = ('Aa1!' + (New-LocalSecret))
    HOST_BIND_ADDRESS = '127.0.0.1'
    BACKEND_PORT = '18080'
}
$localLines = @('# Local runtime credentials. Never commit or share this file.')
foreach ($localEntry in $localValues.GetEnumerator()) {
    $localLines += "$($localEntry.Key)=$($localEntry.Value)"
}
$localContent = ($localLines -join "`n") + "`n"
$localStream = [System.IO.File]::Open($localTarget, [System.IO.FileMode]::CreateNew, [System.IO.FileAccess]::Write, [System.IO.FileShare]::None)
try {
    $localEncoded = (New-Object System.Text.UTF8Encoding($false)).GetBytes($localContent)
    $localStream.Write($localEncoded, 0, $localEncoded.Length)
}
finally { $localStream.Dispose() }
Write-Host 'Local configuration created. No credential values were printed.'
Write-Host 'For a first-run administrator, enable JOKER_RAG_DEV_ADMIN_ENABLED in the private file before startup.'
Write-Host 'Never regenerate an existing model-encryption key without migrating the encrypted records.'
