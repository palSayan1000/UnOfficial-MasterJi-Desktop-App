param(
    [switch]$SkipBuild,
    [string]$Loader,
    [string]$Destination = 'dist',
    [switch]$Installer
)
$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    if (-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to a full JDK 25 installation, such as Eclipse Temurin.' }
    if (-not $SkipBuild) {
        & mvn -B -ntp package '-Dquarkus.analytics.disabled=true'
        if ($LASTEXITCODE) { throw 'Maven build failed.' }
    }
    if (-not (Test-Path target/quarkus-app/quarkus-run.jar)) { throw 'Build the Quarkus application first.' }
    if (Test-Path (Join-Path $Destination 'MasterJi')) { throw 'Choose a fresh destination with -Destination.' }
    if ($Loader) {
        $signature = Get-AuthenticodeSignature -LiteralPath $Loader
        if ($signature.Status -ne 'Valid' -or $signature.SignerCertificate.Subject -notlike 'CN=Microsoft Corporation,*') {
            throw 'Use a signed Microsoft WebView2 x64 SDK loader.'
        }
    } elseif ($Installer) {
        throw 'Specify -Loader with the Microsoft.Web.WebView2 SDK x64 WebView2Loader.dll for a distributable build.'
    } else {
        Write-Warning 'Local build. Uses the installed Windows WSL settings WebView2 loader.'
    }
    & "$env:JAVA_HOME/bin/java.exe" '-Djava.awt.headless=true' packaging/Icon.java target/MasterJi.ico
    if ($LASTEXITCODE) { throw 'Icon generation failed.' }
    $modules = 'java.base,java.desktop,java.management,java.naming,java.net.http,java.sql,java.instrument,java.security.jgss,jdk.crypto.ec,jdk.unsupported,jdk.management,jdk.zipfs,jdk.jfr'
    # Preserve Quarkus fast-jar class loading. jpackage adds all jars in its input to the classpath.
    New-Item -ItemType Directory -Force target/launcher | Out-Null
    Copy-Item target/quarkus-app/quarkus-run.jar target/launcher/
    $version = ([xml](Get-Content -Raw -LiteralPath pom.xml)).project.version
    $packager = "$env:JAVA_HOME/bin/jpackage.exe"
    & $packager --type app-image --dest $Destination --name MasterJi --app-version $version --vendor 'MasterJi Desktop' `
        --input target/launcher --main-jar quarkus-run.jar --main-class io.quarkus.bootstrap.runner.QuarkusEntryPoint `
        --icon target/MasterJi.ico --add-modules $modules --java-options '--enable-native-access=ALL-UNNAMED' `
        --java-options '-Djava.awt.headless=true'
    if ($LASTEXITCODE) { throw 'Windows packaging failed.' }
    $app = Join-Path $Destination 'MasterJi'
    Copy-Item -Recurse -Path target/quarkus-app/app,target/quarkus-app/lib,target/quarkus-app/quarkus -Destination (Join-Path $app 'app')
    if ($Loader) { Copy-Item -LiteralPath $Loader -Destination (Join-Path $app 'app/WebView2Loader.dll') }
    $launcher = Join-Path $app 'MasterJi.exe'
    $test = Start-Process -FilePath $launcher -ArgumentList '--check-window' -PassThru -WindowStyle Hidden
    if (-not $test.WaitForExit(60000) -or $test.ExitCode -ne 0) { throw 'Packaged window check failed.' }
    Write-Host "Window check passed. Launch $launcher"
    if ($Installer) {
        & $packager --type exe --name MasterJi --app-version $version --app-image $app --dest $Destination --win-menu --win-shortcut --win-per-user-install
        if ($LASTEXITCODE) { throw 'Installer creation failed. Check WiX Toolset installation.' }
        # Keep the release URL used by the PowerShell install guide stable across versions.
        $bundle = Join-Path $Destination "MasterJi-$version.exe"
        Copy-Item -LiteralPath $bundle -Destination (Join-Path $Destination 'MasterJi-Setup.exe')
    }
} finally {
    Pop-Location
}
