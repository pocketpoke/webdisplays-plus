param(
    [string]$Prism = "$env:APPDATA\PrismLauncher",
    [string]$Instance = "Fabulously Optimized(2)",
    [switch]$Install
)
$ErrorActionPreference = 'Stop'
$bin = "$Prism\java\java-runtime-epsilon\bin"
$mods = "$Prism\instances\$Instance\minecraft\mods"
$api = Get-Item "$mods\fabric-api-0.170.0-26.3.jar"
$mc = "$Prism\libraries\com\mojang\minecraft\26.3\minecraft-26.3-client.jar"
$build = "$PSScriptRoot\build"
$deps = "$build\deps"
$classes = "$build\classes-$([guid]::NewGuid())"
New-Item -ItemType Directory -Force $deps,$classes | Out-Null
& "$env:windir\Microsoft.NET\Framework64\v4.0.30319\csc.exe" /nologo "/out:$build\BraveHost.exe" "$PSScriptRoot\BraveHost.cs"
if ($LASTEXITCODE) { throw 'Brave host compilation failed' }
Push-Location $deps
try {
    foreach ($file in $api.FullName) {
        & "$bin\jar.exe" xf $file META-INF/jars
        if ($LASTEXITCODE) { throw 'Dependency extraction failed' }
    }
} finally { Pop-Location }
$libs = foreach ($meta in 'net.minecraft\26.3','org.lwjgl3\3.4.3','net.fabricmc.fabric-loader\0.20.1') {
    foreach ($lib in (Get-Content "$Prism\meta\$meta.json" -Raw | ConvertFrom-Json).libraries) {
        $group,$name,$version,$classifier = $lib.name.Split(':')
        $suffix = if ($classifier) { "-$classifier" } else { '' }
        $path = "$Prism\libraries\$($group.Replace('.','\'))\$name\$version\$name-$version$suffix.jar"
        if (Test-Path $path) { $path }
    }
}
$classpath = (@($mc) + $libs) -join ';'
$classpath | Set-Content "$build\classpath.txt" -Encoding ascii
$sources = (Get-ChildItem "$PSScriptRoot\src" -Recurse -Filter *.java).FullName
& "$bin\javac.exe" -proc:none -encoding UTF-8 -cp "$classpath;$deps\META-INF\jars\*" -d $classes $sources
if ($LASTEXITCODE) { throw 'Compilation failed' }
Copy-Item "$PSScriptRoot\resources\*" $classes -Recurse
Copy-Item "$PSScriptRoot\..\LICENSE" $classes
$assets = "$classes\assets\webdisplays"
New-Item -ItemType Directory -Force "$assets\textures\block" | Out-Null
Copy-Item "$PSScriptRoot\..\src\main\resources\assets\webdisplays\textures\block\screen15.png" "$assets\textures\block"
$legacy = "$PSScriptRoot\..\src\main\resources\assets\webdisplays"
foreach ($file in 'models\item\minepad.json','textures\item\model\minepad.png') {
    New-Item -ItemType Directory -Force (Split-Path "$assets\$file") | Out-Null
    Copy-Item "$legacy\$file" "$assets\$file"
}
$mod = "$build\webdisplays-fabric-26.3.jar"
& "$bin\jar.exe" cf $mod -C $classes .
if ($LASTEXITCODE) { throw 'Packaging failed' }
Write-Output $mod
if ($Install) {
    $brave = "$Prism\instances\$Instance\minecraft\config\webdisplays-brave"
    New-Item -ItemType Directory -Force $brave | Out-Null
    Copy-Item "$build\BraveHost.exe" $brave
    Copy-Item $mod $mods
}
