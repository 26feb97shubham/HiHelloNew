# App font

All text takes its font from five aliases in `app/src/main/res/font/`
(`app_font_light / regular / medium / semibold / bold`). They point at Roboto 3
(Google Fonts, Apache 2.0), the Android system font the Instagram app uses for
its UI. To change the font family, change only these five files.

Instagram Sans is Meta's brand font. Instagram uses it for marketing and for the
Story / Reels text tool, not for the app UI (Ajay chose Roboto UI, 2026-12-11).

Instagram type scale used on Home feed, Clips, Profile, Comments and Story viewer:
- 14sp semibold: usernames, counts, buttons
- 14sp regular: captions, comments, bio, inputs
- 12sp regular: location, time, secondary text
- 16sp bold: sheet titles ("Comments"); profile stat count 16sp semibold
