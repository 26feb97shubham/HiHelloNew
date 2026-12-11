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

## Everything else
Instagram Sans is about 15% smaller than Manrope at the same size (x-height 0.478
vs 0.5625, width about 1.15x). So every other text size was multiplied by 1.15
(rounded to 0.5sp) to keep the same visible size as before. Emoji, 26sp+ text,
the Story/Clip text-tool sizes and canvas-drawn text were not changed.
