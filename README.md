# ImprovedTV

Lecteur IPTV open source pour Android (téléphones et Google TV), iPhone, iPad et Apple TV. Il fonctionne avec une API Xtream Codes, et une source M3U + XMLTV est prévue plus tard.

ImprovedTV n'inclut **aucun contenu, playlist ni fournisseur** : chacun saisit ses propres identifiants.

## État

Phase 0 : vérifications de faisabilité. Voir `docs/superpowers/specs/` (conception) et `docs/superpowers/plans/` (plans).

## Structure

- `core/` : cœur Kotlin Multiplatform (Android, JVM pour les tests, iOS, tvOS), exporté pour Apple sous le framework `ImprovedTVCore`.

## Développer sous Linux

Prérequis : JDK 21 et le SDK Android (`local.properties` → `sdk.dir=…`).

```bash
./gradlew :core:jvmTest :core:testAndroidHostTest
```

Les cibles Apple (iOS, tvOS) ne se compilent que sur macOS. Sous Linux, elles sont ignorées, et la CI macOS s'en charge.

## Licence

Apache-2.0
