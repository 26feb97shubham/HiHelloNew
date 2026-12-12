> **2026-12-12: the app font is now Roboto** (Ajay's WhatsApp reference). The
> `app_font_*` aliases point at bundled Roboto 3 (`roboto_light/regular/medium/semibold/bold.ttf`,
> Apache 2.0); `app_font_semibold` is now a real SemiBold (600). Instagram Sans files were removed.
> Text sizes below were kept as they are; only the family changed. Roboto's lowercase is ~10%
> taller than Instagram Sans at the same sp, so text looks slightly bigger.

# App font: Instagram Sans

All text uses Instagram Sans through five aliases in `app/src/main/res/font/`
(`app_font_light / regular / medium / semibold / bold`). Instagram Sans has no
SemiBold, so `app_font_semibold` uses Bold. Files supplied by Ajay (2026-12-11).

## Measured from Ajay's Instagram screenshots (same phone, 1sp = 1.556px in the shots)
Each string was rendered in Instagram Sans and its pixel width matched to the
screenshot; the weight is the one whose ink coverage matched.

| Instagram element | Measured | Used in app |
|---|---|---|
| Feed caption text | 16.2sp Regular | 16sp Regular |
| Feed caption username | 16.0sp Medium | (caption is plain text) |
| Feed header username | 15.3sp Bold | 15.5sp Bold |
| Feed header subtitle (audio / location) | 13.5-14sp Regular | 13.5sp Regular |
| Like / comment counts | 14.0-14.1sp Bold | 14sp Bold |
| "5 days ago", "See translation" | 13.2-13.6sp Regular | 13.5sp |
| Subscribe / Follow pill | 15.2-15.8sp Bold, 28-31dp tall | 15.5sp Bold, 28dp |
| Reels username | 15.5sp Bold | 15.5sp Bold |
| DMs top title | 21.1sp Bold | Chat "Messages" title 21sp Bold |
| DMs search hint | 16.6sp Regular | 16.5sp Regular |
| DMs row name / subtitle | 15.5-16sp Regular | 16sp Regular |
| Profile top username | 21.2sp Bold | (no top-bar username in app) |
| Profile name | 15.7sp Medium | 16sp Medium |
| Profile stats number / label | 15.1-15.7 / 15.0-15.4sp Bold | 15.5 / 15sp Bold |
| Edit profile / Share profile | 15.2sp Bold | 15.5sp Bold |
| Profile link chip | 12.5sp Bold | "+ Link" 12.5sp Bold |
| Highlight labels | 13.1-13.6sp Regular | (n/a) |

## Every other screen: same Instagram styles by role
Only the styles measured above are used. Each text element was given the
measured style that matches its role (from its old size, weight and colour):

| Role in our app (old Manrope size / weight) | Instagram style used |
|---|---|
| Inputs / search boxes (any size) | 16.5sp Regular (DM search) |
| Buttons 14-19sp | 15.5sp Bold (Edit profile) |
| Titles, bold 17sp and up | 21sp Bold (Messages title) |
| Regular 17-19.9sp | 16.5sp Regular |
| Regular 20-25.9sp | 21sp Regular |
| Grey / secondary text 12.5sp and up | 13.5sp Regular (subtitle, time) |
| Bold 12.5-16.9sp (names, usernames) | 15.5sp Bold (feed username) |
| Medium 12.5-16.9sp | 16sp Medium (profile name) |
| Regular 12.5-16.9sp (body, comments, captions) | 16sp Regular (caption) |
| Bold 11-12.4sp | 14sp Bold (like count) |
| Regular 11-12.4sp | 13.5sp Regular (subtitle, time) |
| Bold below 11sp | 12.5sp Bold (link chip) |
| Regular below 11sp | 13sp Regular (note label) |

Kept as they were: emoji, text 26sp and up, small notification dots/badges, the
Story/Clip text-tool sizes, canvas-drawn text, and the Thought tile mini text
(scaled 1.15x so it keeps its size). Light weight becomes Regular.
