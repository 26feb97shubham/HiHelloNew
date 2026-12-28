package com.yalantis.ucrop;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.yalantis.ucrop.model.AspectRatio;
import com.yalantis.ucrop.view.GestureCropImageView;
import com.yalantis.ucrop.view.UCropView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The profile photo and cover photo croppers (Ajay's screenshots, 2026-12-28): X, title and Done
 * on top, the picture, then Rotate / Flip / Reset. Without ratios it is the round profile photo
 * page with a hint line, with ratios the cover page: a frame with grid and corners, and one chip
 * per ratio. All sizes are measured on his 738px wide screenshots and follow the screen width.
 */
class PhotoCropPage {

    interface Actions {
        void close();

        void done();

        /** False while the picture is loading or being saved. */
        boolean isReady();
    }

    private static final int WHITE = Color.WHITE;

    private final Activity activity;
    private final Actions actions;
    private final GestureCropImageView image;
    private final float unit;
    private final Typeface regular;
    private final Typeface bold;
    private final ArrayList<AspectRatio> ratios;
    private final int firstRatio;
    private final List<View> chips = new ArrayList<>();
    private TextView doneButton;

    PhotoCropPage(@NonNull Activity activity, @NonNull Intent intent, @NonNull UCropView cropView,
                  @NonNull String title, @NonNull Actions actions) {
        this.activity = activity;
        this.actions = actions;
        image = cropView.getCropImageView();
        DisplayMetrics screen = activity.getResources().getDisplayMetrics();
        unit = Math.min(screen.widthPixels, screen.heightPixels / 1.6f) / 738f;
        regular = font(intent.getIntExtra(UCrop.Options.EXTRA_PHOTO_PAGE_FONT, 0), Typeface.NORMAL);
        bold = font(intent.getIntExtra(UCrop.Options.EXTRA_PHOTO_PAGE_FONT_BOLD, 0), Typeface.BOLD);
        ArrayList<AspectRatio> given = intent.getParcelableArrayListExtra(UCrop.Options.EXTRA_ASPECT_RATIO_OPTIONS);
        ratios = given != null ? given : new ArrayList<>();
        int selected = intent.getIntExtra(UCrop.Options.EXTRA_ASPECT_RATIO_SELECTED_BY_DEFAULT, 0);
        firstRatio = selected >= 0 && selected < ratios.size() ? selected : 0;

        RelativeLayout root = activity.findViewById(R.id.ucrop_photobox);
        root.setBackgroundColor(Color.BLACK);
        activity.findViewById(R.id.toolbar).setVisibility(View.GONE);
        View header = header(title);
        root.addView(header, atEdge(RelativeLayout.ALIGN_PARENT_TOP));
        View panel = panel(screen.heightPixels / unit);
        root.addView(panel, atEdge(RelativeLayout.ALIGN_PARENT_BOTTOM));

        View frame = activity.findViewById(R.id.ucrop_frame);
        frame.setBackgroundColor(Color.BLACK);
        RelativeLayout.LayoutParams between = (RelativeLayout.LayoutParams) frame.getLayoutParams();
        between.removeRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        between.addRule(RelativeLayout.BELOW, header.getId());
        between.addRule(RelativeLayout.ABOVE, panel.getId());
        frame.setLayoutParams(between);

        boolean round = ratios.isEmpty();
        int side = px(round ? 41 : 27), end = px(32);
        image.setPadding(side, end, side, end);
        cropView.getOverlayView().setPadding(side, end, side, end);
        cropView.getOverlayView().setPhotoPageLook(round, unit);
        ignoreThemeInsets(activity.getWindow().getDecorView());
        refresh();
    }

    /**
     * The app's cropper theme sets fitsSystemWindows, which gives it to every single view: each one
     * would then replace its own padding with the bars'. Here header and panel make that room.
     */
    private static void ignoreThemeInsets(View view) {
        view.setFitsSystemWindows(false);
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) ignoreThemeInsets(group.getChildAt(i));
    }

    /** After loading, or when saving starts. */
    void refresh() {
        doneButton.setEnabled(actions.isReady());
        doneButton.setAlpha(actions.isReady() ? 1f : 0.5f);
    }

    private View header(String title) {
        FrameLayout header = new FrameLayout(activity);
        header.setId(View.generateViewId());

        ImageView close = new ImageView(activity);
        close.setImageResource(R.drawable.ucrop_ic_photo_close);
        close.setContentDescription("Close");
        // A 44u cross in a finger sized box around x = 52.
        close.setPadding(px(30), px(36), px(30), px(36));
        close.setOnClickListener(v -> actions.close());
        header.addView(close, new FrameLayout.LayoutParams(px(104), px(116)));

        TextView name = text(title, bold, 39.5f, WHITE);
        name.setMaxLines(1);
        FrameLayout.LayoutParams nameAt = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL);
        nameAt.setMarginStart(px(107));
        header.addView(name, nameAt);

        doneButton = text("Done", bold, 31.5f, WHITE);
        doneButton.setGravity(Gravity.CENTER);
        doneButton.setBackground(pill(true));
        doneButton.setOnClickListener(v -> {
            if (actions.isReady()) actions.done();
        });
        FrameLayout.LayoutParams doneAt = new FrameLayout.LayoutParams(
                px(141), px(67), Gravity.CENTER_VERTICAL | Gravity.END);
        doneAt.setMarginEnd(px(27));
        header.addView(doneButton, doneAt);

        ViewCompat.setOnApplyWindowInsetsListener(header, (view, windowInsets) -> {
            Insets bars = bars(windowInsets);
            view.setPadding(bars.left, bars.top, bars.right, 0);
            return windowInsets;
        });
        return header;
    }

    private View panel(float screenHeight) {
        LinearLayout panel = new LinearLayout(activity);
        panel.setId(View.generateViewId());
        panel.setOrientation(LinearLayout.VERTICAL);

        if (ratios.isEmpty()) {
            TextView hint = text("Drag to move, pinch to zoom", regular, 30f, Color.parseColor("#ACABB0"));
            hint.setGravity(Gravity.CENTER);
            panel.addView(hint, row(px(35), 51));
            panel.addView(tools(), row(ViewGroup.LayoutParams.WRAP_CONTENT, 74));
        } else {
            LinearLayout row = new LinearLayout(activity);
            row.setPadding(px(30), 0, px(30), 0);
            for (int i = 0; i < ratios.size(); i++) {
                final int index = i;
                View chip = chip(ratios.get(i));
                chip.setOnClickListener(v -> {
                    if (actions.isReady()) selectRatio(index);
                });
                chips.add(chip);
                LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(0, px(92), 1f);
                if (i > 0) at.setMarginStart(px(17));
                row.addView(chip, at);
            }
            panel.addView(row, row(ViewGroup.LayoutParams.WRAP_CONTENT, 38));
            panel.addView(tools(), row(ViewGroup.LayoutParams.WRAP_CONTENT, 55));
            markChip(firstRatio);
        }
        // Short phones: the free space below gives way first, so the picture stays big.
        float free = ratios.isEmpty() ? 115f : 93f;
        final int below = px(Math.max(28f, Math.min(free, free - (1560f - screenHeight))));
        panel.setPadding(0, 0, 0, below);
        ViewCompat.setOnApplyWindowInsetsListener(panel, (view, windowInsets) -> {
            Insets bars = bars(windowInsets);
            view.setPadding(bars.left, 0, bars.right, below + bars.bottom);
            return windowInsets;
        });
        return panel;
    }

    private View tools() {
        LinearLayout tools = new LinearLayout(activity);
        tools.setPadding(px(61.5f), 0, px(61.5f), 0);
        addTool(tools, R.drawable.ucrop_ic_photo_rotate, "Rotate", v -> image.rotateQuarter());
        addTool(tools, R.drawable.ucrop_ic_photo_flip, "Flip", v -> image.flip());
        addTool(tools, R.drawable.ucrop_ic_photo_reset, "Reset", v -> {
            if (!ratios.isEmpty()) selectRatio(firstRatio);
            image.resetImage();
        });
        return tools;
    }

    private void addTool(LinearLayout tools, @DrawableRes int icon, String label, View.OnClickListener click) {
        LinearLayout tool = new LinearLayout(activity);
        tool.setOrientation(LinearLayout.VERTICAL);
        tool.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView picture = new ImageView(activity);
        picture.setImageResource(icon);
        tool.addView(picture, new LinearLayout.LayoutParams(px(46), px(46)));
        TextView name = text(label, regular, 25.7f, Color.parseColor("#E0E0E2"));
        name.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nameAt = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(31));
        nameAt.topMargin = px(10);
        tool.addView(name, nameAt);
        tool.setOnClickListener(v -> {
            if (actions.isReady()) click.onClick(v);
        });
        tools.addView(tool, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }

    private View chip(AspectRatio ratio) {
        LinearLayout chip = new LinearLayout(activity);
        chip.setGravity(Gravity.CENTER);
        boolean square = ratio.getAspectRatioX() == ratio.getAspectRatioY();
        GradientDrawable outline = new GradientDrawable();
        outline.setStroke(px(3), WHITE);
        outline.setCornerRadius(px(6));
        View icon = new View(activity);
        icon.setBackground(outline);
        chip.addView(icon, new LinearLayout.LayoutParams(px(square ? 31 : 25), px(square ? 31 : 34)));
        TextView label = text(ratioTitle(ratio), bold, 31.8f, WHITE);
        LinearLayout.LayoutParams labelAt = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelAt.setMarginStart(px(16));
        chip.addView(label, labelAt);
        return chip;
    }

    private static String ratioTitle(AspectRatio ratio) {
        return ratio.getAspectRatioTitle() != null ? ratio.getAspectRatioTitle()
                : String.format(Locale.US, "%d:%d", (int) ratio.getAspectRatioX(), (int) ratio.getAspectRatioY());
    }

    private void selectRatio(int index) {
        AspectRatio ratio = ratios.get(index);
        markChip(index);
        image.changeRatio(ratio.getAspectRatioX() / ratio.getAspectRatioY());
    }

    private void markChip(int index) {
        for (int i = 0; i < chips.size(); i++) {
            chips.get(i).setBackground(pill(i == index));
            chips.get(i).setSelected(i == index);
        }
    }

    /** Grey gradient for Done and the chosen ratio, nearly black for the other ratios. */
    private GradientDrawable pill(boolean light) {
        GradientDrawable pill = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, light
                ? new int[]{Color.parseColor("#5E5F64"), Color.parseColor("#3A3B40")}
                : new int[]{Color.parseColor("#14151A"), Color.parseColor("#14151A")});
        pill.setCornerRadius(px(46));
        pill.setStroke(Math.max(1, px(1.5f)), Color.parseColor(light ? "#85868B" : "#2B2C31"));
        return pill;
    }

    private TextView text(String value, Typeface font, float size, int color) {
        TextView view = new TextView(activity);
        view.setText(value);
        view.setTypeface(font);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * unit);
        view.setTextColor(color);
        view.setIncludeFontPadding(false);
        return view;
    }

    private Typeface font(int id, int style) {
        try {
            Typeface font = id != 0 ? ResourcesCompat.getFont(activity, id) : null;
            if (font != null) return font;
        } catch (Resources.NotFoundException ignored) {
            // The phone's own font then.
        }
        return Typeface.defaultFromStyle(style);
    }

    private static Insets bars(WindowInsetsCompat windowInsets) {
        return windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
    }

    private LinearLayout.LayoutParams row(int height, float top) {
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height);
        at.topMargin = px(top);
        return at;
    }

    private static RelativeLayout.LayoutParams atEdge(int rule) {
        RelativeLayout.LayoutParams at = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        at.addRule(rule);
        return at;
    }

    private int px(float shotPixels) {
        return Math.round(shotPixels * unit);
    }
}
