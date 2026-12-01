<#
.SYNOPSIS
    Inicia SAMP en Modo Consola (ArrayList + archivos JSON en ./data-json) sin servidor web ni BD.
.EXAMPLE
    .\iniciar-consola.ps1
#>
$ErrorActionPreference = "Stop"

# 1. Configurar JDK 25 automáticamente
$jdkRoots = @("C:\Program Files\Eclipse Adoptium", (Join-Path $env:USERPROFILE ".jdks"))
$jdk25 = Get-ChildItem $jdkRoots -Directory -Filter "jdk-25*" -ErrorAction SilentlyContinue | Select-Object -First 1
if ($jdk25) {
    $env:JAVA_HOME = $jdk25.FullName
    $env:PATH = "$($env:JAVA_HOME)\bin;$env:PATH"
}

Write-Host "==========================================================" -ForegroundColor Cyan
Write-Host "  Iniciando SAMP en Modo Consola (ArrayList + JSON)..." -ForegroundColor Cyan
Write-Host "  Archivos de datos: .\data-json\" -ForegroundColor Gray
Write-Host "==========================================================" -ForegroundColor Cyan

& "$PSScriptRoot\mvnw.cmd" -q spring-boot:run "-Dspring-boot.run.profiles=consola"
