param(
    [switch]$Qa,
    [switch]$Release,
    [switch]$UnitTests,
    [switch]$InstrumentationApk,
    [switch]$Offline,
    [switch]$DryRun,
    [string]$JdkHome = $env:JAVA_HOME,
    [string]$AndroidSdk = $(if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { $env:ANDROID_SDK_ROOT }),
    [string]$Log = 'build.log'
)
$ErrorActionPreference = 'Stop'
$repoRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
if ($JdkHome) {
    if (!(Test-Path -LiteralPath (Join-Path $JdkHome 'bin/java.exe')) -and !(Test-Path -LiteralPath (Join-Path $JdkHome 'bin/java'))) { throw 'Invalid JDK path.' }
    $env:JAVA_HOME = $JdkHome
    $env:PATH = (Join-Path $JdkHome 'bin') + [IO.Path]::PathSeparator + $env:PATH
}
if ($AndroidSdk) {
    if (!(Test-Path -LiteralPath $AndroidSdk -PathType Container)) { throw 'Invalid Android SDK path.' }
    $env:ANDROID_HOME = $AndroidSdk
    $env:ANDROID_SDK_ROOT = $AndroidSdk
}
$gradleArgs = @('--no-daemon', '--max-workers=2', '--console=plain')
if ($Offline) { $gradleArgs += '--offline' }
if ($Qa) { $gradleArgs += '-PisolatedQa' }
$localRepository = Join-Path $repoRoot '.local-build/maven'
if (Test-Path -LiteralPath $localRepository) {
    $gradleArgs += @('-I', (Join-Path $PSScriptRoot 'local-repository.init.gradle'), "-Dsubjective.localRepo=$localRepository")
}
$localAapt = Join-Path $repoRoot '.local-build/aapt2.exe'
if (Test-Path -LiteralPath $localAapt) { $gradleArgs += "-Pandroid.aapt2FromMavenOverride=$localAapt" }
if ($UnitTests) { $gradleArgs += ':app:testDebugUnitTest' }
if ($Release) {
    $gradleArgs += ':app:assembleRelease'
    if ($Offline) { $gradleArgs += @('-x', 'lintVitalAnalyzeRelease', '-x', 'lintVitalRelease') }
} else {
    $gradleArgs += ':app:assembleDebug'
}
if ($InstrumentationApk) { $gradleArgs += ':app:assembleDebugAndroidTest' }
if ($DryRun) { Write-Output ([pscustomobject]@{ Directory = (Join-Path $repoRoot 'android'); Arguments = $gradleArgs }); exit 0 }
$logDirectory = Join-Path $repoRoot '.artifacts/logs'
New-Item -ItemType Directory -Path $logDirectory -Force | Out-Null
$logPath = Join-Path $logDirectory ([IO.Path]::GetFileName($Log))
$mappedDrive = $null
$buildRoot = $repoRoot
# Gradle's Windows test worker cannot load classes from some Unicode classpaths.
# Use the same alias for every build to keep Kotlin's incremental cache paths stable.
# A temporary drive alias keeps one checkout and leaves no copied source tree.
if (($IsWindows -or $env:OS -eq 'Windows_NT') -and $repoRoot -match '[^\x00-\x7F]') {
    $letter = @('Z','Y','W','V','U','T','S','R') | Where-Object { !(Get-PSDrive -Name $_ -ErrorAction SilentlyContinue) } | Select-Object -First 1
    if (!$letter) { throw 'No free drive letter is available for the Gradle unit-test classpath.' }
    $mappedDrive = "${letter}:"
    & subst.exe $mappedDrive $repoRoot
    if ($LASTEXITCODE -ne 0) { throw 'Could not create the temporary Gradle drive alias.' }
    $buildRoot = "${mappedDrive}\"
}
Push-Location (Join-Path $buildRoot 'android')
try {
    $prevErrorAction = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        if ($IsWindows -or $env:OS -eq 'Windows_NT') { & './gradlew.bat' @gradleArgs *> $logPath }
        else { & bash './gradlew' @gradleArgs *> $logPath }
        $result = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $prevErrorAction
    }
    Get-Content -LiteralPath $logPath -Tail 45
    if ($result -ne 0) { throw "Build failed ($result); see $logPath" }
    if ($Qa) {
        $definition = Get-Content -LiteralPath 'app/build.gradle.kts' -Raw -Encoding utf8
        $versionMatch = [regex]::Match($definition, 'versionName\s*=\s*"([0-9A-Za-z][0-9A-Za-z._-]*)"')
        if (!$versionMatch.Success) { throw 'Cannot determine QA artifact version.' }
        $qaDirectory = Join-Path $repoRoot ('.artifacts/qa/' + $versionMatch.Groups[1].Value)
        New-Item -ItemType Directory -Path $qaDirectory -Force | Out-Null
        Copy-Item -LiteralPath 'app/build/outputs/apk/debug/app-debug.apk' -Destination (Join-Path $qaDirectory 'app-qa.apk')
        if ($InstrumentationApk) {
            Copy-Item -LiteralPath 'app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk' -Destination (Join-Path $qaDirectory 'app-qa-test.apk')
        }
    }
    if ($Release) {
        $definition = Get-Content -LiteralPath 'app/build.gradle.kts' -Raw -Encoding utf8
        $versionMatch = [regex]::Match($definition, 'versionName\s*=\s*"([0-9A-Za-z][0-9A-Za-z._-]*)"')
        if (!$versionMatch.Success) { throw 'Cannot determine release artifact version.' }
        $ver = $versionMatch.Groups[1].Value
        $releaseDir = Join-Path $repoRoot ('.artifacts/releases/' + $ver)
        New-Item -ItemType Directory -Path $releaseDir -Force | Out-Null
        $exported = Join-Path $releaseDir ("主观题-v$ver.apk")
        Copy-Item -LiteralPath ("app/build/outputs/releases/主观题-v$ver.apk") -Destination $exported -Force
        Write-Output "Release APK: $exported"
    } else {
        Write-Output "APK: $(Join-Path $repoRoot 'android/app/build/outputs/apk/debug/app-debug.apk')"
    }
    Write-Output "Log: $logPath"
} finally {
    Pop-Location
    if ($mappedDrive) { & subst.exe $mappedDrive /D }
}
