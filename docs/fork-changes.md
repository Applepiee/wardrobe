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

**Outfits** takes the place of Search in the bottom bar. It lists every outfit made in the try-on. One bar stays above the list:

- **Filters** opens a sheet with everything there is to choose: the season, the occasion (everyday, work, formal, date, party, sport, home, vacation), the weather (hot, warm, cool, cold, rain), the rating, and what can be improved. Each option says how many outfits it leaves, and one that would leave none can't be tapped. Several of one kind add up (work or formal), different kinds narrow the list (work and winter). What was chosen is shown above the outfits, where a tap takes it away.
- The order: this season first, newest, oldest, highest score, liked first or by name. It is remembered. Only "this season first" has titles for the seasons; every other order goes for all outfits at once.
- **Today** shows what suits the season and the weather. It takes the place of a chosen season or weather.

The magnifying glass at the top searches titles, descriptions, styles and pieces. While something is filtered or searched, the ideas for today and the weather make room for the results.
Search for single items opens with the magnifying glass at the top of the wardrobe page.

After a try-on the text model gets a small version of the picture and the names, fabric, thickness, sleeve length and season of the pieces, and writes a title, a description, the occasions and the weather (`OutfitTagger`). This follows the setting for automatic recognition. Older outfits are described with one tap on **Describe and rate**. On an outfit's page every occasion and weather is a button, so a wrong tag is one tap away from being right; a new description is only made on request.

The same request rates the outfit from 0 to 100, says why, and names what would improve it. The AI is told what each range means (90 and more is rare, 60 to 74 is fine but plain), because without that nearly everything gets an 85. The person, the background and drawing mistakes don't count. The score is on the picture in every list, and **Score 75+** in the filters shows only the good ones. A service that can't read pictures gives no score. What would improve the outfit comes from your wardrobe first: up to 2 pieces you have, each with a button that makes the try-on image with it, and then up to 3 things to buy. For that the AI gets the name, category, colors and fabric of what you own (at most 250 pieces). It doesn't always look, so the app compares every tip with the wardrobe by kind, color and fabric (`OwnedClothes`), each time the page opens. A tip to buy something you have becomes a tip to wear it, also when you bought it later, and what the outfit already has isn't mentioned. On the Suggest tab, new ideas you own something of are left out, and earlier ones say so.

Outfits that were described before there were scores only get a score; their description and tags stay.

### Seasons, today and the weather

Outfits for the season it is now come first, then those for another time of the year, then those whose clothes have no season in common. An outfit is right for the seasons all of its clothes are tagged with (`Season.shared`): with a blazer for spring and summer it isn't a winter outfit, also not indoors. Clothes without a season tag are worn all year, and a T-shirt under a sweater of the season doesn't count. This is read from the tags each time, so correcting the tag of one piece puts every outfit with it in the right place, without AI. On an outfit's page the seasons can be changed for that outfit alone.

**Today** shows what suits the season and the weather, the best first: what fits the temperature, then what you like, then the score. An outfit that is one or two steps too light stays in the list with **Add a layer**. On a rainy day outfits for the rain come first. What a day feels like between 8:00 and 20:00 decides: from 25° is hot, from 18° warm, from 10° cool, and below that cold. A cold day in spring also allows winter clothes, and a cool day in summer those of spring and autumn, but a mild day in winter doesn't bring summer clothes back.

The forecast comes from [Open-Meteo](https://open-meteo.com/), without an account or key (`WeatherRepository`). You type in a city once; the app doesn't ask for the position of the phone. Open-Meteo gets the name you search for and then the position of the city, rounded to about 10 km. Without a city or a connection the season is used alone. The forecast is asked for at most every 2 hours, when it is needed.

An outfit with a thumbs down disappears from the list right away, with **Undo**, and is only shown with **Disliked** in the filters.

### When clothes change

Every outfit remembers how its clothes were: the photo, the fit, and the tags that describe the look (`PieceState`). `OutfitRechecker` compares that with the wardrobe:

- With other colors, another photo or another fit the picture is out of date. The outfit gets the mark **Clothes changed**, and its page says what changed. **New picture** makes the try-on again with the same model, pose and background, replaces the old picture and rates the outfit again; **Keep this one** accepts it as it is. A new picture costs as much as a try-on, so none is made without a tap, and the price is shown before.
- With other tags, such as the fabric, only the description and the score are made again. That is a small text request with a small picture, done by itself for at most 20 outfits each time the app runs; the rest waits for **Rate again**. The occasions, weather and seasons of the outfit stay.

Outfits from before 0.2.134 only knew the photo. Colors that were corrected before are found, but a fit that was changed before isn't.

## Ratings and looks for today

Every combination of clothes has a thumbs up and a thumbs down: in Style Me, in the outfits list and on an outfit's page. A rating belongs to the pieces and not to one picture, so the same outfit has it everywhere, and a second tap takes it back. Ratings are synced and in backups.

The stylist gets the latest liked and disliked outfits with what they were for, those for the same occasion first, and what clearly comes with one kind of rating over all of them, such as "color navy (6 of 7)" (`OutfitTaste`). A disliked combination is never suggested again, also not with something added to it.

**For today** at the top of the Outfits tab shows 3 looks, made once a day when the tab is opened the first time, for the occasion chosen there. Weekdays and the weekend each remember their own occasion. **More** adds others behind them. The AI is told the season, which follows from the date and the time zone, and the weather when a city is set. It is one text request per day and occasion, and it can be turned off.

## Better versions with something new

When something was added to the wardrobe and recognized, the text model compares it with the outfits (`OutfitUpgrader`): one request for everything that was added together, only with texts and never for outfits with a thumbs down. An outfit that would clearly get better gets the mark **Better version** in the list, which can also be filtered on. Its page then shows the new version, why it is better, and a button that makes the try-on image with the same model, pose and background. No picture is made without that tap. The mark goes away once the new version exists, with **Not for me**, or when one of the pieces is deleted. What was in the wardrobe before this version isn't compared, and with automatic recognition turned off nothing is.

## Style Me

**Style Me** is in the header of the wardrobe, Outfits, Try on and Suggest pages instead of on a banner in the wardrobe.

Every look has **Add to queue**, which makes the try-on image in the background with the model, pose and background that are chosen on the try-on page, without leaving the look. The button then shows how far it is and opens the finished outfit.

Style Me gives up to 6 looks at a time instead of 3, and **More looks** adds others behind them. They are for the season it is now, unless another one or **Any season** is chosen above the looks or the wish names one, such as a summer wedding. The app leaves clothes of other seasons out of what the AI can choose from (`SeasonalCloset`), and the same goes for the looks for today, the tips under a score and better versions. Only when nothing is left to wear as a top, bottom or shoes does it take the season next to it. Around a pinned piece of another season the looks are for the next season it is worn in. It doesn't repeat the last 40 looks: the app tells the AI which they are and which clothes were shown often, and filters out repeats itself: a look counts as new with another top, bottom or dress, or in a small closet with at least one other piece. The AI sees up to 250 items instead of 60, in a new order each time, under short ids that keep the request small.

The last 100 looks of Style Me and **For today** are kept in the app and listed under **Earlier looks**, the latest first, with everything a new look has (`LookHistory`). What Style Me leaves out is always taken from that list, so a look is never both gone and off limits. Removing a look there lets it come back. When the app is opened again, Style Me shows the list that was open last. Looks from before there was a list are in it as well, without their title and explanation.

The stylist and the rating of the finished outfit used to disagree: the stylist had to spread shoes and belts over the looks and avoid those it had shown before, and the rating was asked for improvements without knowing what the outfit was for. Now both get the same description of a good outfit (`OutfitStandard`). The stylist finishes every look and compares each piece with the others in the closet before it answers, and may use the best shoes and belt as often as it likes. The rating is told what the look was made for and why. It names a piece only with the score the outfit would get with it, and the app drops tips worth fewer than 6 points. For a look of the stylist it also drops other tops, bottoms and dresses, which would make it another look, whatever would replace the piece the look was made around, and what the user took out (`StylistBrief`).

Every look says which socks to wear, by color and length. The outfit's page says so too, and when the look has shoes it goes into the note of the try-on.

For every top the AI also says whether it is tucked in, tucked in at the front or worn untucked, based on its fit and length. That goes into the note of the try-on, so the picture follows it, and can be changed there.

**Style this** on the page of an item opens Style Me with looks around that piece: it is pinned, looks without it are left out, and tapping it again shows the same looks instead of paying for new ones. The page also shows the outfits that were already tried on with the item.

## Store

**Store** in the menu is for clothes you see in a store. The first photo is recognized like that of any new item, and the AI then makes up to 4 looks around the piece with clothes from the wardrobe. Each look can be made into a try-on image. A photo with several pieces asks which one it is about, and a close-up of the fabric can be added.

These clothes and their try-ons are kept in their own table (`store_items`): they don't show up in the wardrobe, search, Style Me or the outfits, and they are not synced or in backups. **I bought it** moves the item to the wardrobe and its try-ons to the outfits; deleting it deletes its pictures.

## Your own details for a model

A model's appearance has room for details of your own next to skin, makeup and expression, such as hair color, glasses or tattoos: what it is about and how it should be. They go into the prompt of new model images and of every try-on, and they win over the presets.

## Suggest tab

The AI reads the list of what you own (texts, no photos) and suggests 4 to 6 types of clothing to buy, each with the pieces it goes with. New ideas are added behind the earlier ones, which stay on the list, also after a restart, until **Not for me** removes them. The AI is told what is on the list or was removed, so it comes up with something else. "Search shops" opens a Google Shopping search. **Clear** next to a date removes everything that was suggested then.

**Clothes for** says whose clothes to suggest: men, women or anyone. Until you choose, it follows the model you try clothes on most (`Wearer`); the default model doesn't count, because the app starts with a woman. For men the AI is told to stay with menswear and to leave out women's handbags, dresses and the like, and the shop search starts with "men's". Style Me, the looks for today, the store and the tips on an outfit's page follow the same choice. An outfit is judged for the model who wears it.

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

The app looks for updates in the releases of this fork, [Applepiee/wardrobe](https://github.com/Applepiee/wardrobe/releases), and nowhere else (`UpdateSource`). Releases of the original app have another application id and are signed with another key, so they can't be installed over this one. It checks once a day; the interval can be changed or turned off under **App updates**, where **Check for updates** looks right away.

A release has the tag `v` + version, such as `v0.2.135`, and the preview APK of that version as its file, with "wardrobe" in the name. Drafts and pre-releases are ignored. Before installing, the app compares the SHA-256 that GitHub reports, the application id and the signing key.

Pushing such a tag is enough: the release workflow (`.github/workflows/release.yml`) builds the APK, tests and checks it, and publishes it with the message of the tag as its notes. It replaces the one of the original app, which needs a private key.
