package tv.jacred.client;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.TransitionDrawable;
import android.graphics.Outline;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.AbsListView;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;

import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import java.io.InputStream;

/**
 * The tvhome launcher's frosted-glass look. Every window's background is the photo the home
 * screen is showing, blurred and dimmed, and small controls lift slightly when they take focus,
 * as the launcher's pills do. While a poster card has focus, its poster, blurred, takes the
 * wallpaper's place, and the wallpaper fades back once focus leaves the posters.
 *
 * <p>The launcher names its current photo in the intent that starts this app; the photo itself
 * is read from the launcher's own assets, so this app ships no images. Without the launcher the
 * theme's plain gradient stays.
 */
final class Glass {
    static final String LAUNCHER = "com.mihir.tvhome";
    static final String EXTRA_WALLPAPER = LAUNCHER + ".WALLPAPER";
    private static final String DEFAULT_WALLPAPER = "wallpapers/01.jpg";

    /** Width the photo is blurred at. Stretched to the screen it is only a soft wash anyway. */
    private static final int BLUR_WIDTH = 192;
    private static final int BLUR_RADIUS = 8;
    private static final float LIFT = 1.06f;

    /** Focus has to rest this long before the backdrop follows it, so scrolling stays cheap. */
    private static final long HOVER_DELAY_MS = 180;
    private static final int FADE_MS = 450;

    /** One blurred photo per process, so moving between screens never decodes it again. */
    private static String cachedName;
    private static Bitmap cached;
    /** Blurred posters by source bitmap: the loader's cache hands back the same instance. */
    private static final LruCache<Bitmap, Bitmap> POSTERS = new LruCache<>(24);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Runnable pendingHover;

    private Glass() {
    }

    /** Stores the wallpaper the launcher was showing when it started this app. */
    static void remember(Prefs prefs, Intent intent) {
        String name = intent == null ? null : intent.getStringExtra(EXTRA_WALLPAPER);
        if (name != null && name.startsWith("wallpapers/")) {
            prefs.set(Prefs.WALLPAPER, name);
        }
    }

    /** Paints the activity's window with the blurred wallpaper and turns on the focus lift. */
    static void apply(Activity activity) {
        liftOnFocus(activity);
        final String name = new Prefs(activity).get(Prefs.WALLPAPER, DEFAULT_WALLPAPER);
        if (cached != null && name.equals(cachedName)) {
            Drawable wall = backdrop(activity, cached);
            activity.getWindow().getDecorView().setTag(R.id.glass_backdrop, wall);
            activity.getWindow().setBackgroundDrawable(wall);
            return;
        }
        final Context app = activity.getApplicationContext();
        Ui.background(activity, () -> load(app, name), (bitmap, error) -> {
            if (bitmap == null) {
                return; // no launcher, or no such photo: the theme's gradient stays
            }
            cached = bitmap;
            cachedName = name;
            fadeTo(activity, backdrop(activity, bitmap));
        });
    }

    /**
     * Follows focus to {@code focused}: a card carrying a tagged poster, or a list whose selected
     * row does. Anything else brings the wallpaper back. A card whose poster has not loaded yet
     * leaves the backdrop as it is rather than flashing the wallpaper.
     */
    static void hover(final Activity activity, View focused) {
        if (pendingHover != null) {
            MAIN.removeCallbacks(pendingHover);
        }
        final View target = focused instanceof AbsListView
                ? ((AbsListView) focused).getSelectedView() : focused;
        pendingHover = () -> {
            pendingHover = null;
            if (activity.isFinishing() || activity.isDestroyed()) {
                return;
            }
            ImageView poster = target == null ? null : findPoster(target);
            if (poster == null) {
                if (cached != null) {
                    fadeTo(activity, backdrop(activity, cached));
                }
                return;
            }
            if (!(poster.getDrawable() instanceof BitmapDrawable)) {
                return;
            }
            Bitmap source = ((BitmapDrawable) poster.getDrawable()).getBitmap();
            if (source == null) {
                return;
            }
            Bitmap blurred = POSTERS.get(source);
            if (blurred == null) {
                // A portrait poster stretched to the screen's shape: once blurred only its
                // colours are left, and those survive the stretch.
                blurred = blur(Bitmap.createScaledBitmap(source, BLUR_WIDTH, BLUR_WIDTH * 9 / 16, true));
                POSTERS.put(source, blurred);
            }
            fadeTo(activity, backdrop(activity, blurred));
        };
        MAIN.postDelayed(pendingHover, HOVER_DELAY_MS);
    }

    private static ImageView findPoster(View view) {
        if (view instanceof ImageView && view.getTag(R.id.glass_poster) != null) {
            return (ImageView) view;
        }
        if (view instanceof ViewGroup && !(view instanceof AbsListView)) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                ImageView found = findPoster(group.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** Crossfades the window from whatever backdrop it shows (or is fading to) to {@code to}. */
    private static void fadeTo(Activity activity, Drawable to) {
        View decor = activity.getWindow().getDecorView();
        Object current = decor.getTag(R.id.glass_backdrop);
        Drawable from = current instanceof Drawable ? (Drawable) current : decor.getBackground();
        decor.setTag(R.id.glass_backdrop, to);
        if (from == null) {
            activity.getWindow().setBackgroundDrawable(to);
            return;
        }
        // From the last target, never from a running fade: nesting fades would grow forever.
        TransitionDrawable fade = new TransitionDrawable(new Drawable[]{from, to});
        fade.setCrossFadeEnabled(true);
        activity.getWindow().setBackgroundDrawable(fade);
        fade.startTransition(FADE_MS);
    }

    private static Drawable backdrop(Activity activity, Bitmap bitmap) {
        Drawable photo = new BitmapDrawable(activity.getResources(), bitmap);
        // Darker at the top (titles) and bottom, lighter in the middle, as on the launcher.
        // Light enough that the photo still reads as the launcher's, not as a dark gradient.
        Drawable scrim = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x99000000, 0x4D000000, 0x80000000});
        return new LayerDrawable(new Drawable[]{photo, scrim});
    }

    private static Bitmap load(Context app, String name) throws Exception {
        Context launcher = app.createPackageContext(LAUNCHER, 0);
        Bitmap photo;
        try (InputStream in = launcher.getAssets().open(name)) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = 8;
            photo = BitmapFactory.decodeStream(in, null, options);
        }
        if (photo == null) {
            return null;
        }
        int h = Math.max(1, Math.round(photo.getHeight() * (float) BLUR_WIDTH / photo.getWidth()));
        return blur(Bitmap.createScaledBitmap(photo, BLUR_WIDTH, h, true));
    }

    private static Bitmap blur(Bitmap small) {
        int w = small.getWidth();
        int h = small.getHeight();
        int[] pixels = new int[w * h];
        int[] scratch = new int[w * h];
        small.getPixels(pixels, 0, w, 0, 0, w, h);
        // Three box blurs approximate a Gaussian. Each call blurs rows and writes them
        // transposed, so two calls cover both directions and restore the orientation.
        for (int pass = 0; pass < 3; pass++) {
            blurRowsTransposed(pixels, scratch, w, h, BLUR_RADIUS);
            blurRowsTransposed(scratch, pixels, h, w, BLUR_RADIUS);
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888);
    }

    /** Box-blurs each row of {@code in} (w by h) and writes it as a column of {@code out}. */
    private static void blurRowsTransposed(int[] in, int[] out, int w, int h, int r) {
        int span = 2 * r + 1;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int red = 0;
            int green = 0;
            int blue = 0;
            for (int i = -r; i <= r; i++) {
                int p = in[row + Math.min(Math.max(i, 0), w - 1)];
                red += (p >> 16) & 0xFF;
                green += (p >> 8) & 0xFF;
                blue += p & 0xFF;
            }
            for (int x = 0; x < w; x++) {
                out[x * h + y] = 0xFF000000 | (red / span) << 16 | (green / span) << 8 | (blue / span);
                int add = in[row + Math.min(x + r + 1, w - 1)];
                int drop = in[row + Math.max(x - r, 0)];
                red += ((add >> 16) & 0xFF) - ((drop >> 16) & 0xFF);
                green += ((add >> 8) & 0xFF) - ((drop >> 8) & 0xFF);
                blue += (add & 0xFF) - (drop & 0xFF);
            }
        }
    }

    /**
     * Small controls (buttons, chips) grow a little while focused. Lists, grids, scrollers and
     * text fields do not: scaling a whole list would move every row in it. Nor does anything
     * inside a scroller, which clips the grown edge; its white ring already marks focus.
     */
    private static void liftOnFocus(Activity activity) {
        final int maxWidth = activity.getResources().getDisplayMetrics().widthPixels / 3;
        activity.getWindow().getDecorView().getViewTreeObserver()
                .addOnGlobalFocusChangeListener((oldFocus, newFocus) -> {
                    if (oldFocus != null) {
                        oldFocus.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
                    }
                    if (newFocus != null && liftable(newFocus, maxWidth)) {
                        newFocus.animate().scaleX(LIFT).scaleY(LIFT).setDuration(200).start();
                    }
                    hover(activity, newFocus);
                });
    }

    /**
     * Rounds a card's poster at the top, concentric with the card around it: the card's radius
     * less the inset. The outline runs past the bottom edge, so the bottom corners stay square
     * where the poster meets the title. Also marks it as the card's picture for {@link #hover}.
     */
    static void roundTop(View poster) {
        final float radius = poster.getResources().getDimension(R.dimen.radius)
                - poster.getResources().getDimension(R.dimen.space_s);
        poster.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(),
                        view.getHeight() + Math.round(radius), radius);
            }
        });
        poster.setClipToOutline(true);
        poster.setTag(R.id.glass_poster, Boolean.TRUE);
    }

    private static boolean liftable(View view, int maxWidth) {
        if (view instanceof AbsListView || view instanceof ScrollView || view instanceof EditText) {
            return false;
        }
        if (view.getWidth() > maxWidth) {
            return false;
        }
        for (ViewParent p = view.getParent(); p != null; p = p.getParent()) {
            if (p instanceof AbsListView || p instanceof ScrollView || p instanceof HorizontalScrollView) {
                return false;
            }
        }
        // Let the lift draw past its row and the screen's margins instead of being cut off.
        // Every ancestor clips to its own bounds and padding, not just the parent.
        for (ViewParent p = view.getParent(); p instanceof ViewGroup; p = p.getParent()) {
            ViewGroup group = (ViewGroup) p;
            group.setClipChildren(false);
            group.setClipToPadding(false);
            keepScrollersClipped(group);
        }
        return true;
    }

    /**
     * A view is clipped to its bounds by its parent, so unclipping a container also unclips its
     * direct children. For a list or scroller that would let rows scrolled out of it draw over
     * the screen around it; pin its clip to its own bounds instead.
     */
    private static void keepScrollersClipped(ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            boolean scrolls = child instanceof AbsListView || child instanceof ScrollView
                    || child instanceof HorizontalScrollView;
            if (!scrolls || child.getTag(R.id.glass_clip) != null) {
                continue;
            }
            child.setTag(R.id.glass_clip, Boolean.TRUE);
            child.setClipBounds(new Rect(0, 0, child.getWidth(), child.getHeight()));
            child.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop,
                    oldRight, oldBottom) -> v.setClipBounds(new Rect(0, 0, right - left, bottom - top)));
        }
    }
}
