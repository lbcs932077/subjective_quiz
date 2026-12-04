[CmdletBinding(SupportsShouldProcess = $true)]
param()
$ErrorActionPreference = 'Stop'
$repoRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
foreach ($relative in @('android/app/build', 'android/build', 'android/.gradle', 'scripts/__pycache__')) {
    $path = [IO.Path]::GetFullPath((Join-Path $repoRoot $relative))
    if (!$path.StartsWith($repoRoot + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase)) { throw 'Cleanup escaped repository.' }
    if (Test-Path -LiteralPath $path) {
        if ((Get-Item -LiteralPath $path -Force).Attributes -band [IO.FileAttributes]::ReparsePoint) { throw "Refusing linked directory: $path" }
        if ($PSCmdlet.ShouldProcess($path, 'Remove generated Android build/cache directory')) { Remove-Item -LiteralPath $path -Recurse -Force }
    }
}
