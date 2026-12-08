package com.yalantis.ucrop;

import android.content.Intent;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.TextAppearanceSpan;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.annotation.ColorInt;
import androidx.annotation.DrawableRes;
import androidx.annotation.IdRes;
import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.transition.AutoTransition;
import androidx.transition.Transition;
import androidx.transition.TransitionManager;

import com.yalantis.ucrop.callback.BitmapCropCallback;
import com.yalantis.ucrop.model.AspectRatio;
import com.yalantis.ucrop.util.SelectedStateListDrawable;
import com.yalantis.ucrop.view.CropImageView;
import com.yalantis.ucrop.view.GestureCropImageView;
import com.yalantis.ucrop.view.OverlayView;
import com.yalantis.ucrop.view.TransformImageView;
import com.yalantis.ucrop.view.UCropView;
import com.yalantis.ucrop.view.widget.AspectRatioTextView;
import com.yalantis.ucrop.view.widget.HorizontalProgressWheelView;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Created by Oleksii Shliama (https://github.com/shliama).
 */

@SuppressWarnings("ConstantConditions")
public class UCropActivity extends AppCompatActivity {

    public static final int DEFAULT_COMPRESS_QUALITY = 90;
    public static final Bitmap.CompressFormat DEFAULT_COMPRESS_FORMAT = Bitmap.CompressFormat.JPEG;

    public static final int NONE = 0;
    public static final int SCALE = 1;
    public static final int ROTATE = 2;
    public static final int ALL = 3;

    @IntDef({NONE, SCALE, ROTATE, ALL})
    @Retention(RetentionPolicy.SOURCE)
    public @interface GestureTypes {

    }

    private static final String TAG = "UCropActivity";
    private static final long CONTROLS_ANIMATION_DURATION = 50;
    private static final int TABS_COUNT = 3;
    private static final int SCALE_WIDGET_SENSITIVITY_COEFFICIENT = 15000;
    private static final int ROTATE_WIDGET_SENSITIVITY_COEFFICIENT = 42;

    private String mToolbarTitle;

    // Enables dynamic coloring
    private int mToolbarColor;
    private int mActiveControlsWidgetColor;
    private int mToolbarWidgetColor;
    @ColorInt
    private int mRootViewBackgroundColor;
    @DrawableRes
    private int mToolbarCancelDrawable;
    @DrawableRes
    private int mToolbarCropDrawable;
    private int mLogoColor;

    private boolean mShowBottomControls;
    private boolean mShowLoader = true;

    private UCropView mUCropView;
    private GestureCropImageView mGestureCropImageView;
    private OverlayView mOverlayView;
    //private ViewGroup mWrapperStateAspectRatio, mWrapperStateRotate, mWrapperStateScale;
    //private ViewGroup mLayoutAspectRatio, mLayoutRotate, mLayoutScale;
    private final List<ViewGroup> mCropAspectRatioViews = new ArrayList<>();
    private TextView mTextViewRotateAngle, mTextViewScalePercent;
    private View mBlockingView;

    private Transition mControlsTransition;

    private Bitmap.CompressFormat mCompressFormat = DEFAULT_COMPRESS_FORMAT;
    private int mCompressQuality = DEFAULT_COMPRESS_QUALITY;
    private int[] mAllowedGestures = new int[]{SCALE, ROTATE, ALL};

    static {
        AppCompatDelegate.setCompatVectorFromResourcesEnabled(true);
    }

    private boolean mSimpleRatioBar;
    private TextView mSimpleSaveButton;
    private final List<View> mSimpleRatioChips = new ArrayList<>();
    private ArrayList<AspectRatio> mSimpleRatios;
    private int mSimpleDefaultRatio;
    private com.yalantis.ucrop.view.CoverGuideView mCoverGuide;

    private TextView rotationTooltip;
    private TextView rotationClose;
    private FrameLayout ucropFrame;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        final Intent intent = getIntent();
        setupSystemBars(intent);
        setContentView(R.layout.ucrop_activity_photobox);
        setupRotationTooltip();
        setupRotationClose();
        setupViews(intent);
        setImageData(intent);
        setInitialState();
        addBlockingView();
        if (mSimpleRatioBar) setupSimpleRatioBar(intent);
    }

    /**
     * Simple cover cropper (Ajay's design, 2026-12-08): header "Cancel | title | Save",
     * the crop frame with a ratio badge and the profile-photo spot, a hint, big ratio
     * tiles (from the aspect ratio options), the min / max rule, and Change photo /
     * Rotate / Reset. "Change photo" finishes with {@link UCrop#RESULT_CHANGE_PHOTO}.
     */
    private void setupSimpleRatioBar(@NonNull Intent intent) {
        RelativeLayout root = findViewById(R.id.ucrop_photobox);
        findViewById(R.id.toolbar).setVisibility(View.GONE);
        final int side = dpToPx(16);
        final int cardColor = Color.parseColor("#1E1E22");

        // ── Header ──
        RelativeLayout header = new RelativeLayout(this);
        header.setId(View.generateViewId());
        header.setBackgroundColor(Color.BLACK);
        TextView cancel = new TextView(this);
        cancel.setText("Cancel");
        cancel.setTextColor(Color.WHITE);
        cancel.setTextSize(16f);
        cancel.setGravity(Gravity.CENTER_VERTICAL);
        cancel.setPadding(side, 0, side, 0);
        cancel.setOnClickListener(v -> onBackPressed());
        RelativeLayout.LayoutParams clp = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(56));
        clp.addRule(RelativeLayout.ALIGN_PARENT_START);
        header.addView(cancel, clp);

        TextView title = new TextView(this);
        title.setText(mToolbarTitle);
        title.setTextColor(Color.WHITE);
        title.setTextSize(18f);
        title.setTypeface(null, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        RelativeLayout.LayoutParams tlp = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(56));
        tlp.addRule(RelativeLayout.CENTER_HORIZONTAL);
        header.addView(title, tlp);

        mSimpleSaveButton = new TextView(this);
        mSimpleSaveButton.setText("Save");
        mSimpleSaveButton.setTextColor(Color.WHITE);
        mSimpleSaveButton.setTextSize(15f);
        mSimpleSaveButton.setTypeface(null, Typeface.BOLD);
        mSimpleSaveButton.setGravity(Gravity.CENTER);
        mSimpleSaveButton.setPadding(dpToPx(20), 0, dpToPx(20), 0);
        android.graphics.drawable.GradientDrawable saveBg = new android.graphics.drawable.GradientDrawable();
        saveBg.setColor(mActiveControlsWidgetColor);
        saveBg.setCornerRadius(dpToPx(18));
        mSimpleSaveButton.setBackground(saveBg);
        mSimpleSaveButton.setOnClickListener(v -> { if (!mShowLoader) cropAndSaveImage(); });
        RelativeLayout.LayoutParams slp = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(36));
        slp.addRule(RelativeLayout.ALIGN_PARENT_END);
        slp.addRule(RelativeLayout.CENTER_VERTICAL);
        slp.setMarginEnd(side);
        header.addView(mSimpleSaveButton, slp);

        RelativeLayout.LayoutParams hlp = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        root.addView(header, hlp);
        ViewCompat.setOnApplyWindowInsetsListener(header, (view, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(insets.left, insets.top, insets.right, 0);
            return windowInsets;
        });

        // ── Bottom panel ──
        LinearLayout bar = new LinearLayout(this);
        bar.setId(View.generateViewId());
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackgroundColor(Color.BLACK);

        TextView hint = new TextView(this);
        hint.setText("Drag to move, pinch to zoom");
        hint.setTextColor(Color.parseColor("#A1A1AA"));
        hint.setTextSize(13f);
        hint.setGravity(Gravity.CENTER);
        Drawable move = ContextCompat.getDrawable(this, R.drawable.ucrop_ic_cover_move);
        if (move != null) {
            move = move.mutate();
            move.setTint(Color.parseColor("#A1A1AA"));
            move.setBounds(0, 0, dpToPx(16), dpToPx(16));
            hint.setCompoundDrawablesRelative(move, null, null, null);
            hint.setCompoundDrawablePadding(dpToPx(6));
        }
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hintLp.gravity = Gravity.CENTER_HORIZONTAL;
        hintLp.topMargin = dpToPx(12);
        bar.addView(hint, hintLp);

        mSimpleRatios = intent.getParcelableArrayListExtra(UCrop.Options.EXTRA_ASPECT_RATIO_OPTIONS);
        mSimpleDefaultRatio = intent.getIntExtra(UCrop.Options.EXTRA_ASPECT_RATIO_SELECTED_BY_DEFAULT, 0);
        if (mSimpleRatios != null && !mSimpleRatios.isEmpty()) {
            if (mSimpleDefaultRatio < 0 || mSimpleDefaultRatio >= mSimpleRatios.size()) mSimpleDefaultRatio = 0;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < mSimpleRatios.size(); i++) {
                final int index = i;
                AspectRatio ratio = mSimpleRatios.get(i);
                // Chip = [shape outline + label], centred together inside the chip.
                LinearLayout tile = new LinearLayout(this);
                tile.setOrientation(LinearLayout.HORIZONTAL);
                tile.setGravity(Gravity.CENTER);
                float rx = ratio.getAspectRatioX(), ry = ratio.getAspectRatioY();
                int ih = dpToPx(16);
                int iw = (rx > 0 && ry > 0) ? Math.round(ih * rx / ry) : ih;
                View icon = new View(this);
                android.graphics.drawable.GradientDrawable shape = new android.graphics.drawable.GradientDrawable();
                shape.setStroke(Math.max(1, Math.round(1.5f * getResources().getDisplayMetrics().density)), Color.WHITE);
                shape.setCornerRadius(dpToPx(2));
                icon.setBackground(shape);
                tile.addView(icon, new LinearLayout.LayoutParams(iw, ih));
                TextView label = new TextView(this);
                label.setText(ratioTitle(ratio));
                label.setTextColor(Color.WHITE);
                label.setTextSize(14f);
                label.setTypeface(null, Typeface.BOLD);
                label.setIncludeFontPadding(false);
                LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                labelLp.setMarginStart(dpToPx(8));
                tile.addView(label, labelLp);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dpToPx(44), 1f);
                if (i > 0) lp.setMarginStart(dpToPx(10));
                tile.setOnClickListener(v -> selectSimpleRatio(index));
                mSimpleRatioChips.add(tile);
                row.addView(tile, lp);
            }
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.topMargin = dpToPx(12);
            rowLp.setMarginStart(side);
            rowLp.setMarginEnd(side);
            bar.addView(row, rowLp);

            TextView rule = new TextView(this);
            rule.setText(String.format(Locale.US, "Min %s (square) · Max %s (tall)",
                    ratioTitle(mSimpleRatios.get(0)), ratioTitle(mSimpleRatios.get(mSimpleRatios.size() - 1))));
            rule.setTextColor(Color.parseColor("#8A8A92"));
            rule.setTextSize(12f);
            rule.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams ruleLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ruleLp.topMargin = dpToPx(8);
            bar.addView(rule, ruleLp);
        }

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.addView(simpleAction(R.drawable.ucrop_ic_cover_photo, "Change photo", v -> {
            setResult(UCrop.RESULT_CHANGE_PHOTO);
            finish();
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        actions.addView(simpleAction(R.drawable.ucrop_ic_cover_rotate, "Rotate", v -> {
            if (mShowLoader) return;
            mGestureCropImageView.postRotate(-90f);
            mGestureCropImageView.setImageToWrapCropBounds();
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        actions.addView(simpleAction(R.drawable.ucrop_ic_cover_reset, "Reset", v -> {
            if (mShowLoader) return;
            resetRotation();
            float scale = mGestureCropImageView.getCurrentScale();
            float min = mGestureCropImageView.getMinScale();
            if (scale > min) mGestureCropImageView.zoomOutImage(min);
            if (mSimpleRatios != null && !mSimpleRatios.isEmpty()) selectSimpleRatio(mSimpleDefaultRatio);
            mGestureCropImageView.setImageToWrapCropBounds();
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actLp.topMargin = dpToPx(16);
        actLp.bottomMargin = dpToPx(12);
        bar.addView(actions, actLp);

        RelativeLayout.LayoutParams blp = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        root.addView(bar, blp);
        ViewCompat.setOnApplyWindowInsetsListener(bar, (view, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(insets.left, 0, insets.right, insets.bottom);
            return windowInsets;
        });

        // ── Crop frame between header and panel, with the guide drawn over it ──
        View frame = findViewById(R.id.ucrop_frame);
        RelativeLayout.LayoutParams flp = (RelativeLayout.LayoutParams) frame.getLayoutParams();
        flp.removeRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        flp.removeRule(RelativeLayout.BELOW);
        flp.addRule(RelativeLayout.BELOW, header.getId());
        flp.addRule(RelativeLayout.ABOVE, bar.getId());
        frame.setLayoutParams(flp);
        mCoverGuide = new com.yalantis.ucrop.view.CoverGuideView(this, mOverlayView);
        ((FrameLayout) frame).addView(mCoverGuide, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mOverlayView.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> mCoverGuide.invalidate());

        if (mSimpleRatios != null && !mSimpleRatios.isEmpty()) {
            highlightSimpleRatio(mSimpleDefaultRatio);
        }
        if (mBlockingView != null) {
            RelativeLayout.LayoutParams bvl = (RelativeLayout.LayoutParams) mBlockingView.getLayoutParams();
            bvl.removeRule(RelativeLayout.BELOW);
            bvl.addRule(RelativeLayout.BELOW, header.getId());
            mBlockingView.setLayoutParams(bvl);
            mBlockingView.bringToFront();
        }
        mSimpleSaveButton.setEnabled(!mShowLoader);
        mSimpleSaveButton.setAlpha(mShowLoader ? 0.5f : 1f);
    }

    private void refreshSimpleSave() {
        if (mSimpleSaveButton == null) return;
        mSimpleSaveButton.setEnabled(!mShowLoader);
        mSimpleSaveButton.setAlpha(mShowLoader ? 0.5f : 1f);
    }

    private String ratioTitle(AspectRatio ratio) {
        return ratio.getAspectRatioTitle() != null ? ratio.getAspectRatioTitle()
                : String.format(Locale.US, "%d:%d", (int) ratio.getAspectRatioX(), (int) ratio.getAspectRatioY());
    }

    private View simpleAction(@DrawableRes int icon, String label, View.OnClickListener click) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView circle = new ImageView(this);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        bg.setColor(Color.parseColor("#1E1E22"));
        circle.setBackground(bg);
        circle.setImageResource(icon);
        circle.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int p = dpToPx(14);
        circle.setPadding(p, p, p, p);
        col.addView(circle, new LinearLayout.LayoutParams(dpToPx(52), dpToPx(52)));
        TextView text = new TextView(this);
        text.setText(label);
        text.setTextColor(Color.WHITE);
        text.setTextSize(13f);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.topMargin = dpToPx(6);
        col.addView(text, tl);
        col.setOnClickListener(click);
        return col;
    }

    private void selectSimpleRatio(int index) {
        if (mSimpleRatios == null || index < 0 || index >= mSimpleRatios.size()) return;
        AspectRatio ratio = mSimpleRatios.get(index);
        highlightSimpleRatio(index);
        mGestureCropImageView.setTargetAspectRatio(ratio.getAspectRatioX() / ratio.getAspectRatioY());
        mGestureCropImageView.setImageToWrapCropBounds();
    }

    private void highlightSimpleRatio(int index) {
        for (int i = 0; i < mSimpleRatioChips.size(); i++) {
            boolean on = i == index;
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setCornerRadius(dpToPx(22));
            if (on) {
                bg.setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(mActiveControlsWidgetColor, 0x33));
                bg.setStroke(Math.max(1, Math.round(1.5f * getResources().getDisplayMetrics().density)), mActiveControlsWidgetColor);
            } else {
                bg.setColor(Color.parseColor("#1E1E22"));
            }
            mSimpleRatioChips.get(i).setBackground(bg);
        }
        if (mCoverGuide != null && mSimpleRatios != null && index < mSimpleRatios.size()) {
            mCoverGuide.setRatioLabel(ratioTitle(mSimpleRatios.get(index)));
        }
    }

    private void setupRotationTooltip() {
        ucropFrame = findViewById(R.id.ucrop_frame);
        rotationTooltip = new TextView(this);
        rotationTooltip.setBackgroundResource(R.drawable.ucrop_bg_rotation_tooltip);
        rotationTooltip.setTextColor(Color.BLACK);
        rotationTooltip.setTextSize(16f);
        rotationTooltip.setGravity(Gravity.CENTER);
        rotationTooltip.setVisibility(View.GONE);
        rotationTooltip.setPadding(32, 8, 32, 8);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                dpToPx(70),
                FrameLayout.LayoutParams.WRAP_CONTENT
        );
        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        rotationTooltip.setLayoutParams(params);
        ucropFrame.addView(rotationTooltip);
    }

    private void setupRotationClose() {
        rotationClose = new TextView(this);
        rotationClose.setTextColor(Color.RED);
        rotationClose.setTextSize(20f);
        rotationClose.setText("X");
        rotationClose.setGravity(Gravity.CENTER);
        rotationClose.setTypeface(null, Typeface.BOLD);
        rotationClose.setVisibility(View.GONE);
        rotationClose.setPadding(20, 10, 20, 10);

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
        );
        rotationClose.setLayoutParams(params);

        rotationClose.setOnClickListener(v -> {
            resetRotation();
            hideRotationTooltip();
        });
        ucropFrame.addView(rotationClose);
    }

    private int dpToPx(int dp) {
        return (int) (dp * Resources.getSystem().getDisplayMetrics().density);
    }

    private void hideRotationTooltip() {
        rotationTooltip.setVisibility(View.GONE);
        rotationClose.setVisibility(View.GONE);
    }

    @Override
    public boolean onCreateOptionsMenu(final Menu menu) {
        getMenuInflater().inflate(R.menu.ucrop_menu_activity, menu);

        // Change crop & loader menu icons color to match the rest of the UI colors

        MenuItem menuItemLoader = menu.findItem(R.id.menu_loader);
        Drawable menuItemLoaderIcon = menuItemLoader.getIcon();
        if (menuItemLoaderIcon != null) {
            try {
                menuItemLoaderIcon.mutate();
                menuItemLoaderIcon.setColorFilter(mToolbarWidgetColor, PorterDuff.Mode.SRC_ATOP);
                menuItemLoader.setIcon(menuItemLoaderIcon);
            } catch (IllegalStateException e) {
                Log.i(TAG, String.format("%s - %s", e.getMessage(), getString(R.string.ucrop_mutate_exception_hint)));
            }
            ((Animatable) menuItemLoader.getIcon()).start();
        }

        MenuItem menuItemCrop = menu.findItem(R.id.menu_crop);
        // A caller that passes its own crop drawable gets an icon (e.g. the profile cover:
        // white check on a dark bar). Others keep the "Crop" text, now in the toolbar
        // widget colour so it never disappears on a dark toolbar (was always black).
        Drawable customCropIcon = getIntent().hasExtra(UCrop.Options.EXTRA_UCROP_WIDGET_CROP_DRAWABLE)
                ? ContextCompat.getDrawable(this, mToolbarCropDrawable) : null;
        if (customCropIcon != null) {
            customCropIcon = customCropIcon.mutate();
            customCropIcon.setColorFilter(mToolbarWidgetColor, PorterDuff.Mode.SRC_ATOP);
            menuItemCrop.setIcon(customCropIcon);
            menuItemCrop.setTitle(getString(R.string.ucrop_menu_crop));
            menuItemCrop.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        } else {
            SpannableString title = new SpannableString(getString(R.string.ucrop_menu_crop));
            title.setSpan(new TextAppearanceSpan(this, androidx.appcompat.R.style.TextAppearance_Widget_AppCompat_Toolbar_Title), 0, title.length(), 0);
            title.setSpan(new ForegroundColorSpan(mToolbarWidgetColor), 0, title.length(), 0);
            menuItemCrop.setTitle(title);
        }
        /*Drawable menuItemCropIcon = ContextCompat.getDrawable(this, mToolbarCropDrawable);
        if (menuItemCropIcon != null) {
            menuItemCropIcon.mutate();
            menuItemCropIcon.setColorFilter(mToolbarWidgetColor, PorterDuff.Mode.SRC_ATOP);
            menuItemCrop.setIcon(menuItemCropIcon);
        }*/

        return true;
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        menu.findItem(R.id.menu_crop).setVisible(!mShowLoader && !mSimpleRatioBar);
        menu.findItem(R.id.menu_loader).setVisible(mShowLoader);
        if (mSimpleSaveButton != null) {
            mSimpleSaveButton.setEnabled(!mShowLoader);
            mSimpleSaveButton.setAlpha(mShowLoader ? 0.5f : 1f);
        }
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.menu_crop) {
            cropAndSaveImage();
            return true;
        } else if (item.getItemId() == android.R.id.home) {
            onBackPressed();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (mGestureCropImageView != null) {
            mGestureCropImageView.cancelAllAnimations();
        }
    }

    /**
     * This method extracts all data from the incoming intent and setups views properly.
     */
    private void setImageData(@NonNull Intent intent) {
        Uri inputUri = intent.getParcelableExtra(UCrop.EXTRA_INPUT_URI);
        Uri outputUri = intent.getParcelableExtra(UCrop.EXTRA_OUTPUT_URI);
        processOptions(intent);

        if (inputUri != null && outputUri != null) {
            try {
                mGestureCropImageView.setImageUri(inputUri, outputUri);
            } catch (Exception e) {
                setResultError(e);
                finish();
            }
        } else {
            setResultError(new NullPointerException(getString(R.string.ucrop_error_input_data_is_absent)));
            finish();
        }
    }

    /**
     * This method extracts {@link com.yalantis.ucrop.UCrop.Options #optionsBundle} from incoming intent
     * and setups Activity, {@link OverlayView} and {@link CropImageView} properly.
     */
    @SuppressWarnings("deprecation")
    private void processOptions(@NonNull Intent intent) {
        // Bitmap compression options
        String compressionFormatName = intent.getStringExtra(UCrop.Options.EXTRA_COMPRESSION_FORMAT_NAME);
        Bitmap.CompressFormat compressFormat = null;
        if (!TextUtils.isEmpty(compressionFormatName)) {
            compressFormat = Bitmap.CompressFormat.valueOf(compressionFormatName);
        }
        mCompressFormat = (compressFormat == null) ? DEFAULT_COMPRESS_FORMAT : compressFormat;

        mCompressQuality = intent.getIntExtra(UCrop.Options.EXTRA_COMPRESSION_QUALITY, UCropActivity.DEFAULT_COMPRESS_QUALITY);

        // Gestures options
        int[] allowedGestures = intent.getIntArrayExtra(UCrop.Options.EXTRA_ALLOWED_GESTURES);
        if (allowedGestures != null && allowedGestures.length == TABS_COUNT) {
            mAllowedGestures = allowedGestures;
        }

        // Crop image view options
        mGestureCropImageView.setMaxBitmapSize(intent.getIntExtra(UCrop.Options.EXTRA_MAX_BITMAP_SIZE, CropImageView.DEFAULT_MAX_BITMAP_SIZE));
        mGestureCropImageView.setMaxScaleMultiplier(intent.getFloatExtra(UCrop.Options.EXTRA_MAX_SCALE_MULTIPLIER, CropImageView.DEFAULT_MAX_SCALE_MULTIPLIER));
        mGestureCropImageView.setImageToWrapCropBoundsAnimDuration(intent.getIntExtra(UCrop.Options.EXTRA_IMAGE_TO_CROP_BOUNDS_ANIM_DURATION, CropImageView.DEFAULT_IMAGE_TO_CROP_BOUNDS_ANIM_DURATION));

        // Overlay view options
        mOverlayView.setFreestyleCropEnabled(intent.getBooleanExtra(UCrop.Options.EXTRA_FREE_STYLE_CROP, OverlayView.DEFAULT_FREESTYLE_CROP_MODE != OverlayView.FREESTYLE_CROP_MODE_DISABLE));

        mOverlayView.setDimmedColor(intent.getIntExtra(UCrop.Options.EXTRA_DIMMED_LAYER_COLOR, getResources().getColor(R.color.ucrop_color_default_dimmed)));
        mOverlayView.setCircleDimmedLayer(intent.getBooleanExtra(UCrop.Options.EXTRA_CIRCLE_DIMMED_LAYER, OverlayView.DEFAULT_CIRCLE_DIMMED_LAYER));

        mOverlayView.setShowCropFrame(intent.getBooleanExtra(UCrop.Options.EXTRA_SHOW_CROP_FRAME, OverlayView.DEFAULT_SHOW_CROP_FRAME));
        mOverlayView.setCropFrameColor(intent.getIntExtra(UCrop.Options.EXTRA_CROP_FRAME_COLOR, getResources().getColor(R.color.ucrop_color_default_crop_frame)));
        mOverlayView.setCropFrameStrokeWidth(intent.getIntExtra(UCrop.Options.EXTRA_CROP_FRAME_STROKE_WIDTH, getResources().getDimensionPixelSize(R.dimen.ucrop_default_crop_frame_stoke_width)));

        mOverlayView.setShowCropGrid(intent.getBooleanExtra(UCrop.Options.EXTRA_SHOW_CROP_GRID, OverlayView.DEFAULT_SHOW_CROP_GRID));
        mOverlayView.setCropGridRowCount(intent.getIntExtra(UCrop.Options.EXTRA_CROP_GRID_ROW_COUNT, OverlayView.DEFAULT_CROP_GRID_ROW_COUNT));
        mOverlayView.setCropGridColumnCount(intent.getIntExtra(UCrop.Options.EXTRA_CROP_GRID_COLUMN_COUNT, OverlayView.DEFAULT_CROP_GRID_COLUMN_COUNT));
        mOverlayView.setCropGridColor(intent.getIntExtra(UCrop.Options.EXTRA_CROP_GRID_COLOR, getResources().getColor(R.color.ucrop_color_default_crop_grid)));
        mOverlayView.setCropGridCornerColor(intent.getIntExtra(UCrop.Options.EXTRA_CROP_GRID_CORNER_COLOR, getResources().getColor(R.color.ucrop_color_default_crop_grid)));
        mOverlayView.setCropGridStrokeWidth(intent.getIntExtra(UCrop.Options.EXTRA_CROP_GRID_STROKE_WIDTH, getResources().getDimensionPixelSize(R.dimen.ucrop_default_crop_grid_stoke_width)));

        // Aspect ratio options
        float aspectRatioX = intent.getFloatExtra(UCrop.EXTRA_ASPECT_RATIO_X, -1);
        float aspectRatioY = intent.getFloatExtra(UCrop.EXTRA_ASPECT_RATIO_Y, -1);

        int aspectRationSelectedByDefault = intent.getIntExtra(UCrop.Options.EXTRA_ASPECT_RATIO_SELECTED_BY_DEFAULT, 0);
        ArrayList<AspectRatio> aspectRatioList = intent.getParcelableArrayListExtra(UCrop.Options.EXTRA_ASPECT_RATIO_OPTIONS);

        if (aspectRatioX >= 0 && aspectRatioY >= 0) {
            /*if (mWrapperStateAspectRatio != null) {
                mWrapperStateAspectRatio.setVisibility(View.GONE);
            }*/
            float targetAspectRatio = aspectRatioX / aspectRatioY;
            mGestureCropImageView.setTargetAspectRatio(Float.isNaN(targetAspectRatio) ? CropImageView.SOURCE_IMAGE_ASPECT_RATIO : targetAspectRatio);
        } else if (aspectRatioList != null && aspectRationSelectedByDefault < aspectRatioList.size()) {
            float targetAspectRatio = aspectRatioList.get(aspectRationSelectedByDefault).getAspectRatioX() / aspectRatioList.get(aspectRationSelectedByDefault).getAspectRatioY();
            mGestureCropImageView.setTargetAspectRatio(Float.isNaN(targetAspectRatio) ? CropImageView.SOURCE_IMAGE_ASPECT_RATIO : targetAspectRatio);
        } else {
            mGestureCropImageView.setTargetAspectRatio(CropImageView.SOURCE_IMAGE_ASPECT_RATIO);
        }

        // Result bitmap max size options
        int maxSizeX = intent.getIntExtra(UCrop.EXTRA_MAX_SIZE_X, 0);
        int maxSizeY = intent.getIntExtra(UCrop.EXTRA_MAX_SIZE_Y, 0);

        if (maxSizeX > 0 && maxSizeY > 0) {
            mGestureCropImageView.setMaxResultImageSizeX(maxSizeX);
            mGestureCropImageView.setMaxResultImageSizeY(maxSizeY);
        }

        // The app's old crops are always square; the simple ratio bar keeps the chosen ratio.
        if (!intent.getBooleanExtra(UCrop.Options.EXTRA_SIMPLE_RATIO_BAR, false)) {
            mGestureCropImageView.setTargetAspectRatio(1f);
        }
    }

    private void setupSystemBars(@NonNull Intent intent) {
        boolean statusBarLight = intent.getBooleanExtra(UCrop.Options.EXTRA_STATUS_BAR_LIGHT, true);
        boolean navigationBarLight = intent.getBooleanExtra(UCrop.Options.EXTRA_NAVIGATION_BAR_LIGHT, false);

        SystemBarStyle statusBarStyle = statusBarLight
                ? SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                : SystemBarStyle.dark(Color.TRANSPARENT);
        SystemBarStyle navigationBarStyle = navigationBarLight
                ? SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                : SystemBarStyle.dark(Color.TRANSPARENT);

        EdgeToEdge.enable(this, statusBarStyle, navigationBarStyle);
    }

    private void setupViews(@NonNull Intent intent) {
        mToolbarColor = intent.getIntExtra(UCrop.Options.EXTRA_TOOL_BAR_COLOR, ContextCompat.getColor(this, R.color.ucrop_color_toolbar));
        mActiveControlsWidgetColor = intent.getIntExtra(UCrop.Options.EXTRA_UCROP_COLOR_CONTROLS_WIDGET_ACTIVE, ContextCompat.getColor(this, R.color.ucrop_color_active_controls_color));

        mToolbarWidgetColor = intent.getIntExtra(UCrop.Options.EXTRA_UCROP_WIDGET_COLOR_TOOLBAR, ContextCompat.getColor(this, R.color.ucrop_color_toolbar_widget));
        mToolbarCancelDrawable = intent.getIntExtra(UCrop.Options.EXTRA_UCROP_WIDGET_CANCEL_DRAWABLE, R.drawable.ucrop_ic_cross);
        mToolbarCropDrawable = intent.getIntExtra(UCrop.Options.EXTRA_UCROP_WIDGET_CROP_DRAWABLE, R.drawable.ucrop_ic_done);
        mToolbarTitle = intent.getStringExtra(UCrop.Options.EXTRA_UCROP_TITLE_TEXT_TOOLBAR);
        mToolbarTitle = mToolbarTitle != null ? mToolbarTitle : getResources().getString(R.string.ucrop_label_edit_photo);
        mLogoColor = intent.getIntExtra(UCrop.Options.EXTRA_UCROP_LOGO_COLOR, ContextCompat.getColor(this, R.color.ucrop_color_default_logo));
        mShowBottomControls = !intent.getBooleanExtra(UCrop.Options.EXTRA_HIDE_BOTTOM_CONTROLS, false);
        mSimpleRatioBar = intent.getBooleanExtra(UCrop.Options.EXTRA_SIMPLE_RATIO_BAR, false);
        mRootViewBackgroundColor = intent.getIntExtra(UCrop.Options.EXTRA_UCROP_ROOT_VIEW_BACKGROUND_COLOR, ContextCompat.getColor(this, R.color.ucrop_color_crop_background));

        setupAppBar();
        initiateRootViews();

        if (mShowBottomControls) {

            ViewGroup viewGroup = findViewById(R.id.ucrop_photobox);
            //ViewGroup wrapper = viewGroup.findViewById(R.id.controls_wrapper);
            //wrapper.setVisibility(View.VISIBLE);
            //LayoutInflater.from(this).inflate(R.layout.ucrop_controls, wrapper, true);

            mControlsTransition = new AutoTransition();
            mControlsTransition.setDuration(CONTROLS_ANIMATION_DURATION);

            /*mWrapperStateAspectRatio = findViewById(R.id.state_aspect_ratio);
            mWrapperStateAspectRatio.setOnClickListener(mStateClickListener);
            mWrapperStateRotate = findViewById(R.id.state_rotate);
            mWrapperStateRotate.setOnClickListener(mStateClickListener);
            mWrapperStateScale = findViewById(R.id.state_scale);
            mWrapperStateScale.setOnClickListener(mStateClickListener);*/

            //mLayoutAspectRatio = findViewById(R.id.layout_aspect_ratio);
            //mLayoutRotate = findViewById(R.id.layout_rotate_wheel);
            //mLayoutScale = findViewById(R.id.layout_scale_wheel);

            //View controlsWrapper = findViewById(R.id.controls_wrapper);
            int wrapperStatesHeight = getResources().getDimensionPixelSize(R.dimen.ucrop_height_wrapper_states);
            /*ViewCompat.setOnApplyWindowInsetsListener(controlsWrapper.findViewById(R.id.wrapper_states), (view, windowInsets) -> {
                Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
                view.setPaddingRelative(insets.left, 0, insets.right, insets.bottom);
                ViewGroup.LayoutParams layoutParams = view.getLayoutParams();
                int newWrapperStatesHeight = wrapperStatesHeight + insets.bottom;
                if (layoutParams.height != newWrapperStatesHeight) {
                    layoutParams.height = newWrapperStatesHeight;
                    view.setLayoutParams(layoutParams);
                }
                return windowInsets;
            });*/
            //setupAspectRatioWidget(intent);
            //setupRotateWidget();
            //setupScaleWidget();
            //setupStatesWrapper();
        }
    }

    /**
     * Configures and styles both status bar and toolbar.
     */
    private void setupAppBar() {
        final Toolbar toolbar = findViewById(R.id.toolbar);

        ViewCompat.setOnApplyWindowInsetsListener(toolbar, (view, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPaddingRelative(insets.left, insets.top, insets.right, 0);
            return windowInsets;
        });

        // Set all of the Toolbar coloring
        toolbar.setBackgroundColor(mToolbarColor);
        toolbar.setTitleTextColor(mToolbarWidgetColor);

        final TextView toolbarTitle = toolbar.findViewById(R.id.toolbar_title);
        toolbarTitle.setTextColor(mToolbarWidgetColor);
        toolbarTitle.setText(mToolbarTitle);

        // Color buttons inside the Toolbar
        Drawable stateButtonDrawable = ContextCompat.getDrawable(this, mToolbarCancelDrawable).mutate();
        stateButtonDrawable.setColorFilter(mToolbarWidgetColor, PorterDuff.Mode.SRC_ATOP);
        toolbar.setNavigationIcon(stateButtonDrawable);

        setSupportActionBar(toolbar);
        final ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setDisplayShowTitleEnabled(false);
        }
    }

    private void initiateRootViews() {
        mUCropView = findViewById(R.id.ucrop);
        mGestureCropImageView = mUCropView.getCropImageView();
        mOverlayView = mUCropView.getOverlayView();

        mGestureCropImageView.setTransformImageListener(mImageListener);

        ((ImageView) findViewById(R.id.image_view_logo)).setColorFilter(mLogoColor, PorterDuff.Mode.SRC_ATOP);

        findViewById(R.id.ucrop_frame).setBackgroundColor(mRootViewBackgroundColor);
        if (!mShowBottomControls) {
            RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) findViewById(R.id.ucrop_frame).getLayoutParams();
            params.bottomMargin = 0;
            findViewById(R.id.ucrop_frame).requestLayout();
        }
    }

    private final TransformImageView.TransformImageListener mImageListener = new TransformImageView.TransformImageListener() {
        @Override
        public void onRotate(float currentAngle) {
            setAngleText(currentAngle);
        }

        @Override
        public void onScale(float currentScale) {
            setScaleText(currentScale);
        }

        @Override
        public void onLoadComplete() {
            mUCropView.animate().alpha(1).setDuration(300).setInterpolator(new AccelerateInterpolator());
            mBlockingView.setClickable(false);
            mShowLoader = false;
            supportInvalidateOptionsMenu();
            refreshSimpleSave();
        }

        @Override
        public void onLoadFailure(@NonNull Exception e) {
            setResultError(e);
            finish();
        }

    };

    /**
     * Use {@link #mActiveControlsWidgetColor} for color filter
     */
    /*private void setupStatesWrapper() {
        ImageView stateScaleImageView = findViewById(R.id.image_view_state_scale);
        ImageView stateRotateImageView = findViewById(R.id.image_view_state_rotate);
        ImageView stateAspectRatioImageView = findViewById(R.id.image_view_state_aspect_ratio);

        stateScaleImageView.setImageDrawable(new SelectedStateListDrawable(stateScaleImageView.getDrawable(), mActiveControlsWidgetColor));
        stateRotateImageView.setImageDrawable(new SelectedStateListDrawable(stateRotateImageView.getDrawable(), mActiveControlsWidgetColor));
        stateAspectRatioImageView.setImageDrawable(new SelectedStateListDrawable(stateAspectRatioImageView.getDrawable(), mActiveControlsWidgetColor));
    }*/

   /* private void setupAspectRatioWidget(@NonNull Intent intent) {

        int aspectRationSelectedByDefault = intent.getIntExtra(UCrop.Options.EXTRA_ASPECT_RATIO_SELECTED_BY_DEFAULT, 0);
        ArrayList<AspectRatio> aspectRatioList = intent.getParcelableArrayListExtra(UCrop.Options.EXTRA_ASPECT_RATIO_OPTIONS);

        if (aspectRatioList == null || aspectRatioList.isEmpty()) {
            aspectRationSelectedByDefault = 2;

            aspectRatioList = new ArrayList<>();
            aspectRatioList.add(new AspectRatio(null, 1, 1));
            aspectRatioList.add(new AspectRatio(null, 3, 4));
            aspectRatioList.add(new AspectRatio(getString(R.string.ucrop_label_original).toUpperCase(), CropImageView.SOURCE_IMAGE_ASPECT_RATIO, CropImageView.SOURCE_IMAGE_ASPECT_RATIO));
            aspectRatioList.add(new AspectRatio(null, 3, 2));
            aspectRatioList.add(new AspectRatio(null, 16, 9));
        }

        //LinearLayout wrapperAspectRatioList = findViewById(R.id.layout_aspect_ratio);

        FrameLayout wrapperAspectRatio;
        AspectRatioTextView aspectRatioTextView;
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT);
        lp.weight = 1;
        for (AspectRatio aspectRatio : aspectRatioList) {
            wrapperAspectRatio = (FrameLayout) getLayoutInflater().inflate(R.layout.ucrop_aspect_ratio, null);
            wrapperAspectRatio.setLayoutParams(lp);
            aspectRatioTextView = ((AspectRatioTextView) wrapperAspectRatio.getChildAt(0));
            aspectRatioTextView.setActiveColor(mActiveControlsWidgetColor);
            aspectRatioTextView.setAspectRatio(aspectRatio);

            //wrapperAspectRatioList.addView(wrapperAspectRatio);
            mCropAspectRatioViews.add(wrapperAspectRatio);
        }

        mCropAspectRatioViews.get(aspectRationSelectedByDefault).setSelected(true);

        for (ViewGroup cropAspectRatioView : mCropAspectRatioViews) {
            cropAspectRatioView.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    mGestureCropImageView.setTargetAspectRatio(((AspectRatioTextView) ((ViewGroup) v).getChildAt(0)).getAspectRatio(v.isSelected()));
                    mGestureCropImageView.setImageToWrapCropBounds();
                    if (!v.isSelected()) {
                        for (ViewGroup cropAspectRatioView : mCropAspectRatioViews) {
                            cropAspectRatioView.setSelected(cropAspectRatioView == v);
                        }
                    }
                }
            });
        }
    }*/

   /* private void setupRotateWidget() {
        mTextViewRotateAngle = findViewById(R.id.text_view_rotate);
        ((HorizontalProgressWheelView) findViewById(R.id.rotate_scroll_wheel))
                .setScrollingListener(new HorizontalProgressWheelView.ScrollingListener() {
                    @Override
                    public void onScroll(float delta, float totalDistance) {
                        mGestureCropImageView.postRotate(delta / ROTATE_WIDGET_SENSITIVITY_COEFFICIENT);
                    }

                    @Override
                    public void onScrollEnd() {
                        mGestureCropImageView.setImageToWrapCropBounds();
                    }

                    @Override
                    public void onScrollStart() {
                        mGestureCropImageView.cancelAllAnimations();
                    }
                });

        ((HorizontalProgressWheelView) findViewById(R.id.rotate_scroll_wheel)).setMiddleLineColor(mActiveControlsWidgetColor);


        findViewById(R.id.wrapper_reset_rotate).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                resetRotation();
            }
        });
        findViewById(R.id.wrapper_rotate_by_angle).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                rotateByAngle(90);
            }
        });
        setAngleTextColor(mActiveControlsWidgetColor);
    }

    private void setupScaleWidget() {
        mTextViewScalePercent = findViewById(R.id.text_view_scale);
        ((HorizontalProgressWheelView) findViewById(R.id.scale_scroll_wheel))
                .setScrollingListener(new HorizontalProgressWheelView.ScrollingListener() {
                    @Override
                    public void onScroll(float delta, float totalDistance) {
                        if (delta > 0) {
                            mGestureCropImageView.zoomInImage(mGestureCropImageView.getCurrentScale()
                                    + delta * ((mGestureCropImageView.getMaxScale() - mGestureCropImageView.getMinScale()) / SCALE_WIDGET_SENSITIVITY_COEFFICIENT));
                        } else {
                            mGestureCropImageView.zoomOutImage(mGestureCropImageView.getCurrentScale()
                                    + delta * ((mGestureCropImageView.getMaxScale() - mGestureCropImageView.getMinScale()) / SCALE_WIDGET_SENSITIVITY_COEFFICIENT));
                        }
                    }

                    @Override
                    public void onScrollEnd() {
                        mGestureCropImageView.setImageToWrapCropBounds();
                    }

                    @Override
                    public void onScrollStart() {
                        mGestureCropImageView.cancelAllAnimations();
                    }
                });
        ((HorizontalProgressWheelView) findViewById(R.id.scale_scroll_wheel)).setMiddleLineColor(mActiveControlsWidgetColor);

        setScaleTextColor(mActiveControlsWidgetColor);
    }*/
    private void setAngleText(float angle) {
        int degree = (int) angle;
        if (degree == 0) {
            hideRotationTooltip();
        } else {
            showRotationTooltip(degree);
        }
    }

    private void showRotationTooltip(int degree) {
        String degreeText = degree + "°";
        rotationTooltip.setText(degreeText);

        rotationTooltip.setVisibility(View.VISIBLE);
        rotationClose.setVisibility(View.VISIBLE);

        rotationTooltip.setTranslationY(60f);
        rotationClose.post(() -> {
            rotationClose.setTranslationX(rotationTooltip.getX() + rotationTooltip.getWidth() - 36);
            rotationClose.setTranslationY(20f);
        });
    }

    private void setAngleTextColor(int textColor) {
        if (mTextViewRotateAngle != null) {
            mTextViewRotateAngle.setTextColor(textColor);
        }
    }

    private void setScaleText(float scale) {
        if (mTextViewScalePercent != null) {
            mTextViewScalePercent.setText(String.format(Locale.getDefault(), "%d%%", (int) (scale * 100)));
        }
    }

    private void setScaleTextColor(int textColor) {
        if (mTextViewScalePercent != null) {
            mTextViewScalePercent.setTextColor(textColor);
        }
    }

    private void resetRotation() {
        mGestureCropImageView.postRotate(-mGestureCropImageView.getCurrentAngle());
        mGestureCropImageView.setImageToWrapCropBounds();
    }

    private void rotateByAngle(int angle) {
        mGestureCropImageView.postRotate(angle);
        mGestureCropImageView.setImageToWrapCropBounds();
    }

    private final View.OnClickListener mStateClickListener = new View.OnClickListener() {
        @Override
        public void onClick(View v) {
            if (!v.isSelected()) {
                setWidgetState(v.getId());
            }
        }
    };

    private void setInitialState() {
        if (mShowBottomControls) {
            /*if (mWrapperStateAspectRatio.getVisibility() == View.VISIBLE) {
                setWidgetState(R.id.state_aspect_ratio);
            } else {
                setWidgetState(R.id.state_scale);
            }*/
        } else {
            setAllowedGestures(0);
        }
    }

    private void setWidgetState(@IdRes int stateViewId) {
        if (!mShowBottomControls) return;

        /*mWrapperStateAspectRatio.setSelected(stateViewId == R.id.state_aspect_ratio);
        mWrapperStateRotate.setSelected(stateViewId == R.id.state_rotate);
        mWrapperStateScale.setSelected(stateViewId == R.id.state_scale);*/

        //mLayoutAspectRatio.setVisibility(stateViewId == R.id.state_aspect_ratio ? View.VISIBLE : View.GONE);
        //mLayoutRotate.setVisibility(stateViewId == R.id.state_rotate ? View.VISIBLE : View.GONE);
        //mLayoutScale.setVisibility(stateViewId == R.id.state_scale ? View.VISIBLE : View.GONE);

        changeSelectedTab(stateViewId);

        if (stateViewId == R.id.state_scale) {
            setAllowedGestures(0);
        } else if (stateViewId == R.id.state_rotate) {
            setAllowedGestures(1);
        } else {
            setAllowedGestures(2);
        }
    }

    private void changeSelectedTab(int stateViewId) {
        TransitionManager.beginDelayedTransition(findViewById(R.id.ucrop_photobox), mControlsTransition);

        /*mWrapperStateScale.findViewById(R.id.text_view_scale).setVisibility(stateViewId == R.id.state_scale ? View.VISIBLE : View.GONE);
        mWrapperStateAspectRatio.findViewById(R.id.text_view_crop).setVisibility(stateViewId == R.id.state_aspect_ratio ? View.VISIBLE : View.GONE);
        mWrapperStateRotate.findViewById(R.id.text_view_rotate).setVisibility(stateViewId == R.id.state_rotate ? View.VISIBLE : View.GONE);*/

    }

    private void setAllowedGestures(int tab) {
        mGestureCropImageView.setScaleEnabled(mAllowedGestures[tab] == ALL || mAllowedGestures[tab] == SCALE);
        mGestureCropImageView.setRotateEnabled(mAllowedGestures[tab] == ALL || mAllowedGestures[tab] == ROTATE);
    }

    /**
     * Adds view that covers everything below the Toolbar.
     * When it's clickable - user won't be able to click/touch anything below the Toolbar.
     * Need to block user input while loading and cropping an image.
     */
    private void addBlockingView() {
        if (mBlockingView == null) {
            mBlockingView = new View(this);
            RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            lp.addRule(RelativeLayout.BELOW, R.id.toolbar);
            mBlockingView.setLayoutParams(lp);
            mBlockingView.setClickable(true);
        }

        ((RelativeLayout) findViewById(R.id.ucrop_photobox)).addView(mBlockingView);
    }

    protected void cropAndSaveImage() {
        mBlockingView.setClickable(true);
        mShowLoader = true;
        supportInvalidateOptionsMenu();
        refreshSimpleSave();

        mGestureCropImageView.cropAndSaveImage(mCompressFormat, mCompressQuality, new BitmapCropCallback() {

            @Override
            public void onBitmapCropped(@NonNull Uri resultUri, int offsetX, int offsetY, int imageWidth, int imageHeight) {
                setResultUri(resultUri, mGestureCropImageView.getTargetAspectRatio(), offsetX, offsetY, imageWidth, imageHeight);
                finish();
            }

            @Override
            public void onCropFailure(@NonNull Throwable t) {
                setResultError(t);
                finish();
            }
        });
    }

    protected void setResultUri(Uri uri, float resultAspectRatio, int offsetX, int offsetY, int imageWidth, int imageHeight) {
        setResult(RESULT_OK, new Intent()
                .putExtra(UCrop.EXTRA_OUTPUT_URI, uri)
                .putExtra(UCrop.EXTRA_OUTPUT_CROP_ASPECT_RATIO, resultAspectRatio)
                .putExtra(UCrop.EXTRA_OUTPUT_IMAGE_WIDTH, imageWidth)
                .putExtra(UCrop.EXTRA_OUTPUT_IMAGE_HEIGHT, imageHeight)
                .putExtra(UCrop.EXTRA_OUTPUT_OFFSET_X, offsetX)
                .putExtra(UCrop.EXTRA_OUTPUT_OFFSET_Y, offsetY)
        );
    }

    protected void setResultError(Throwable throwable) {
        setResult(UCrop.RESULT_ERROR, new Intent().putExtra(UCrop.EXTRA_ERROR, throwable));
    }

}
