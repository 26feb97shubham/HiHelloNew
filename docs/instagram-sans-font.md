# App font

The app uses the phone's own system font, like the Instagram Android app
(Roboto on Pixel, the maker's font on Samsung / OnePlus / Xiaomi etc.).
No font files are bundled.

- Layouts and styles: `android:fontFamily="sans-serif"` plus
  `android:textFontWeight` (300 light, 500 medium, 600 semibold, 700 bold;
  regular has no weight attribute).
- Kotlin: `com.app.hihlo.utils.AppFont` (`regular`, `semibold`, `bold`, `weight(n)`).

Instagram Sans is Instagram's brand font (marketing, Story/Reels text tool),
not its UI font.
