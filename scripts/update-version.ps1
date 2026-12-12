param(
    [Parameter(Mandatory)]
    [ValidateSet('update', 'feature')]
    [string] $Level
)

$ErrorActionPreference = 'Stop'
$versionFile = Join-Path (Split-Path -Parent $PSScriptRoot) 'version.txt'
$version = (Get-Content -Raw -LiteralPath $versionFile).Trim()
if ($version -notmatch '^(?<major>[1-9][0-9]*)\.(?<minor>0|[1-9][0-9]*)\.(?<patch>0|[1-9][0-9]*)$') {
    throw "Versión no válida: $version"
}

$major = [int] $Matches.major
$minor = [int] $Matches.minor
$patch = [int] $Matches.patch
if ($Level -eq 'feature') {
    $minor += 1
    $patch = 0
} else {
    $patch += 1
}
if ($major -gt 255 -or $minor -gt 255 -or $patch -gt 255) {
    throw 'La versión supera el rango admitido por las compilaciones de Android y Windows.'
}

$next = "$major.$minor.$patch"
[System.IO.File]::WriteAllText($versionFile, "$next`n")
Write-Output "v$version -> v$next"
