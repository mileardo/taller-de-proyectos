# Mi Bóveda

Bóveda personal de contraseñas para Android. Funciona 100% en el celular:
sin cuenta, sin nube y sin internet (la app no pide permiso de internet
ni ningún otro permiso).

## Descargar

Cada versión está en **Releases**, con su APK descargable y la lista de
cambios de esa versión. Elige la que quieras bajar; la más nueva es la
recomendada.

## Instalar

1. Descarga `mi-boveda.apk` de la versión que elijas.
2. Ábrelo en tu Android y permite instalar apps de fuentes externas
   cuando el sistema lo pida.
3. Al abrirla por primera vez creas tu contraseña maestra (mínimo 8
   caracteres; mejor una frase larga que recuerdes). La escribes dos
   veces para confirmar.
4. **Ojo:** si olvidas la contraseña maestra, no hay recuperación.
   Anótala en papel y guárdala en un lugar seguro mientras te la aprendes.

## Uso

La bóveda empieza vacía. Toca **+ Nuevo registro** y elige el tipo:

- **Login**: nombre, usuario/correo, contraseña, URL, notas.
- **Servidor / Proyecto**: protocolo, servidor/IP, puerto, usuario,
  contraseña, ruta, URL, notas.
- **Base de datos**: host, puerto, base, usuario, contraseña, notas.
- **Nota segura**: título y texto libre.

Al crear un registro puedes tocar **Generar contraseña** para que la app
invente una fuerte de 20 caracteres. El buscador de arriba encuentra
cualquier registro por nombre.

Toca un registro para verlo: **Ver/Ocultar** la contraseña y **Copiar**
usuario o contraseña. Lo copiado se borra solo del portapapeles a los
30 segundos.

**Bloquear** cierra la bóveda al momento. También se bloquea sola tras
5 minutos sin uso o si la dejas en segundo plano más de 1 minuto.
No se pueden tomar capturas de pantalla dentro de la app, a propósito.

## Respaldo (importante)

- **Exportar respaldo**: guarda un archivo cifrado donde tú elijas.
  Está cifrado con tu contraseña maestra, así que sin ella no se puede abrir.
- **Importar respaldo**: eliges el archivo, escribes la maestra con la
  que se creó y la app avisa antes de reemplazar el contenido actual.
- Haz un respaldo cada vez que agregues cuentas importantes. Si pierdes
  el celular sin respaldo, pierdes la bóveda.

## Seguridad, en corto

- Todo se guarda cifrado con AES-256; la llave sale de tu contraseña
  maestra (PBKDF2, 310 000 iteraciones). La maestra nunca se guarda.
- Nada sale del celular: sin internet, sin cuenta, sin sincronización.
- Es una primera versión sin auditoría de seguridad externa: pruébala
  primero con cuentas poco críticas.

## Registro de cambios

Qué cambió en cada versión está en [CHANGELOG.md](CHANGELOG.md) y en
las notas de cada Release.

## Código

El código fuente está en la carpeta `codigo/`.
