# Changes in this fork

This fork is based on [nix18/wardrobe](https://github.com/nix18/wardrobe) v2.1.2 and was modified in December 2026. It stays under GPL-3.0.

## English

All texts in the app, the AI prompts, the default categories, tags and error messages are English. The app still recognizes the Chinese names an older version stored: built-in names change by themselves, and the wardrobe page offers to translate the rest with AI. Code comments and most developer docs are still Chinese. Texts that are new in this fork show in English in every app language.

## Front view only

A try-on makes one front-view image with one request. A model consists of a close-up and a front view. Older try-ons that have side and back images still show them. The parts of [architecture.md](architecture.md) and [garment-parts.md](garment-parts.md) about side views, back views and generating several views together no longer apply.

## Catalog thumbnails

After an item is recognized, the app draws a shop-style picture of it for the wardrobe cards. Items added earlier can be done in one go from the wardrobe page or the cost page. A thumbnail is only a picture on a card: thumbnails and try-ons are both made from your own photo (`ReferencePhotoTest` checks this).

## Suggest tab

The AI reads the list of what you own (texts, no photos) and suggests 4 to 6 types of clothing to buy, each with the pieces it goes with. "Search shops" opens a Google Shopping search.

## AI usage and cost

**Profile → AI usage and cost** shows what each feature used and an estimate in dollars: the tokens the service reports times OpenAI's list price. OpenAI has no way for an app to read your credit balance, so there is a link to the usage page instead.

With OpenAI Images, the model follows from the choice per task, whatever model the service was set up with:

| Task | Default | Model and quality | Output per image |
| --- | --- | --- | --- |
| Catalog thumbnails | Fast | `gpt-image-2.5-flare`, low, 1024×1024 | about $0.006 |
| Try-on | Balanced | `gpt-image-2.6-sunburst`, medium, 1024×1536 | about $0.034 |
| Models and backgrounds | Best | `gpt-image-2.6-sunburst`, high | about $0.041 |

Prices are from 2026-12-30 (`AiPricing.kt`) and leave out the photos that are sent along, which OpenAI bills as input tokens. Other image services keep using their own model.

## Updates

Automatic update checks are off by default. They look at the releases of the original app, which are signed with another key and can't be installed over this one.
