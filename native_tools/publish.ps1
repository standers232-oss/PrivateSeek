# Publish PrivateSeek sources and the signed APK release to GitHub.
# Token: $env:GITHUB_TOKEN or a .gh_token file next to the repo / work dir.
# Usage: powershell -ExecutionPolicy Bypass -File native_tools\publish.ps1
param(
    [string]$Repo = 'standers232-oss/PrivateSeek',
    [string]$Tag = 'v2.10.3-ps1',
    [string]$ReleaseName = 'PrivateSeek 2.10.3 — стекло и M3 Expressive',
    [string]$Apk = '',
    [switch]$SkipPush,
    [switch]$SkipRelease
)

$ErrorActionPreference = 'Stop'
$repoDir = $PSScriptRoot
if ((Split-Path -Leaf $repoDir) -eq 'native_tools') {
    $repoDir = Split-Path -Parent $repoDir
}
$workDir = Split-Path -Parent $repoDir

function Find-Up([string]$name, [int]$levels) {
    $dir = $repoDir
    for ($i = 0; $i -le $levels; $i++) {
        $p = Join-Path $dir $name
        if (Test-Path $p) { return $p }
        $dir = Split-Path -Parent $dir
    }
    return ''
}

$token = $env:GITHUB_TOKEN
if (-not $token) {
    foreach ($p in @((Join-Path $repoDir '.gh_token'), (Join-Path $workDir '.gh_token'), (Join-Path (Split-Path -Parent $workDir) '.gh_token'))) {
        if (Test-Path $p) { $token = (Get-Content $p -Raw).Trim(); break }
    }
}
if (-not $token) { throw 'GitHub token not found: set GITHUB_TOKEN or create .gh_token next to the repo.' }

if (-not $Apk) {
    foreach ($p in @((Join-Path $repoDir 'Privateseek.apk'), (Join-Path $workDir 'Privateseek.apk'), (Join-Path (Split-Path -Parent $workDir) 'Privateseek.apk'))) {
        if (Test-Path $p) { $Apk = $p; break }
    }
}
if (-not $SkipRelease -and -not $Apk) { throw 'APK not found: pass -Apk <path>.' }

$headers = @{
    Authorization = "Bearer $token"
    Accept        = 'application/vnd.github+json'
    'User-Agent'  = 'privateseek-publish'
}

if (-not $SkipPush) {
    Write-Output '[1/2] git push'
    $ask = Join-Path $env:TEMP 'ps_askpass.bat'
    $bat = @(
        '@echo off',
        'echo %1 | findstr /I "Username" >nul',
        'if %errorlevel%==0 (echo x-access-token) else (echo %PS_ASKPASS_TOKEN%)'
    ) -join "`r`n"
    Set-Content -Path $ask -Encoding ascii -Value $bat
    $env:PS_ASKPASS_TOKEN = $token
    $env:GIT_ASKPASS = $ask
    $env:GIT_TERMINAL_PROMPT = '0'
    try {
        & git -C $repoDir -c credential.helper= push origin main
        if ($LASTEXITCODE -ne 0) { throw 'git push failed' }
    } finally {
        Remove-Item $ask -Force -ErrorAction SilentlyContinue
        Remove-Item Env:PS_ASKPASS_TOKEN -ErrorAction SilentlyContinue
    }
}

if (-not $SkipRelease) {
    Write-Output '[2/2] GitHub release'
    $rel = $null
    try {
        $rel = Invoke-RestMethod "https://api.github.com/repos/$Repo/releases/tags/$Tag" -Headers $headers -TimeoutSec 40
    } catch {
        $rel = $null
    }
    if (-not $rel) {
        $sha = (Get-FileHash $Apk -Algorithm SHA256).Hash
        $notes = @(
            'Нативная модификация DeepSeek Chat 2.10.3 (307) от privateseek.',
            '',
            '- стекло и M3 Expressive во всём интерфейсе (чат, список чатов, меню);',
            '- спокойное welcome-окно Telegram-канала в блюре;',
            '- анимации меню, карточек тем, печати промпта и ответа ИИ;',
            '- системный промпт с очисткой истории/SSE;',
            '- 8 тем, включая «Сливу» и «Лёд».',
            '',
            'APK: `Privateseek.apk`',
            ('SHA-256: `' + $sha + '`')
        ) -join "`n"
        $payload = @{
            tag_name         = $Tag
            target_commitish = 'main'
            name             = $ReleaseName
            body             = $notes
            draft            = $false
            prerelease       = $false
        } | ConvertTo-Json -Depth 5
        $rel = Invoke-RestMethod "https://api.github.com/repos/$Repo/releases" -Method Post -Headers $headers `
            -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($payload)) -TimeoutSec 60
        Write-Output "created release $Tag"
    } else {
        Write-Output "release $Tag already exists"
    }

    $assetName = [IO.Path]::GetFileName($Apk)
    foreach ($a in @($rel.assets)) {
        if ($a -and $a.name -eq $assetName) {
            Invoke-RestMethod "https://api.github.com/repos/$Repo/releases/assets/$($a.id)" -Method Delete -Headers $headers -TimeoutSec 40 | Out-Null
            Write-Output "removed old asset $assetName"
        }
    }
    $url = "https://uploads.github.com/repos/$Repo/releases/$($rel.id)/assets?name=$assetName"
    $asset = Invoke-RestMethod $url -Method Post -Headers $headers `
        -ContentType 'application/vnd.android.package-archive' -InFile $Apk -TimeoutSec 600
    Write-Output "uploaded $($asset.name) ($($asset.size) bytes)"
    Write-Output "release: $($rel.html_url)"
}
