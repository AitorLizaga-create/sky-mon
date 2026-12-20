# Sky-Mon

Tu vpet Digimon en el móvil: el mismo juego que el D-3 casero (ESP32-C6), pasado a Android.

- Cuidados igual que en el vpet: hambre, fuerza, cacas, sueño y luz, llamadas de 120 min antes de cada error, enfermedad solo por perder combates.
- Evoluciones con las mismas condiciones, Armor con Digimentales, 135 Digimon hasta Super Definitivo.
- Entrenamiento de medidor (velocidad + columnas según la etapa), combates a 4 rondas con ataques por elemento.
- 22 zonas de aventura con jefe tras 3 victorias.
- Library, Backup (2 huecos), fondos de casa y guía de evoluciones.
- El tiempo es el real: con la app cerrada el Digimon sigue viviendo y te avisa con notificaciones.

## Compilar
Cada push compila el APK en GitHub Actions (artefacto **SkyMon-apk**).
`tools/make_assets.py` regenera `app/src/main/assets` a partir del firmware y del pack de la SD.
