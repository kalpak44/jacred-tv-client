package tv.jacred.client;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.widget.TextView;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The drawing primitives of the tvhome launcher's look, for screens built in code rather than
 * from layouts: thin type, translucent bands, and the white focus fill with dark text.
 */
final class Look {
    static final int INK = 0xFF111111;
    // Destructive actions, as on the launcher and in the system's own dialogs.
    static final int RED = 0xFFFF453A;
    static final Handler MAIN = new Handler(Looper.getMainLooper());
    static final ExecutorService IO = Executors.newSingleThreadExecutor(Ui.threadFactory("player"));

    private Look() {
    }

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static TextView text(Context c, float sp, String family, int color) {
        TextView t = new TextView(c);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(Typeface.create(family, Typeface.NORMAL));
        t.setTextColor(color);
        return t;
    }

    static GradientDrawable rounded(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    /** The launcher dock's translucent band. */
    static GradientDrawable band(Context c) {
        GradientDrawable g = rounded(0x1FFFFFFF, dp(c, 26));
        g.setStroke(dp(c, 1), 0x14FFFFFF);
        return g;
    }

    /** Dark while selected or focused (on the white fill), light otherwise. */
    static ColorStateList focusColors(int on, int off) {
        return new ColorStateList(
                new int[][]{{android.R.attr.state_selected}, {android.R.attr.state_focused}, {}},
                new int[]{on, on, off});
    }

    static String clock(long ms) {
        long s = Math.max(0, ms / 1000);
        return s >= 3600
                ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }
}
