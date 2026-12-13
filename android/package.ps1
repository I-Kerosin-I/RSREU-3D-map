param([Parameter(Mandatory)][string]$Jdk)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
Add-Type -AssemblyName System.IO.Compression.FileSystem

function Invoke-BuildTool($tool, [string[]]$arguments) {
    & $tool @arguments
    if ($LASTEXITCODE -ne 0) { throw "$tool failed ($LASTEXITCODE)" }
}

$sdk = $env:ANDROID_HOME
if (!$sdk) { $sdk = "$env:LOCALAPPDATA\Android\Sdk" }
$tools = "$sdk\build-tools\36.0.0"
$platform = (Get-ChildItem "$sdk\platforms" -Directory |
    Where-Object Name -Match '^android-(3[5-9]|[4-9]\d)(\.0)?$' |
    Sort-Object Name -Descending | Select-Object -First 1).FullName
if (!$platform -or !(Test-Path "$tools\aapt2.exe")) { throw 'Install SDK platform 35+ and Build Tools 36.0.0' }

$out = "$PSScriptRoot\target"
$deps = "$out\dependency"
$android = "$platform\android.jar"
New-Item -ItemType Directory -Force -Path "$out\res\drawable-nodpi" | Out-Null
Copy-Item ..\assets\icons\RSREU_256.png "$out\res\drawable-nodpi\icon.png"
Invoke-BuildTool "$tools\aapt2.exe" @('compile','--dir',"$out\res",'-o',"$out\res.zip")
Invoke-BuildTool "$tools\aapt2.exe" @('link','-I',$android,'--manifest','src\main\AndroidManifest.xml',
    '-o',"$out\base.apk","$out\res.zip")

# The Android backend is an AAR. D8 needs its classes.jar and the Maven runtime jars.
$aar = [IO.Compression.ZipFile]::OpenRead("$deps\gdx-backend-android.aar")
try { [IO.Compression.ZipFileExtensions]::ExtractToFile($aar.GetEntry('classes.jar'), "$out\backend.jar", $true) }
finally { $aar.Dispose() }
$jars = @("$out\backend.jar") + @(Get-ChildItem "$deps\*.jar" -Exclude '*-natives-*' | ForEach-Object FullName)
$sources = (Get-ChildItem src\main\java -Recurse -Filter *.java).FullName
$classes = New-Item -ItemType Directory -Path "$out\classes-$([guid]::NewGuid())"
try {
    Invoke-BuildTool "$Jdk\bin\javac.exe" (@('--release','17','-encoding','UTF-8','-classpath',
        "$android;$($jars -join ';')",'-d',$classes.FullName) + $sources)
    Invoke-BuildTool "$Jdk\bin\jar.exe" @('cf',"$out\launcher.jar",'-C',$classes.FullName,'.')
} finally {
    # Only the fresh compiler output under target.
    if ($classes.Parent.FullName -eq $out) { Remove-Item -LiteralPath $classes.FullName -Recurse -Force }
}
Invoke-BuildTool "$Jdk\bin\java.exe" (@('-cp',"$tools\lib\d8.jar",'com.android.tools.r8.D8',
    '--min-api','33','--lib',$android,'--output',"$out\dex.zip","$out\launcher.jar") + $jars)

# Shader includes are classpath resources. Keep their original paths at the APK root.
$apk = [IO.Compression.ZipFile]::Open("$out\base.apk", 'Update')
function Add-ApkEntries($archive, $pattern, $prefix) {
    $source = [IO.Compression.ZipFile]::OpenRead($archive)
    try {
        foreach ($entry in $source.Entries) {
            if ($entry.FullName -notmatch $pattern) { continue }
            $inputStream = $entry.Open()
            $outputStream = $apk.CreateEntry($prefix + $entry.FullName).Open()
            try { $inputStream.CopyTo($outputStream) }
            finally { $inputStream.Dispose(); $outputStream.Dispose() }
        }
    } finally { $source.Dispose() }
}
try {
    # Explicit APK paths avoid Windows directory separators in nested assets.
    foreach ($asset in 'assets/manifest.json','assets/models/MainCampus.glb') {
        [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($apk, "$PSScriptRoot/../$asset", "assets/$asset") | Out-Null
    }
    Add-ApkEntries "$out\dex.zip" '\.dex$' ''
    Add-ApkEntries "$deps\gdx.jar" '\.glsl$' ''
    Add-ApkEntries "$deps\gltf.jar" '\.(glsl|png)$' ''
    Add-ApkEntries "$deps\gdx-platform-natives-arm64-v8a.jar" '^libgdx\.so$' 'lib/arm64-v8a/'
} finally { $apk.Dispose() }

Invoke-BuildTool "$tools\zipalign.exe" @('-f','4',"$out\base.apk","$out\aligned.apk")
$key = "$PSScriptRoot\debug.keystore"
if (!(Test-Path $key)) {
    Invoke-BuildTool "$Jdk\bin\keytool.exe" @('-genkeypair','-keystore',$key,'-storepass','android',
        '-alias','androiddebugkey','-keypass','android','-keyalg','RSA','-validity','10000','-dname','CN=Android Debug')
}
$signer = @('-jar',"$tools\lib\apksigner.jar")
$file = "$out\rsreu-debug.apk"
Invoke-BuildTool "$Jdk\bin\java.exe" ($signer + @('sign','--ks',$key,'--ks-pass','pass:android','--out',$file,"$out\aligned.apk"))
Invoke-BuildTool "$Jdk\bin\java.exe" ($signer + @('verify',$file))
Write-Host "APK: $file"
