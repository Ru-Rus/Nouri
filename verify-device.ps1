param([string]$Serial)

$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    $adb = if ($env:ANDROID_HOME) { Join-Path $env:ANDROID_HOME 'platform-tools/adb.exe' } else { 'adb' }
    if (-not $Serial) {
        $connected = @(& $adb devices | Select-String '^\S+\s+device$' | ForEach-Object { ($_.Line -split '\s+')[0] })
        if ($connected.Count -ne 1) { throw 'Connect and authorize exactly one phone, or pass -Serial DEVICE_SERIAL.' }
        $Serial = $connected[0]
    }
    foreach ($apk in @('app/build/outputs/apk/debug/app-debug.apk', 'app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk')) {
        if (-not (Test-Path -LiteralPath $apk)) { throw "Missing $apk. Run verify-local.ps1 first." }
        Write-Output "SHA256 $((Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash) $apk"
        & $adb -s $Serial install -r $apk
        if ($LASTEXITCODE -ne 0) { throw "In-place install failed: $apk" }
    }
    Write-Output 'Keep the phone unlocked while isolated instrumentation tests run.'
    $result = @(& $adb -s $Serial shell am instrument -w com.nouri.app.test/androidx.test.runner.AndroidJUnitRunner)
    $exit = $LASTEXITCODE
    $result | Write-Output
    $text = $result -join "`n"
    if ($exit -ne 0 -or $text -notmatch 'OK \(\d+ tests?\)' -or $text -match 'FAILURES!!!|INSTRUMENTATION_FAILED|shortMsg=') {
        throw 'Device verification failed or did not complete. Inspect the instrumentation output.'
    }
    & $adb -s $Serial shell am start -n com.nouri.app/.MainActivity
    if ($LASTEXITCODE -ne 0) { throw 'Tests passed, but opening Nouri failed.' }
} finally { Pop-Location }
