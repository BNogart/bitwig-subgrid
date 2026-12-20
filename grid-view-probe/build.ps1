# Builds grid-view-probe with Patchbay's mod kit (docs/sdk/building.md, manual route, steps 1-8),
# then zips it and runs Patchbay's offline preparation (prepare-mod.cmd) against the installed Bitwig.
param(
    [string]$Bml = "$env:LOCALAPPDATA\PatchbayLauncher\installs\BML-0.36.0-dev.17-windows",
    [string]$Jdk = "$env:LOCALAPPDATA\jdk25-toolchain\bin",
    [string]$BitwigBin = "C:\Program Files\Bitwig Studio\bin",
    [string]$Compile = "$env:TEMP\grid-view-probe-build\bitwig617-compile.jar",
    [string]$Work = "$env:TEMP\grid-view-probe-build\work",
    [switch]$SkipPrepare
)
$ErrorActionPreference = 'Stop'
$Mod = $PSScriptRoot
$Kit = "$Bml\modkit"
$BitwigJar = "$BitwigBin\bitwig.jar"; $LibsJar = "$BitwigBin\libs.jar"
$Source = Get-Content "$Mod\mod.json" -Raw | ConvertFrom-Json
$Id = $Source.mod.id; $Version = $Source.mod.version
$Out = "$Work\out\$Id"
$Dist = "$Mod\dist"

function Invoke-Native([string]$exe, [string[]]$arguments) {
    # Judge native tools by exit code only: Windows PowerShell 5.1 turns their stderr notes into errors.
    $previous = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
    try { & $exe @arguments 2>&1 | ForEach-Object { "$_" } } finally { $ErrorActionPreference = $previous }
    if ($LASTEXITCODE -ne 0) { throw "$([IO.Path]::GetFileName($exe)) failed with exit code $LASTEXITCODE" }
}

# 1. Clean work folders
Remove-Item -Recurse -Force $Work -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force "$Work\classes", $Out, $Dist | Out-Null

# 2. Compile jar (once per Bitwig build)
if (-not (Test-Path $Compile)) {
    New-Item -ItemType Directory -Force (Split-Path $Compile) | Out-Null
    Invoke-Native "$Jdk\java.exe" @('-jar', "$Kit\bml-modkit.jar", 'compile-jar', $BitwigJar, $Compile)
}

# 3. Framework jars (classpath_mods in build.json): use the installed framework's helper.jar
$Deps = @("$Bml\mods\action-menu-composition-framework\helper.jar", "$Bml\mods\inspector-composition-framework\helper.jar")

# 4. Compile
$Classpath = (@($Compile, $LibsJar, "$Kit\bml-api.jar") + $Deps) -join ';'
$Sources = @(Get-ChildItem "$Mod\src" -Recurse -Filter *.java | ForEach-Object FullName)
Invoke-Native "$Jdk\javac.exe" (@('--release', '21', '-proc:none', '-encoding', 'UTF-8', '-implicit:none', '-sourcepath', "$Mod\src", '-cp', $Classpath, '-d', "$Work\classes") + $Sources)

# 5. Finish: checks hooks against the real Bitwig jar, writes hooks.json, rewrites bitwig.obf.X back to X
Invoke-Native "$Jdk\java.exe" (@('-jar', "$Kit\bml-modkit.jar", 'finish', "$Work\classes", "$Work\hooks.json", $BitwigJar, $LibsJar) + $Deps)

# 6. helper.jar
Invoke-Native "$Jdk\jar.exe" @('--create', '--file', "$Out\helper.jar", '-C', "$Work\classes", '.')

# 7. Finished mod.json from the source mod.json and hooks.json (building.md, "The finished mod.json")
$Hooks = Get-Content "$Work\hooks.json" -Raw | ConvertFrom-Json
$targets = [ordered]@{}
function Get-TargetId($t) {
    $json = $t | ConvertTo-Json -Compress -Depth 10
    foreach ($k in @($targets.Keys)) { if (($targets[$k] | ConvertTo-Json -Compress -Depth 10) -eq $json) { return $k } }
    $raw = if ($t.kind -eq 'class') { $t.class } else { "$($t.owner).$($t.name)" }
    $base = ($raw -replace '/', '.' -replace '\$', '_') -replace '[^A-Za-z0-9_.-]', ''
    $id = $base; $n = 2
    while ($targets.Contains($id)) { $id = "$base-$n"; $n++ }
    $targets[$id] = $t
    return $id
}
$hookList = @()
foreach ($h in @($Hooks.hooks)) {
    $entry = [ordered]@{ id = $h.id; target = (Get-TargetId $h.target); transform = $h.transform }
    if ($h.PSObject.Properties.Name -contains 'returns') { $entry.returns = $h.returns }
    if ($h.PSObject.Properties.Name -contains 'method_from') { $entry.method = @{ from_target = (Get-TargetId $h.method_from) }; $entry.body = @{ template = $h.body } }
    if ($h.PSObject.Properties.Name -contains 'match') {
        $m = $h.match
        if ($m.PSObject.Properties.Name -contains 'target') { $entry.match = [ordered]@{ opcode = $m.opcode; target = (Get-TargetId $m.target); occurrence = $m.occurrence } }
        else { $entry.match = [ordered]@{ opcode = $m.opcode; owner = $m.owner; name = $m.name; descriptor = $m.descriptor; occurrence = $m.occurrence } }
    }
    $entry.bridge = $h.bridge
    $hookList += $entry
}
$opens = @(); foreach ($a in @($Hooks.access)) { if ($a) { $opens += (Get-TargetId $a) } }
if (@($Hooks.fields).Count -gt 0 -and $Hooks.fields[0]) { throw 'This build script does not handle @AddField; none is expected' }
$finished = [ordered]@{
    manifest_version = $Source.manifest_version
    mod = $Source.mod
    built_against = $Source.built_against
}
if (@($Hooks.hook_classes).Count -gt 0) { $finished.helper = [ordered]@{ jar = 'helper.jar'; class = $Hooks.hook_classes[0] } }
$finished.targets = $targets
$finished.hooks = $hookList
if ($opens.Count -gt 0) { $finished.opens = @($opens | Sort-Object) }
foreach ($p in $Source.PSObject.Properties) { if (-not $finished.Contains($p.Name)) { $finished[$p.Name] = $p.Value } }
$json = $finished | ConvertTo-Json -Depth 20
if ($hookList.Count -eq 0) { $json = $json -replace '"hooks":\s*null', '"hooks": []' }
[IO.File]::WriteAllText("$Out\mod.json", $json, (New-Object Text.UTF8Encoding($false)))
[IO.File]::WriteAllText("$Mod\mod.finished.json", $json, (New-Object Text.UTF8Encoding($false)))
Copy-Item "$Work\hooks.json" "$Mod\hooks.last.json" -Force

# 8. README, package files, source and build.json (Patchbay mods ship their source)
Copy-Item "$Mod\README.md" $Out
Copy-Item "$Mod\BETA.md" $Out # 0.2.0: the user guide (mod.json documentation)
Copy-Item "$Mod\package\*" $Out -Recurse
Copy-Item "$Mod\src" $Out -Recurse
Copy-Item "$Mod\build.json", "$Mod\build.ps1" $Out

# Zip with the mod folder at the top (Patchbay: Mods > Add Mod...)
$Zip = "$Dist\$Id-$Version.zip"
Remove-Item $Zip -ErrorAction SilentlyContinue
# jar writes standard forward-slash entries; Windows PowerShell 5.1's Compress-Archive writes backslashes
Invoke-Native "$Jdk\jar.exe" @('--create', '--no-manifest', '--file', $Zip, '-C', "$Work\out", $Id)
Write-Output "BUILD_OK $Zip"

# Offline check: the mod plus the framework it requires, prepared against the installed Bitwig.
# Runs Patchbay's own prepare-mod.cmd from an isolated copy of the loader, so the install's
# loader\mod-runtime (the prepared result of your normal mod selection) is never overwritten.
if (-not $SkipPrepare) {
    $Iso = "$Work\isolated-bml"
    $Check = "$Iso\check-mods"
    New-Item -ItemType Directory -Force $Check, "$Iso\maps" | Out-Null
    robocopy "$Bml\loader" "$Iso\loader" /E /XD "$Bml\loader\mod-runtime" /NFL /NDL /NJH /NJS /R:1 /W:1 | Out-Null
    if ($LASTEXITCODE -ge 8) { throw 'Copying the Patchbay loader failed' }
    New-Item -ItemType Directory -Force "$Iso\loader\mod-runtime" | Out-Null
    if (Test-Path "$Bml\components") { Copy-Item "$Bml\components" "$Iso\components" -Recurse }
    Get-ChildItem "$Bml\maps" -Directory | Where-Object Name -like "windows-$($Source.built_against.bitwig_version)-*" | ForEach-Object { Copy-Item $_.FullName "$Iso\maps\$($_.Name)" -Recurse }
    Copy-Item $Out "$Check\$Id" -Recurse
    Copy-Item "$Bml\mods\action-menu-composition-framework" "$Check\action-menu-composition-framework" -Recurse
    Copy-Item "$Bml\mods\inspector-composition-framework" "$Check\inspector-composition-framework" -Recurse
    Invoke-Native "$Iso\loader\prepare-mod.cmd" @($BitwigBin, $Check)
}
