# MokuMoku 目目

Lector de manga y diario de lectura para Android. Tinta sobre papel shoji.

**[Conoce la app y descárgala](https://armando-trejo.github.io/mokumoku/)**

- **Lee desde el primer minuto.** El catálogo de MangaDex y cómics con licencia libre vienen integrados: instalas, eliges idioma y lees. No hay que configurar nada ni crear cuenta.
- **Lleva tu diario.** Fecha, estrellas, relecturas y una nota corta por cada obra.
- **Guarda viñetas.** Recorta un panel mientras lees y ponlo en tu perfil, en una reseña o como tu foto.
- **Comenta sin spoilers.** Los comentarios de un capítulo se abren cuando lo terminas.
- **Lee en grupo.** Invita con un enlace, avancen juntos y comenten cada capítulo al terminarlo.
- **Mira tu año en manga.** Capítulos, horas, racha y retos, con una imagen para compartir.
- **Encuentra aunque escribas mal.** Lo más leído sale primero, con palabras sencillas, errores de dedo, género, formato o autor. Solo aparecen obras con capítulos para leer.
- **A tu gusto.** Fondos claros y oscuros, colores de acento y tramas de manga.
- **Cuida tus datos.** Decide qué se descarga con Wi‑Fi y qué con datos móviles.

## Instalar

Descarga `MokuMoku-….apk` desde [la última versión](https://github.com/Armando-Trejo/mokumoku/releases/latest) y ábrelo en tu teléfono (Android 8 o posterior). El archivo sin nombre de procesador sirve en todos; los demás pesan menos. Cuando hay una versión nueva, la app te avisa, la descarga y la instala desde ahí mismo.

### Agregar más fuentes

No hace falta: MangaDex y los cómics libres ya vienen listos. Si usas un repositorio de fuentes compatible con Mihon:

1. **Con su botón.** Si la página del repositorio tiene un enlace de «agregar», tócalo en tu teléfono y elige MokuMoku.
2. **Con su dirección.** Cópiala y, en la bienvenida o en Ajustes → Otras fuentes, toca «Pegar la dirección».

Después toca «Activar todas». MokuMoku instala lo que ese repositorio tenga en tu idioma, sin pedirte permiso por cada fuente, y omite las de adultos.

Los repositorios son de terceros. MokuMoku no incluye ni recomienda ninguno: agrega solo los que conozcas y que tengan permiso para publicar lo que ofrecen.

[Aviso de privacidad](PRIVACIDAD.md) · [Reglas de la comunidad](REGLAS.md) · [Cambios](CHANGELOG.md) · [Colaborar](CONTRIBUTING.md)

## Compilar

Necesitas JDK 21 y el SDK de Android 37.

```bash
./gradlew assembleDebug
```

Los APK quedan en `app/build/outputs/apk/debug/`. Sin configurar Firebase la app compila y funciona igual: todo se guarda en el teléfono.

### Cuentas y parte social

1. En Firebase, registra una app Android con el paquete `app.mokumoku` y la huella SHA-1 de tu llave.
2. Guarda el archivo en `app/google-services.json`. Git lo ignora.
3. Activa el acceso con correo y con Google en Authentication, y crea la base de Firestore.
4. Publica las reglas de `firestore.rules` y, si usas Storage, las de `storage.rules`.
5. Crea los índices de `firestore.indexes.json`. Sin ellos no se puede borrar una cuenta.

```bash
npx firebase-tools deploy --only firestore
```

Con eso, cada copia del proyecto usa su propia base. El plan gratuito de Firebase permite 50 000 lecturas al día, y la app guarda en el teléfono lo que ya leyó para no agotarlas.

**Moderación.** Para que una cuenta atienda reportes, crea en Firestore el documento `moderators/{uid}`, con el identificador que aparece en Authentication. Verá «Moderación» en Ajustes.

**Actualizaciones.** La app busca versiones nuevas si se compila con `-Penable-updater`. El repositorio se define en `AppUpdateChecker.kt`; cada versión se publica con la etiqueta `v1.2.3`.

### Firma

| Variable | Contenido |
|---|---|
| `MOKUMOKU_KEYSTORE` | Ruta de la llave `.jks` |
| `MOKUMOKU_KEYSTORE_PASSWORD` | Contraseña |
| `MOKUMOKU_KEY_ALIAS` | Alias, por omisión `mokumoku` |

## Dónde está cada cosa

| Carpeta | Contenido |
|---|---|
| `app/src/main/java/app/mokumoku/theme` | Modos, tipografía, iconos y componentes |
| `app/src/main/java/app/mokumoku/source` | MangaDex, cómics libres y cambio de fuente |
| `app/src/main/java/app/mokumoku/data` | Biblioteca, diario, reseñas y sincronización |
| `app/src/main/java/app/mokumoku/ui` | Pantallas |
| `app/src/main/java/app/mokumoku/reader` | Recorte de viñetas, comentarios y reseñas en el lector |

Los cambios sobre archivos de Komikku van marcados con `// MOKU -->` y `// MOKU <--`.

## Créditos y licencia

Construido sobre [Komikku](https://github.com/komikku-app/komikku), que parte de [Mihon](https://github.com/mihonapp/mihon) y [TachiyomiSY](https://github.com/jobobby04/TachiyomiSY). No está afiliado a esos proyectos, a MangaDex ni a sus fuentes de contenido.

Copyright 2015 Javier Tomás y quienes colaboran en Mihon, TachiyomiSY y Komikku. Cambios de MokuMoku: 2026.

Licencia Apache 2.0. El texto completo está en [LICENSE](LICENSE).

Cómics libres incluidos, de [David Revoy](https://www.peppercarrot.com) y sin cambios: «Pepper & Carrot» ([CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)) y «MiniFantasyTheater» ([CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/)). Cada episodio lleva el crédito de quien lo tradujo.

Tipografías Urbanist y Azeret Mono, con licencia SIL Open Font.
