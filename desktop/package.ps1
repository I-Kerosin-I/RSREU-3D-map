param(
    [Parameter(Mandatory)][string]$Jdk,
    [string]$Version = '1.0.0'
)

$ErrorActionPreference = 'Stop'
$repository = Split-Path $PSScriptRoot -Parent
$jdkPath = (Resolve-Path -LiteralPath $Jdk).Path
$jpackage = Join-Path $jdkPath 'bin/jpackage.exe'
if (!(Test-Path -LiteralPath $jpackage)) { throw 'The specified JDK does not contain jpackage.exe' }

function Invoke-PackageTool([string]$Command, [string[]]$Arguments) {
    & $Command @Arguments
    if ($LASTEXITCODE -ne 0) { throw "Packaging command failed with exit code ${LASTEXITCODE}: $Command" }
}

$previousJavaHome = $env:JAVA_HOME
Push-Location $repository
try {
    $env:JAVA_HOME = $jdkPath
    # Чистая сборка исключает устаревшие ресурсы из предыдущих сборок.
    Invoke-PackageTool 'mvn.cmd' @('-Pwindows-package', 'clean', 'package', '-q')
    $inputDirectory = Join-Path $PSScriptRoot 'target/package-input'
    $mainJar = Get-Item -LiteralPath (Join-Path $PSScriptRoot 'target/desktop-1.0-SNAPSHOT.jar')
    Copy-Item -LiteralPath $mainJar.FullName -Destination $inputDirectory

    # Каждый выпуск получает отдельную папку, чтобы сохранить предыдущие сборки.
    $output = Join-Path $repository ('artifacts/windows/' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
    New-Item -ItemType Directory -Path $output | Out-Null
    Invoke-PackageTool $jpackage @(
        '--type', 'app-image',
        '--name', 'RSREU 3D Map',
        '--app-version', $Version,
        '--vendor', 'RSREU',
        '--description', 'Interactive 3D university map',
        '--input', $inputDirectory,
        '--main-jar', $mainJar.Name,
        '--main-class', 'org.rsreu.map.desktop.DesktopLauncher',
        '--icon', (Join-Path $repository 'assets/RSREU.ico'),
        '--dest', $output,
        '--add-modules', 'java.desktop,java.net.http,java.logging,java.naming,jdk.unsupported,jdk.crypto.ec',
        '--java-options', '-Xmx1g',
        '--java-options', '-Dfile.encoding=UTF-8',
        '--java-options', '-Drsreu.manifest=$APPDIR/assets/manifest.json'
    )
    $image = Join-Path $output 'RSREU 3D Map'
    $dataDirectory = Join-Path $image 'app/assets'
    New-Item -ItemType Directory -Path $dataDirectory | Out-Null
    Copy-Item -LiteralPath (Join-Path $repository 'assets/manifest.json') -Destination $dataDirectory
    @'
РГРТУ — интерактивная 3D-карта

Распакуйте архив целиком в доступную для записи папку и запустите RSREU 3D Map.exe.
Переносите всю папку вместе с каталогами app и runtime. Java уже включена.
Сборка предназначена для Windows x64.

Карта, поиск и редактор работают без интернета. Для загрузки расписания нужен интернет.
Изменения аудиторий сохраняются в app/assets/manifest.json рядом с приложением.
Перед импортом манифеста можно сохранить копию через меню «Файл» → «Экспортировать манифест…».

Мышь — ЛКМ перемещает карту, ПКМ вращает, колесо приближает.
WASD — перемещение. Escape — снять выделение.
'@ | Set-Content -LiteralPath (Join-Path $image 'ПРОЧИТАЙТЕ.txt') -Encoding UTF8
    $archive = Join-Path $output 'RSREU-3D-Map-Windows-x64.zip'
    Compress-Archive -LiteralPath $image -DestinationPath $archive
    Get-FileHash -LiteralPath $archive -Algorithm SHA256 |
        ForEach-Object { $_.Hash + '  ' + (Split-Path $_.Path -Leaf) } |
        Set-Content -LiteralPath ($archive + '.sha256') -Encoding ASCII
    Write-Output "Application: $(Join-Path $image 'RSREU 3D Map.exe')"
    Write-Output "Archive: $archive"
} finally {
    $env:JAVA_HOME = $previousJavaHome
    Pop-Location
}
