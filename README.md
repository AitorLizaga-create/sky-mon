# Sky-Mon

Tu vpet Digimon en el móvil: el mismo juego que el D-3 casero (ESP32-C6), pasado a Android.

- Cuidados igual que en el vpet: hambre, fuerza, cacas, sueño y luz, llamadas de 120 min antes de cada error, enfermedad solo por perder combates.
- Evoluciones con las mismas condiciones, Armor con Digimentales, 135 Digimon hasta Super Definitivo.
- Entrenamiento de medidor (velocidad + columnas según la etapa), combates a 4 rondas con ataques por elemento.
- 22 zonas de aventura con jefe tras 3 victorias.
- Library, Backup (2 huecos), fondos de casa y guía de evoluciones.
- El tiempo es el real: con la app cerrada el Digimon sigue viviendo y te avisa con notificaciones.

## Compilar
Cada push compila el APK y lo publica en **Releases** (SkyMon.apk). La app avisa sola cuando hay una versión nueva.
`tools/make_assets.py` regenera `app/src/main/assets` a partir del firmware y del pack de la SD.

## Combates online
Uno crea una sala y le sale un código de 6 dígitos; el otro elige «Unirme con un código» y lo escribe.
Los móviles no se hablan directamente: pasan por un servidor de salas muy pequeño (`server/`), que corre en el servidor de casa.

En el servidor (Ubuntu): `bash server/install.sh` y abrir en el router el puerto **8790** → 192.168.1.200:8790.
La dirección se puede cambiar en la app: Más → Servidor online.

## Versión web (iPhone y cualquier navegador)
La misma app en `web/`, servida por el servidor de salas en **https://skycueva.abrdns.com:8790**.
En iPhone: abrir en Safari → Compartir → **Añadir a pantalla de inicio**, y abrirla desde ese icono (así funcionan los avisos).
Los avisos los manda el propio servidor (Web Push con claves VAPID propias, sin servicios externos).
Para actualizar el servidor: `git -C sky-mon pull` (y `sudo systemctl restart skymon` si cambió `server/`).

## Cuentas (guardar la partida en el servidor)
Nombre único + contraseña, en **SQL Server** (base de datos `SkyMon`, tabla `dbo.SkyMonUsers`).
Las contraseñas se guardan cifradas con PBKDF2 (nunca en claro). `install.sh` instala el driver ODBC y lanza `setup_db.py`,
que pide el usuario administrador del SQL Server en el propio servidor y crea un usuario `skymon` propio con permisos mínimos.
