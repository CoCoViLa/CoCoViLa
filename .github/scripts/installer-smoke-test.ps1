# Installs the built .msi, opens a scheme file the way a double click does and
# checks by the window's title that the Scheme Editor opened it.
#
# usage: installer-smoke-test.ps1 <scheme file>
param([Parameter(Mandatory)] [string] $Scheme)
$ErrorActionPreference = 'Stop'

$msi = (Get-Item target/installers/*.msi).FullName
$log = Join-Path $env:RUNNER_TEMP 'install.log'
$install = Start-Process msiexec -ArgumentList '/i', "`"$msi`"", '/qn', '/l*v', "`"$log`"" -Wait -PassThru
if ($install.ExitCode -ne 0) {
    Get-Content $log -Tail 60
    throw "The installer ended with $($install.ExitCode)"
}

$file = Get-Item $Scheme
Invoke-Item $file.FullName
$titles = @()
for ($i = 0; $i -lt 60; $i++) {
    Start-Sleep 1
    $titles = @(Get-Process CoCoViLa -ErrorAction SilentlyContinue | ForEach-Object MainWindowTitle | Where-Object { $_ })
    if ($titles -like "$($file.BaseName) - *Scheme Editor*") {
        Write-Output "The scheme is open: $titles"
        # schemes are compiled against the Java classes that ecj reads through it
        $program = Get-Process CoCoViLa | Select-Object -First 1 -ExpandProperty Path
        if (-not (Test-Path (Join-Path (Split-Path $program) 'runtime/lib/jrt-fs.jar'))) {
            throw 'The Java runtime has no lib/jrt-fs.jar'
        }
        Get-Process CoCoViLa | Stop-Process -Force
        exit 0
    }
}
Get-Process CoCoViLa -ErrorAction SilentlyContinue | Format-List Id, Path, MainWindowTitle
throw "The scheme did not open. Windows: $titles"
