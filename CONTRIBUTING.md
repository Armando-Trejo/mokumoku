# Colaborar

Los cambios y los avisos de fallas son bienvenidos. Aplican las [reglas de la comunidad](REGLAS.md).

## Avisar de una falla

[Abre un tema](https://github.com/Armando-Trejo/mokumoku/issues) con la versión de la app, el modelo y la versión de Android, qué hiciste y qué pasó. Los problemas de seguridad van por [aviso privado](https://github.com/Armando-Trejo/mokumoku/security/advisories/new).

## Enviar un cambio

1. Haz un fork y una rama.
2. Escribe el cambio. En archivos que vienen de Komikku, márcalo con `// MOKU -->` y `// MOKU <--`.
3. Los textos de MokuMoku están en `app/src/main/res/values/moku_strings.xml` (inglés) y `values-es/moku_strings.xml` (español). Agrega ambos.
4. Pasa las revisiones:

```bash
./gradlew spotlessApply testDebugUnitTest assembleDebug
```

Si cambias `firestore.rules`, corre también sus pruebas; necesitas Node 22 y JDK 21:

```bash
cd rules-tests
npm install
npm test
```

5. Abre el pull request y explica qué cambia para quien usa la app.

No se aceptan fuentes que publiquen obras sin permiso, ni claves o archivos de Firebase.
