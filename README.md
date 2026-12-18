# NutriDaily

An offline-first Android nutrition tracker built for daily logging, household recipe sharing, and adaptive energy analytics.

I built NutriDaily because most calorie trackers hide basic trend analysis behind a subscription or quietly replace missing label micronutrients with zero. My wife and I use it on our phones to track meals, save home-cooked recipes with cooked-weight yields, and compare intake against real weight trends.

## What it does

- **Daily dashboard:** Shows calorie progress against your target band, 2x2 macro bars (protein, carbs, fat, fiber) that list top contributors on tap, meal sections with quick add and undo-on-delete, and a collapsible sodium-to-potassium molar ratio panel.
- **Prompt-based AI logging:** Builds a structured prompt for Gemini or ChatGPT (covering meal descriptions, plate or nutrition-label photos, restaurant foods, or handwritten notes), then validates the returned JSON before saving. All nutrition math stays deterministic on-device.
- **My Foods, recipes, and reference catalog:** Manages personal staples (both gram-based and piece-based items), full ingredient lists and cooking steps, and a bundled read-only USDA-aligned reference catalog.
- **Family Pool sharing:** Shares recipes across a household with owner labels. Members import a dish into their own food list before logging or modifying it, with badges showing local edits or newer pool versions and a one-tap overwrite sync when the original recipe changes.
- **Insights and adaptive TDEE:** Tracks 7, 14, 30, and 90 day nutrition scores, consistency streaks, EMA weight trends (kg or lbs), paired sodium/potassium ratios, and adaptive TDEE once enough logged days and weigh-ins are recorded.
- **Honest day tracking and Health Connect:** Distinguishes normal, reduced, fast, and incomplete days so skipped days do not distort averages, and includes an opt-in Android Health Connect meal sync.

## How it is built

Kotlin, Jetpack Compose, Room (append-only causal diary ledger), WorkManager, Android Health Connect, and Supabase (Postgres with Row-Level Security and passwordless email OTP sign-in). Keeping nutrition math and micronutrient coverage gating on-device ensures unknown nutrients remain `null` rather than zero and offline edits reconcile predictably on sync.

## Contact

[alvin.alias@gmail.com](mailto:alvin.alias@gmail.com) · [LinkedIn](https://linkedin.com/in/alvin-alias) · [GitHub](https://github.com/aalias01)

© Alvin Alias
