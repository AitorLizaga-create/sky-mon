# Actualiza el servidor de Sky-Mon desde Windows: baja lo ultimo de GitHub y reinicia el servicio.
# Uso (en casa, en la misma red que el servidor): clic derecho > "Ejecutar con PowerShell"
#   o en una consola:  powershell -ExecutionPolicy Bypass -File .\actualizar_servidor.ps1
#
# Para no tener que escribir contrasenas nunca mas, ejecutalo UNA vez con -Configurar:
#   powershell -ExecutionPolicy Bypass -File .\actualizar_servidor.ps1 -Configurar
# Eso crea una llave SSH en este PC, la instala en el servidor y permite (solo) reiniciar skymon sin contrasena.
# Las contrasenas se escriben a mano cuando las pide; no se guardan en ningun sitio.
param(
    [string]$Servidor = "192.168.1.200",
    [string]$Usuario  = "sky",
    [string]$Repo     = "~/sky-mon",
    [switch]$Configurar
)
$destino = "$Usuario@$Servidor"

if ($Configurar) {
    $llave = Join-Path $env:USERPROFILE ".ssh\id_ed25519"
    if (-not (Test-Path $llave)) {
        Write-Host "Creando llave SSH en $llave (pulsa Enter en las preguntas)..." -ForegroundColor Cyan
        New-Item -ItemType Directory -Force -Path (Split-Path $llave) | Out-Null
        ssh-keygen -t ed25519 -f $llave -N '""'
    }
    $pub = Get-Content "$llave.pub" -Raw
    Write-Host "Instalando la llave en el servidor (te pedira la contrasena de $Usuario y luego la de sudo)..." -ForegroundColor Cyan
    $regla = "$Usuario ALL=(root) NOPASSWD: /usr/bin/systemctl restart skymon, /bin/systemctl restart skymon"
    $remoto = "mkdir -p ~/.ssh && chmod 700 ~/.ssh && grep -qxF '$($pub.Trim())' ~/.ssh/authorized_keys 2>/dev/null || echo '$($pub.Trim())' >> ~/.ssh/authorized_keys; chmod 600 ~/.ssh/authorized_keys; " +
              "echo '$regla' | sudo tee /etc/sudoers.d/skymon >/dev/null && sudo chmod 440 /etc/sudoers.d/skymon && sudo visudo -cf /etc/sudoers.d/skymon"
    ssh -t $destino $remoto
    if ($LASTEXITCODE -eq 0) { Write-Host "`nConfigurado: a partir de ahora el script no pide contrasenas." -ForegroundColor Green }
    else { Write-Host "`nAlgo ha fallado (codigo $LASTEXITCODE). Copia lo de arriba y pasamelo." -ForegroundColor Red }
    Read-Host "Pulsa Enter para cerrar"
    exit
}

Write-Host "Conectando a $destino ..." -ForegroundColor Cyan
$remoto = "set -e; git -C $Repo pull --ff-only; sudo systemctl restart skymon; sleep 2; echo; echo -n 'Estado del servicio: '; systemctl is-active skymon"
ssh -t $destino $remoto

if ($LASTEXITCODE -eq 0) {
    Write-Host "`nListo: servidor actualizado y reiniciado." -ForegroundColor Green
} else {
    Write-Host "`nAlgo ha fallado (codigo $LASTEXITCODE). Copia lo de arriba y pasamelo." -ForegroundColor Red
}
Read-Host "Pulsa Enter para cerrar"
