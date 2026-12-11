# Instagram Sans font

All text in the app takes its font from five files in `app/src/main/res/font/`:

| Alias (used everywhere) | Weight | Today   | Instagram Sans file           |
|-------------------------|--------|---------|-------------------------------|
| `app_font_light`        | 300    | Manrope | `instagram_sans_light.ttf`    |
| `app_font_regular`      | 400    | Manrope | `instagram_sans_regular.ttf`  |
| `app_font_medium`       | 500    | Manrope | `instagram_sans_medium.ttf`   |
| `app_font_semibold`     | 600    | Manrope | `instagram_sans_bold.ttf` (*) |
| `app_font_bold`         | 700    | Manrope | `instagram_sans_bold.ttf`     |

(*) Instagram Sans ships Light, Regular, Medium and Bold only (no SemiBold),
so SemiBold text maps to Bold. Change that one line to `instagram_sans_medium`
if it looks too heavy.

To switch: copy the `.ttf` files into `res/font/` with the names above
(lowercase, underscores only) and change `android:font` in each alias XML.
Text sizes, weights, letter spacing and layouts are not touched.
