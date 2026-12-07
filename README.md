# ManaRip

A free, just-for-fun Magic: The Gathering booster pack opening simulator, using card data and images from Scryfall.

- **Android app:** Kotlin + Jetpack Compose in `app/`. Every push builds an optimized release APK (R8-shrunk); download `ManaRip-apk` from the run's Artifacts. A fixed debug keystore is included so new builds install over old ones.
- **Website:** a single page in `docs/index.html`, served with GitHub Pages (Settings → Pages → Deploy from a branch → `main` / `/docs`). Works in any browser; on a phone, use Add to Home Screen.

Pick a set and a pack type (Play, Collector, Draft or Set Booster), tear it open, swipe each card to flip it, tap to zoom, swipe to move on. Big pulls get a celebration that grows with the card's value.

Pack contents follow approximate published collation, so odds are a simulation. Prices are Scryfall's daily US market prices and are for fun only.

ManaRip is unofficial Fan Content permitted under the Fan Content Policy. Not approved/endorsed by Wizards. Portions of the materials used are property of Wizards of the Coast. ©Wizards of the Coast LLC. Card data and images provided by Scryfall; not produced by or endorsed by Scryfall.
