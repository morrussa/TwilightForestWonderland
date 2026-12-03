param(
    [Parameter(ValueFromRemainingArguments = $true)]
    [string[]]$GradleArgs = @('build')
)

$ErrorActionPreference = 'Stop'
$localJdk8 = Join-Path $PSScriptRoot '.gradle/jdks/jdk8u514-b01'
$savedJdk8 = $env:JAVA_HOME_8

try {
    # Forge's mapping tools use Java 8; game/mod compilation still targets Java 17.
    if (Test-Path -LiteralPath (Join-Path $localJdk8 'bin/java.exe')) {
        $env:JAVA_HOME_8 = $localJdk8
    }
    Push-Location $PSScriptRoot
    try {
        & (Join-Path $PSScriptRoot 'gradlew.bat') @GradleArgs
        $buildExitCode = $LASTEXITCODE
    } finally {
        Pop-Location
    }
} finally {
    $env:JAVA_HOME_8 = $savedJdk8
}

exit $buildExitCode
