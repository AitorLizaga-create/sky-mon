# Actualiza el servidor de Sky-Mon desde Windows: baja lo ultimo de GitHub y reinicia el servicio.
# Uso (en casa, en la misma red que el servidor): clic derecho > "Ejecutar con PowerShell"
#   o en una consola:  powershell -ExecutionPolicy Bypass -File .\actualizar_servidor.ps1
# Te pedira la contrasena del usuario del servidor (SSH) y luego la de sudo. No se guarda en ningun sitio.
param(
    [string]$Servidor = "192.168.1.200",
    [string]$Usuario  = "sky",
    [string]$Repo     = "~/sky-mon"
)

Write-Host "Conectando a $Usuario@$Servidor ..." -ForegroundColor Cyan
$remoto = "set -e; git -C $Repo pull --ff-only; sudo systemctl restart skymon; sleep 2; echo; echo -n 'Estado del servicio: '; systemctl is-active skymon"
ssh -t "$Usuario@$Servidor" $remoto

if ($LASTEXITCODE -eq 0) {
    Write-Host "`nListo: servidor actualizado y reiniciado." -ForegroundColor Green
} else {
    Write-Host "`nAlgo ha fallado (codigo $LASTEXITCODE). Copia lo de arriba y pasamelo." -ForegroundColor Red
}
Read-Host "Pulsa Enter para cerrar"
