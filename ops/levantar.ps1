# Levanta el backend de desarrollo con la IA prendida.
#
#   .\ops\levantar.ps1              # base y correo, backend local+ia
#   .\ops\levantar.ps1 -SinBackend  # solo la infraestructura; el backend se arranca aparte
#   .\ops\levantar.ps1 -SinIa       # como siempre: perfil local, sin las funciones de IA
#
# Las funciones de IA atienden con Claude y la credencial del plan de cada centro
# (docs/diseno/AKINE-ia-con-key-propia.md): no hay modelo local que levantar.
#
# Cada centro puede apagar cualquier funcion en Organizacion -> Inteligencia artificial.
[CmdletBinding()]
param(
	[switch]$SinBackend,
	[switch]$SinIa
)
# 'Continue' y no 'Stop': en PowerShell 5.1, con la salida capturada (launch.json, redireccion), el
# progreso que docker escribe por stderr se vuelve un error y cortaria el script aunque el
# comando haya terminado bien. Los comandos nativos se juzgan por $LASTEXITCODE; los cmdlets, con -ErrorAction Stop.
$ErrorActionPreference = 'Continue'
$repo = Split-Path -Parent $PSScriptRoot
Set-Location $repo

$apagarBiblioteca = $false
function Escribir-Paso([string]$texto) { Write-Host "==> $texto" -ForegroundColor Cyan }

# 1. Contenedores
$archivos = @('-f', 'compose.yaml')
$servicios = @('postgres', 'mailpit')
# Los contenedores tienen nombre fijo (akine-postgres, akine-mailpit) y pueden existir
# ya, creados desde otro checkout o worktree: para compose son de otro proyecto y `up` choca por el
# nombre. Si existe se arranca tal cual; solo se crea con compose el que falta.
$faltan = @()
foreach ($servicio in $servicios) {
	$nombre = "akine-$servicio"
	$existe = & docker ps -a --filter "name=^/$nombre$" --format '{{.Names}}'
	if ($existe) {
		& docker start $nombre | Out-Null
		Escribir-Paso "$nombre ya existia: arrancado"
	} else {
		$faltan += $servicio
	}
}
if ($faltan.Count -gt 0) {
	Escribir-Paso "docker compose up -d $($faltan -join ' ')"
	& docker compose @archivos up -d @faltan
	if ($LASTEXITCODE -ne 0) { throw 'docker compose fallo. Docker Desktop esta arrancado?' }
}

if (-not $SinIa) {
	# Embeddings de la biblioteca
	$onnx = if ($env:AKINE_BIBLIOTECA_MODELO_RUTAMODELO) { $env:AKINE_BIBLIOTECA_MODELO_RUTAMODELO } else { Join-Path $repo '..\modelos\e5-base\model.onnx' }
	if (-not (Test-Path $onnx)) {
		Write-Warning "No esta el modelo de embeddings en $onnx. La biblioteca queda apagada en este arranque."
		$apagarBiblioteca = $true
	}

	# Las funciones de IA usan la credencial de Anthropic que carga cada centro (o la plataforma), no una
	# clave del entorno: sin una credencial utilizable responden 503 asistente-sin-servicio.
}

if ($SinBackend) { Escribir-Paso 'Infraestructura lista. Backend: ./mvnw spring-boot:run "-Dspring-boot.run.profiles=local,ia"'; return }

# Backend
$perfiles = if ($SinIa) { 'local' } else { 'local,ia' }
Escribir-Paso "Backend con perfiles $perfiles"
# La biblioteca se apaga solo para este backend: la variable se restaura al salir, para que un
# arranque siguiente en la misma consola (ya con el ONNX bajado) no la herede apagada.
$antes = $env:AKINE_BIBLIOTECA_ENABLED
if ($apagarBiblioteca) { $env:AKINE_BIBLIOTECA_ENABLED = 'false' }
try {
	& .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=$perfiles"
} finally {
	$env:AKINE_BIBLIOTECA_ENABLED = $antes
}
