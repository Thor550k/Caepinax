# Caepinax

**Explore freely. Navigate privately.**

Caepinax is an offline-first Android mapping and exploration application developed under Caelivern.

I started developing Caepinax because I wanted a mapping application that could remain genuinely useful without depending on an internet connection, an account, or external services. I also wanted something that gave users more control over how their maps looked, how their data was stored, and how they interacted with their surroundings.

The goal is to build a reliable, customizable, and privacy-conscious exploration platform without compromising usability or performance.

## Current Features

- Fully offline map rendering using MapLibre.
- Local PMTiles map package support.
- Custom waypoint creation and management.
- GPS positioning and compass integration.
- Customizable cartography, map layers, and appearance presets.
- High-contrast and outdoor-readable map styles.
- Foreground-only trail recording.
- Local trail history and distance calculations.
- Signed map package verification using Ed25519 and SHA-256.
- Support for existing unsigned map packages.
- Customizable appearance, typography, and motion settings.
- Local storage of application preferences and user data.

## Privacy by Design

Privacy is something I want to remain a fundamental part of Caepinax rather than an optional feature.

Currently, Caepinax:

- Does not request internet access.
- Does not require an account.
- Does not collect or transmit analytics.
- Does not track location in the background.
- Does not require broad storage access.
- Stores waypoints, recorded trails, maps, and preferences locally.

Trail recording must be explicitly initiated by the user and does not silently resume after an interruption.

Your data should remain yours.

## Technical Architecture

Caepinax is built natively for Android using:

- Kotlin
- Jetpack Compose
- MapLibre Native
- Room
- Jetpack DataStore
- Google Tink
- Android Storage Access Framework
- PMTiles

The application is developed with an emphasis on modularity, maintainability, data integrity, accessibility, and long-term stability.

Each major development phase undergoes regression testing, performance evaluation, and architectural review before additional functionality is introduced.

## Development Status

**Current version:** `0.6.1-phase6b`

Caepinax is currently in active development and is not yet considered production-ready.

The current development baseline includes:

- 170 passing JVM unit tests.
- 77 instrumented tests verified across emulator test runs.
- Zero additional network or background location permissions.
- Emulator-based performance and security qualification.

Physical hardware qualification, real-world GNSS testing, regional map package testing, and additional Android compatibility testing remain in progress.

Production signing keys for map packages have not yet been configured.

## Roadmap

Future development is expected to include:

- Expanded offline points of interest.
- Improved waypoint organization and search.
- Advanced trail management.
- Trail import and export.
- Expanded exploration statistics.
- Offline route planning and navigation.
- Additional accessibility and performance improvements.
- Google Play distribution.

This roadmap is subject to change as development progresses and new technical requirements are identified.

## Licensing

I want Caepinax to encourage experimentation, learning, and community-driven modification while protecting the commercial rights associated with the project.

The intended licensing model allows noncommercial use and modification while restricting unauthorized commercial redistribution.

Formal licensing terms will be provided in the repository's LICENSE file once finalized. Third-party libraries and geographic data remain subject to their respective licenses.

## About Caelivern

Caelivern is an independent software development project focused on creating reliable, thoughtfully designed applications that prioritize user control, privacy, and technical quality.

Caepinax is one of the first applications being developed under this identity, alongside SkyShell, a locally focused Android music player.

I intend to continue developing and refining these applications over time, with an emphasis on building software that is genuinely useful rather than simply adding features for the sake of having them.

---

Developed by Sky under Caelivern.

**Built with purpose. Designed for independence.**
