# Локальное окружение сборки. JDK, Android SDK и кэш Gradle берутся из соседнего проекта «Android TODO».
# Переменные задаются только для текущего процесса PowerShell.
# Использование:  . .\env.ps1 ; .\gradlew.bat assembleRelease

$tc = Join-Path $PSScriptRoot '..\Android TODO\.toolchain' | Resolve-Path | Select-Object -ExpandProperty Path

$env:JAVA_HOME         = Join-Path $tc 'jdk'
$env:ANDROID_HOME      = Join-Path $tc 'android-sdk'
$env:ANDROID_SDK_ROOT  = $env:ANDROID_HOME
$env:ANDROID_USER_HOME = Join-Path $tc 'android-user-home'
$env:GRADLE_USER_HOME  = Join-Path $tc 'gradle-home'
$env:TMP  = Join-Path $tc 'tmp'
$env:TEMP = $env:TMP
$fso = New-Object -ComObject Scripting.FileSystemObject
$userHome = $fso.GetFolder((Join-Path $tc 'user-home')).ShortPath
$tmpShort = $fso.GetFolder($env:TMP).ShortPath
$env:JAVA_TOOL_OPTIONS = "-Djava.io.tmpdir=$tmpShort -Duser.home=$userHome"

$env:PATH = @(
    (Join-Path $env:JAVA_HOME 'bin'),
    (Join-Path $env:ANDROID_HOME 'build-tools\36.0.0'),
    (Join-Path $env:ANDROID_HOME 'platform-tools'),
    $env:PATH
) -join ';'
