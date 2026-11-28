# Run after stopping the Memit server. Reads account names without changing data.
$database = Join-Path $PSScriptRoot 'data\memit.mv.db'
if (-not (Test-Path -LiteralPath $database)) {
    Write-Error 'База не найдена. Убедитесь, что сервер запускался из папки backend.'
    exit 1
}

try {
    $handle = [System.IO.File]::Open($database, 'Open', 'Read', 'None')
    $handle.Dispose()
} catch [System.IO.IOException] {
    Write-Error 'База сейчас открыта сервером. Остановите сервер клавишами Ctrl+C, затем повторите команду.'
    exit 1
}

$jdk = 'C:\Users\sagae\.jdks\ms-21.0.13.0.2\bin\java.exe'
if ($env:JAVA_HOME -and (Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin\java.exe'))) {
    $jdk = Join-Path $env:JAVA_HOME 'bin\java.exe'
}
if (-not (Test-Path -LiteralPath $jdk)) {
    Write-Error 'Не найден JDK 21. Укажите JAVA_HOME на каталог JDK 21.'
    exit 1
}

$mavenH2 = Join-Path $env:USERPROFILE '.m2\repository\com\h2database\h2'
$jar = Get-ChildItem -LiteralPath $mavenH2 -Filter 'h2-*.jar' -Recurse -File -ErrorAction SilentlyContinue |
    Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not $jar) {
    Write-Error 'Не найден драйвер H2 в Maven-кэше. Сначала запустите сборку backend.'
    exit 1
}

Push-Location $PSScriptRoot
try {
    & $jdk -cp $jar.FullName org.h2.tools.Shell -url 'jdbc:h2:file:./data/memit;IFEXISTS=TRUE' -sql 'SELECT ID, USERNAME, DISPLAY_NAME FROM USERS ORDER BY ID'
} finally {
    Pop-Location
}
