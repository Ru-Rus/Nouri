param()

$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    if (-not $env:JAVA_HOME -or -not (Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin/java.exe'))) {
        throw 'Set JAVA_HOME to a JDK 17+ installation before running verification.'
    }
    & .\gradlew.bat --console=plain assembleDebug testDebugUnitTest lintDebug assembleDebugAndroidTest
    if ($LASTEXITCODE -ne 0) { throw "Gradle verification failed (exit $LASTEXITCODE)." }
    $testCount = 0
    $failedCount = 0
    foreach ($result in Get-ChildItem -LiteralPath 'app/build/test-results/testDebugUnitTest' -Filter 'TEST-*.xml') {
        [xml]$report = [IO.File]::ReadAllText($result.FullName)
        $testCount += [int]$report.testsuite.tests
        $failedCount += [int]$report.testsuite.failures + [int]$report.testsuite.errors
    }
    if ($testCount -eq 0 -or $failedCount -ne 0) { throw "Unexpected JVM results: $testCount tests, $failedCount failures/errors." }
    Write-Output "$testCount JVM tests passed. Debug APK and Android test APK built."
    Get-Content -LiteralPath 'app/build/reports/lint-results-debug.txt' -Tail 1
    Write-Output 'Device tests, installation and manual acceptance were not run by this script.'
} finally { Pop-Location }
