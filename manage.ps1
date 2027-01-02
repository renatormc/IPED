<#
.SYNOPSIS
    Useful commands for developing IPED.

.DESCRIPTION
    Usage: .\manage.ps1 <command> [options]

    Commands:
      env                       Check Java 25 + JavaFX, JAVA_HOME and git
      build   [-Clean] [-Tests] Full build (generates target\release), the web analyzer included
      quick   <modules...>      Rebuild only the given modules + iped-app (offline, no tests); with
                                web, the web analyzer is built first
      deps    <modules...>      Rebuild the given modules + all modules depending on them
      test    <module> [-Test <Class[#method]>]
                                Run the tests of a module (optionally a single class/method)
      process -Evidence <path> -Output <dir> [-Jdwp] [-Port 5005] [-- extra iped args]
                                Process evidence using the snapshot in target\release
      analyze -Output <dir> [-Jdwp] [-Port 5005]
                                Open the analysis app of a processed case
      webapi  (-Output <dir> | -Sources <json|url>) [-ApiHost 127.0.0.1] [-ApiPort 8080] [-Jdwp] [-Port 5005]
                                Serve the web API of processed case(s), using the snapshot in target\release
      web     (same options as webapi) [-ExportDir <dir>]
                                Serve the web analyzer at /, the REST API with Swagger UI at /docs and MCP
                                for AI agents at /mcp (module iped-web)
      mcp     [-Output <dir>] [-ExportDir <dir>] [-Print]
                                Open the window that sets up a case folder for Claude Code, opencode
                                or Antigravity with the MCP server (iped-web); -Print prints the
                                setup as text instead
      front   [-ApiPort 8080]   Develop the web analyzer (iped-web\frontend, Vite) against a running 'web' server
      front build               Build the web analyzer into iped-web\frontend\dist
      release                  Open the snapshot folder in Explorer
      clean                     Delete the build outputs (mvnw clean)
      help                      Show this help

    Module names can be given with or without the "iped-" prefix:
      .\manage.ps1 quick parsers engine

    -Jdwp starts IPED with the Java debug agent connecting to Eclipse, which must
    already be listening ("Remote Java Application", Socket Listen, connection
    limit 2). See ECLIPSE.md.
#>
param(
    [Parameter(Position = 0)]
    [string]$Command = 'help',

    [Parameter(Position = 1, ValueFromRemainingArguments = $true)]
    [string[]]$Rest = @(),

    [switch]$Clean,
    [switch]$Tests,
    [string]$Test,
    [string]$Evidence,
    [string]$Output,
    [switch]$Jdwp,
    [int]$Port = 5005,
    [string]$Sources,
    [string]$ApiHost = '127.0.0.1',
    [int]$ApiPort = 8080,
    [string]$ExportDir,
    [switch]$Print
)

$ErrorActionPreference = 'Stop'
$Root = $PSScriptRoot
$Mvnw = Join-Path $Root 'mvnw.cmd'

function Write-Step([string]$msg) { Write-Host "==> $msg" -ForegroundColor Cyan }
function Write-Fail([string]$msg) { Write-Host "ERROR: $msg" -ForegroundColor Red; exit 1 }

function Get-IpedVersion {
    ([xml](Get-Content (Join-Path $Root 'pom.xml') -Raw)).project.version
}

function Get-ReleaseDir {
    Join-Path $Root ("target\release\iped-" + (Get-IpedVersion))
}

# Sets JAVA_HOME for this session if it is missing, looking for a Liberica Full JDK 25.
function Initialize-Java {
    if (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) {
        $candidates = @()
        foreach ($base in @("$env:ProgramFiles\BellSoft", "$env:ProgramFiles\Java", "$env:ProgramFiles\Eclipse Adoptium")) {
            if (Test-Path $base) {
                $candidates += Get-ChildItem $base -Directory | Where-Object { $_.Name -match '25' -and (Test-Path (Join-Path $_.FullName 'bin\java.exe')) }
            }
        }
        $full = $candidates | Where-Object { $_.Name -match 'Full' } | Select-Object -First 1
        if (-not $full) { $full = $candidates | Select-Object -First 1 }
        if (-not $full) {
            Write-Fail "JAVA_HOME is not set and no JDK 25 was found. Install Liberica JDK 25 Full: https://bell-sw.com/pages/downloads/"
        }
        $env:JAVA_HOME = $full.FullName
        Write-Host "JAVA_HOME not set, using $($env:JAVA_HOME) for this session" -ForegroundColor Yellow
    }
    $bin = Join-Path $env:JAVA_HOME 'bin'
    if (-not (($env:Path -split ';') -contains $bin)) { $env:Path = "$bin;$env:Path" }
}

# Java runs in the snapshot folder, so relative paths are made absolute first.
# Device paths (\\.\PhysicalDrive0) and network paths are kept.
function Get-AbsolutePath([string]$path) {
    if ($path.StartsWith('\\')) { return $path }
    $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($path)
}

function Get-WebJar { Join-Path (Get-ReleaseDir) 'lib\iped-web.jar' }

function Get-Java { Join-Path $env:JAVA_HOME 'bin\java.exe' }

function Resolve-Modules([string[]]$names) {
    if (-not $names -or $names.Count -eq 0) { Write-Fail "Give at least one module, e.g. parsers, engine, app" }
    $modules = @()
    foreach ($n in ($names -join ',').Split(',')) {
        $n = $n.Trim()
        if (-not $n) { continue }
        if (-not $n.StartsWith('iped-')) { $n = "iped-$n" }
        if (-not (Test-Path (Join-Path $Root "$n\pom.xml"))) { Write-Fail "Unknown module: $n" }
        $modules += $n
    }
    $modules
}

function Invoke-Mvn([string[]]$mvnArgs) {
    Initialize-Java
    Write-Step ("mvnw " + ($mvnArgs -join ' '))
    Push-Location $Root
    try {
        & $Mvnw @mvnArgs
        if ($LASTEXITCODE -ne 0) { Write-Fail "Maven failed (exit code $LASTEXITCODE)" }
    } finally {
        Pop-Location
    }
}

function Get-DebugArgs {
    if ($Jdwp) { @("-agentlib:jdwp=transport=dt_socket,server=n,suspend=n,address=$Port") } else { @() }
}

function Invoke-Env {
    Initialize-Java
    $ok = $true
    Write-Host "JAVA_HOME : $env:JAVA_HOME"
    $java = Get-Java
    # Read the version from the JDK "release" file: in Windows PowerShell, redirecting the
    # stderr of "java -version" turns its lines into errors, which stop the script.
    $version = 'unknown'
    $releaseFile = Join-Path $env:JAVA_HOME 'release'
    if (Test-Path $releaseFile) {
        $line = Get-Content $releaseFile | Where-Object { $_ -like 'JAVA_VERSION=*' } | Select-Object -First 1
        if ($line) { $version = $line.Split('=')[1].Trim('"') }
    }
    Write-Host "Java      : $version"
    if ($version -notmatch '^25(\.|$)') { Write-Host "  Java 25 is required" -ForegroundColor Red; $ok = $false }
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try { $fx = & $java --list-modules 2>$null | Where-Object { $_ -like 'javafx.*' } } finally { $ErrorActionPreference = $prev }
    if ($fx) {
        Write-Host "JavaFX    : OK ($(@($fx).Count) modules)"
    } else {
        Write-Host "JavaFX    : MISSING - install the 'Full JDK' package of Liberica" -ForegroundColor Red
        $ok = $false
    }
    $git = Get-Command git -ErrorAction SilentlyContinue
    if ($git) { Write-Host "Git       : $(& git --version)" } else { Write-Host "Git       : MISSING" -ForegroundColor Red; $ok = $false }
    Write-Host "Version   : $(Get-IpedVersion)"
    $rel = Get-ReleaseDir
    if (Test-Path $rel) { Write-Host "Snapshot  : $rel" } else { Write-Host "Snapshot  : not built yet (run: .\manage.ps1 build)" -ForegroundColor Yellow }
    if (-not $ok) { exit 1 }
}

# Builds the web analyzer into iped-web\frontend\dist, which the iped-web jar serves at /.
function Build-Frontend {
    $web = Join-Path $Root 'iped-web\frontend'
    if (-not (Get-Command npm -ErrorAction SilentlyContinue)) {
        Write-Fail "npm not found: install Node.js (https://nodejs.org); the web analyzer is built with it"
    }
    Push-Location $web
    # npm writes warnings to stderr; in Windows PowerShell 'Stop' would turn them into fatal errors
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        if (-not (Test-Path (Join-Path $web 'node_modules'))) {
            Write-Step "npm install (iped-web\frontend)"
            & npm install
            if ($LASTEXITCODE -ne 0) { Write-Fail "npm install failed" }
        }
        Write-Step "npm run build (iped-web\frontend)"
        & npm run build
        if ($LASTEXITCODE -ne 0) { Write-Fail "build of the web analyzer failed" }
    } finally {
        $ErrorActionPreference = $prev
        Pop-Location
    }
}

function Invoke-Build {
    Build-Frontend
    $a = @()
    if ($Clean) { $a += 'clean' }
    $a += 'install'
    if (-not $Tests) { $a += '-DskipTests' }
    Invoke-Mvn $a
    Write-Host "Snapshot: $(Get-ReleaseDir)" -ForegroundColor Green
}

function Invoke-Quick {
    $modules = @(Resolve-Modules $Rest)
    # iped-app assembles target\release, so it is always rebuilt
    if ($modules -notcontains 'iped-app') { $modules += 'iped-app' }
    if ($modules -contains 'iped-web') { Build-Frontend }
    Invoke-Mvn @('install', '-o', '-DskipTests', '-pl', ($modules -join ','))
}

function Invoke-Deps {
    $modules = Resolve-Modules $Rest
    Invoke-Mvn @('install', '-o', '-DskipTests', '-pl', ($modules -join ','), '-amd')
}

function Invoke-Test {
    $modules = @(Resolve-Modules $Rest)
    $a = @('test', '-o', '-pl', ($modules -join ','))
    if ($Test) { $a += "-Dtest=$Test"; $a += '-Dsurefire.failIfNoSpecifiedTests=false' }
    Invoke-Mvn $a
}

function Invoke-Process {
    if (-not $Evidence) { Write-Fail "Missing -Evidence <path>" }
    if (-not $Output) { Write-Fail "Missing -Output <dir>" }
    Initialize-Java
    $rel = Get-ReleaseDir
    $jar = Join-Path $rel 'iped.jar'
    if (-not (Test-Path $jar)) { Write-Fail "Snapshot not found: $jar (run: .\manage.ps1 build)" }
    $a = @(Get-DebugArgs) + @('-jar', $jar, '-d', (Get-AbsolutePath $Evidence), '-o', (Get-AbsolutePath $Output)) + $Rest
    Write-Step ("java " + ($a -join ' '))
    Push-Location $rel
    try { & (Get-Java) @a } finally { Pop-Location }
    exit $LASTEXITCODE
}

function Invoke-Analyze {
    if (-not $Output) { Write-Fail "Missing -Output <case dir>" }
    Initialize-Java
    $jar = Join-Path $Output 'iped\lib\iped-search-app.jar'
    if (-not (Test-Path $jar)) { Write-Fail "Not a processed case: $jar not found" }
    $a = @(Get-DebugArgs) + @('-jar', $jar) + $Rest
    Write-Step ("java " + ($a -join ' '))
    & (Get-Java) @a
    exit $LASTEXITCODE
}

# Serves processed case(s) with one of the API servers of the snapshot:
# iped-webapi.jar (original web API) or iped-web (web analyzer, REST API with Swagger UI and MCP).
function Invoke-WebApi([string]$jar, [string]$page) {
    if (-not $Output -and -not $Sources) { Write-Fail "Missing -Output <case dir> or -Sources <json file|url>" }
    if ($Output -and $Sources) { Write-Fail "Use -Output or -Sources, not both" }
    $extra = @()
    if ($ExportDir) {
        if ($jar -ne (Get-WebJar)) { Write-Fail "-ExportDir is an option of web and mcp" }
        $extra += "--export-dir=$(Get-AbsolutePath $ExportDir)"
    }
    Initialize-Java
    $rel = Get-ReleaseDir
    if (-not (Test-Path $jar)) { Write-Fail "Snapshot not found: $jar (run: .\manage.ps1 build)" }

    if ($Output) {
        $case = (Resolve-Path $Output -ErrorAction SilentlyContinue).Path
        if (-not $case -or -not (Test-Path (Join-Path $case 'iped\index'))) {
            Write-Fail "Not a processed case: $(Join-Path $Output 'iped\index') not found"
        }
        # The web API reads its cases from a JSON list: [{"id": ..., "path": ...}]
        $id = Split-Path $case -Leaf
        $json = ConvertTo-Json -Compress @(@{ id = $id; path = $case })
        if (-not $json.StartsWith('[')) { $json = "[$json]" }
        $Sources = Join-Path $env:TEMP "iped-webapi-sources-$id.json"
        # UTF-8 without BOM: the JSON parser does not accept a BOM
        [System.IO.File]::WriteAllText($Sources, $json, (New-Object System.Text.UTF8Encoding $false))
        Write-Host "Sources   : $Sources (source id: $id)"
    } elseif (Test-Path -LiteralPath $Sources -PathType Leaf) {
        $Sources = Get-AbsolutePath $Sources
    }

    $a = @(Get-DebugArgs) + @('-jar', $jar, "--sources=$Sources", "--host=$ApiHost", "--port=$ApiPort") + $extra + $Rest
    Write-Step ("java " + ($a -join ' '))
    Write-Host "Open      : http://${ApiHost}:${ApiPort}$page" -ForegroundColor Green
    Write-Host "Press Ctrl+C to stop the server."
    Push-Location $rel
    # The server logs to stderr; in Windows PowerShell 'Stop' would turn those lines into fatal errors
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try { & (Get-Java) @a } finally { $ErrorActionPreference = $prev; Pop-Location }
    exit $LASTEXITCODE
}

# The web analyzer (iped-web\frontend): a React + Vite client of the 'web' server.
function Invoke-Front {
    if ($Rest -contains 'build') {
        Build-Frontend
        exit 0
    }
    $web = Join-Path $Root 'iped-web\frontend'
    if (-not (Get-Command npm -ErrorAction SilentlyContinue)) { Write-Fail "npm not found: install Node.js (https://nodejs.org)" }
    Push-Location $web
    # npm writes warnings to stderr; in Windows PowerShell 'Stop' would turn them into fatal errors
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        if (-not (Test-Path (Join-Path $web 'node_modules'))) {
            Write-Step "npm install"
            & npm install
            if ($LASTEXITCODE -ne 0) { Write-Fail "npm install failed" }
        }
        $env:IPED_API = "http://${ApiHost}:${ApiPort}"
        Write-Step "npm run dev (API: $env:IPED_API)"
        Write-Host "Start the API first in another terminal: .\manage.ps1 web -Output <case> -ApiPort $ApiPort" -ForegroundColor Yellow
        & npm run dev
    } finally {
        $ErrorActionPreference = $prev
        Pop-Location
    }
    exit $LASTEXITCODE
}

# The MCP server (iped-web) is started by the AI agent's client, over stdio. This opens
# its setup window (iped-web mcp --gui), which writes the agent's configuration in the folder of
# a case, or with -Print prints the command line and the client configuration.
function Invoke-Mcp {
    Initialize-Java
    $jar = Get-WebJar
    if (-not (Test-Path $jar)) { Write-Fail "Snapshot not found: $jar (run: .\manage.ps1 build)" }
    $java = Get-Java
    $mcpArgs = @('-jar', $jar, 'mcp')
    if ($Output) {
        $case = (Resolve-Path $Output -ErrorAction SilentlyContinue).Path
        if (-not $case -or -not (Test-Path (Join-Path $case 'iped\index'))) {
            Write-Fail "Not a processed case: $(Join-Path $Output 'iped\index') not found"
        }
        $mcpArgs += "--case=$case"
    }
    if ($ExportDir) { $mcpArgs += "--export-dir=$(Get-AbsolutePath $ExportDir)" }

    if (-not $Print) {
        # javaw: no console window; the paths are quoted for Start-Process, which joins the arguments
        $guiArgs = @($mcpArgs + '--gui' | ForEach-Object { "`"$_`"" })
        Write-Step "Opening the IPED Web window"
        Start-Process -FilePath (Join-Path $env:JAVA_HOME 'bin\javaw.exe') -ArgumentList $guiArgs
        return
    }

    $quoted = (@($java) + $mcpArgs | ForEach-Object { if ($_ -match '\s') { "`"$_`"" } else { $_ } }) -join ' '
    Write-Step "Command (the client starts it; it talks MCP on stdin/stdout)"
    Write-Host $quoted
    if (-not $Output) {
        Write-Host "No -Output: the agent opens a case with the open_case tool (give it the case folder)." -ForegroundColor Yellow
    }

    Write-Step "Claude Code (run in the folder of your project, or add --scope user)"
    Write-Host ("claude mcp add iped -- " + $quoted)

    Write-Step "opencode (opencode.json, key ""mcp"")"
    $opencode = [ordered]@{ '$schema' = 'https://opencode.ai/config.json'; mcp = [ordered]@{ iped = [ordered]@{ type = 'local'; command = @($java) + $mcpArgs; enabled = $true } } }
    Write-Host (ConvertTo-Json $opencode -Depth 5)

    Write-Step "Claude Desktop, Cursor, VS Code... (mcpServers)"
    $generic = [ordered]@{ mcpServers = [ordered]@{ iped = [ordered]@{ command = $java; args = $mcpArgs } } }
    Write-Host (ConvertTo-Json $generic -Depth 5)
}

function Invoke-Release {
    $rel = Get-ReleaseDir
    if (-not (Test-Path $rel)) { Write-Fail "Snapshot not built yet: $rel" }
    Invoke-Item $rel
}

switch ($Command.ToLower()) {
    'env'     { Invoke-Env }
    'build'   { Invoke-Build }
    'quick'   { Invoke-Quick }
    'deps'    { Invoke-Deps }
    'test'    { Invoke-Test }
    'process' { Invoke-Process }
    'analyze' { Invoke-Analyze }
    'webapi'  { Invoke-WebApi (Join-Path (Get-ReleaseDir) 'lib\iped-webapi.jar') '/swagger.json' }
    'web'     { Invoke-WebApi (Get-WebJar) '/' }
    'mcp'     { Invoke-Mcp }
    'front'   { Invoke-Front }
    'release' { Invoke-Release }
    'clean'   { Invoke-Mvn @('clean') }
    'help'    { Get-Help $PSCommandPath -Detailed }
    default   { Write-Host "Unknown command: $Command" -ForegroundColor Red; Get-Help $PSCommandPath -Detailed; exit 1 }
}
