# Changes in this fork

This fork is based on [nix18/wardrobe](https://github.com/nix18/wardrobe) v2.1.2 and was modified in December 2026. It stays under GPL-3.0.

## English

All texts in the app, the AI prompts, the default categories, tags and error messages are English. The app still recognizes the Chinese names an older version stored: built-in names change by themselves, and the wardrobe page offers to translate the rest with AI. Code comments and most developer docs are still Chinese. Texts that are new in this fork show in English in every app language.

## Front view only

A try-on makes one front-view image with one request. A model consists of a close-up and a front view. Older try-ons that have side and back images still show them. The parts of [architecture.md](architecture.md) and [garment-parts.md](garment-parts.md) about side views, back views and generating several views together no longer apply.

## Catalog thumbnails

After an item is recognized, the app draws a shop-style picture of it for the wardrobe cards. Items added earlier can be done in one go from the wardrobe page or the cost page. A thumbnail is only a picture on a card: thumbnails and try-ons are both made from your own photo (`ReferencePhotoTest` checks this).

## Correcting the colors of a photo

**Fix colors** on an item's page, or a tap on a photo while editing, opens an editor for white balance (automatic, by tapping something white or grey, or with sliders), brightness, saturation and hue. The correction is one color matrix (`PhotoColors`), so the preview is exactly what gets saved.

The photo as it was taken is never changed. The corrected version is a separate file, every correction starts from the original again, and "Go back to the original photo" uses that file. Backups and sync include both. Correcting the cover photo removes its catalog thumbnail, which was drawn in the old colors; with automatic thumbnails on, a new one is drawn.

## Close-ups of the fabric

An item can have a photo of the whole piece and close-ups of its fabric. The text model looks once at each added photo, decides whether it is a close-up and describes the fabric. Thumbnails and try-ons then get both photos and the description, with the instruction to take the texture from the close-up and color and shape from the whole photo. At most 2 close-ups per item are sent. Without a text model, the added photo is sent without a description. A tap on the photo while editing corrects a wrong guess. Items with one photo work as before.

A close-up is an extra picture the image service bills as input.

## Fit

Every piece of clothing has one-tap buttons for its fit (tight, slim, regular, loose, oversized) on its page and while editing; in an outfit photo each piece has its own. The recognition fills it in, and thumbnails and try-ons are told what it means.

## No cat

The animated cat companion and its speech bubbles are gone.

## Outfits tab

**Outfits** takes the place of Search in the bottom bar. It lists every outfit made in the try-on, with filters for weather (hot, warm, cool, cold, rain) and occasion (everyday, work, formal, date, party, sport, home, vacation) and a search through titles, descriptions, styles and pieces. Search for single items opens with the magnifying glass at the top of the wardrobe page.

After a try-on the text model gets a small version of the picture and the names, fabric, thickness, sleeve length and season of the pieces, and writes a title, a description, the occasions and the weather (`OutfitTagger`). This follows the setting for automatic recognition. Older outfits are described with one tap on **Describe**. On an outfit's page every occasion and weather is a button, so a wrong tag is one tap away from being right; a new description is only made on request.

## Style Me

Style Me gives up to 6 looks at a time instead of 3, and **More looks** adds others behind them. The app remembers the last 40 looks, also after a restart, tells the AI not to repeat them and which pieces were shown often, and filters out repeats itself: a look counts as new with another top, bottom or dress, or in a small closet with at least one other piece. The AI sees up to 150 items instead of 60, in a new order each time, under short ids that keep the request small.

For every top the AI also says whether it is tucked in, tucked in at the front or worn untucked, based on its fit and length. That goes into the note of the try-on, so the picture follows it, and can be changed there.

**Style this** on the page of an item opens Style Me with looks around that piece: it is pinned, looks without it are left out, and tapping it again shows the same looks instead of paying for new ones. The page also shows the outfits that were already tried on with the item.

## Suggest tab

The AI reads the list of what you own (texts, no photos) and suggests 4 to 6 types of clothing to buy, each with the pieces it goes with. New ideas are added behind the earlier ones, which stay on the list, also after a restart, until **Not for me** removes them. The AI is told what is on the list or was removed, so it comes up with something else. "Search shops" opens a Google Shopping search.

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
