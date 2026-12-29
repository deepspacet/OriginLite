package io.github.luze0y.fucsuperx; // Origin Lite modified this FucSuperX file on 2026-12-23. GPL-3.0. See THIRD_PARTY_NOTICES.md.

import android.content.res.Configuration;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.icu.util.Calendar;
import android.icu.util.ChineseCalendar;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.TextView;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;

import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.XposedModule;

/**
 * 通知中心顶部时间 / 日期改成 iOS 式大号居中。
 * 日期居中放在上面一行（右侧按钮保持在这一行），时间放大后居中放在下面。
 * 只作用于通知中心（父级为 VivoSimpleHeaderContainer 的 VivoQSHeader），控制中心不动。
 *   nc_bigclock      1 开（默认）/ 0 关
 *   nc_clock_scale   时间字号倍数 1~3，默认 2
 *   nc_land_split    横屏分栏时，时间日期在所在半屏垂直居中（与 NcLand 共用开关，左右由 nc_land_side 决定）
 *   nc_clock_offset  时间 / 日期整体下移距离 0~200dp，默认 42（约为原顶部距离的一倍）
 *   nc_date_oneline  1 开（默认）/ 0 关：日期与星期显示在同一行
 * 时间放大后超出可用宽度（如开启显秒）时自动缩小到正好一行，不会被换行。
 */
final class NcHeader {
    private static final String TAG = "FucSuperX";
    private static final String HEADER = "com.vivo.systemuiplugin.systemui.statusbar.header.VivoQSHeader";
    private static final String CONTAINER = "com.vivo.systemuiplugin.systemui.VivoSimpleHeaderContainer";
    private static final String PKG = "com.vivo.systemuiplugin";
    private static final int ID_DATE = 0x770b06b5, ID_ICONS = 0x770b0331; // right_date / icon_container 兜底

    private final XposedModule module;
    private final ClassLoader systemUiLoader;
    private volatile boolean on = true;
    private volatile float scale = 2f;
    private volatile float offsetDp = 42f;
    private volatile boolean landSplit = true;
    private volatile boolean dateOneLine = true;
    private final Map<View, Integer> availW = new WeakHashMap<>();        // header -> 时间可用宽度
    private record DateText(CharSequence original, String rendered) {}
    private final Map<TextView, DateText> dates = new WeakHashMap<>();
    private record DateBounds(int lines, int pixels, TextUtils.TruncateAt ellipsis) {}
    private final Map<TextView, DateBounds> dateBounds = new WeakHashMap<>();
    private final Map<TextView, Object[]> metrics = new WeakHashMap<>(); // {includeFontPadding, fallbackLineSpacing, extra, mult}
    /** 紧凑模式下时间数字的可见下沿（相对时间控件顶部），供横屏清除按钮定位。 */
    static final Map<View, Integer> VISUAL_BOTTOM = new WeakHashMap<>();
    private Class<?> headerClass;
    private Field fClock;
    private Method mSetMeasured;
    private int idDate, idIcons;
    private final Map<View, Boolean> headers = new WeakHashMap<>();      // header -> 是否通知中心（null = 未判定）
    private final Map<TextView, float[]> sizes = new WeakHashMap<>();    // 时间 -> {系统字号, 上次写入}
    private final Map<TextView, Integer> gravity = new WeakHashMap<>();  // 日期 -> 原 gravity
    private final Handler main = new Handler(Looper.getMainLooper());

    NcHeader(XposedModule module, ClassLoader systemUiLoader) {
        this.module = module;
        this.systemUiLoader = systemUiLoader;
    }

    void install(ClassLoader cl) throws Throwable {
        load();
        Conf.subscribe(k -> {
            if (k != null && k.startsWith("nc_")) {
                main.post(() -> {
                    load(); refreshAll();
                });
            }
        });
        headerClass = cl.loadClass(HEADER);
        fClock = headerClass.getDeclaredField("mHeaderClock");
        fClock.setAccessible(true);
        mSetMeasured = View.class.getDeclaredMethod("setMeasuredDimension", int.class, int.class);
        mSetMeasured.setAccessible(true);

        Method ucr = headerClass.getDeclaredMethod("updateClockResource", boolean.class);
        module.hook(ucr).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object r = chain.proceed();
            View h = (View) chain.getThisObject();
            track(h);
            applyStyle(h);
            return r;
        });
        Method att = headerClass.getDeclaredMethod("onAttachedToWindow");
        module.hook(att).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object r = chain.proceed();
            View h = (View) chain.getThisObject();
            // The header can be reattached after its ancestors have changed.
            synchronized (headers) { headers.put(h, null); }
            applyStyle(h);
            h.requestLayout();
            return r;
        });
        // 旋转屏幕时系统不一定重设时间字号：这里按当前方向重算（横屏恢复系统字号），否则放大的字会被裁掉
        Method occ = headerClass.getDeclaredMethod("onConfigurationChanged", Configuration.class);
        module.hook(occ).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object r = chain.proceed();
            View h = (View) chain.getThisObject();
            track(h);
            applyStyle(h);
            h.requestLayout();
            return r;
        });
        // 使用原生飞行动画时，在测量过渡时钟之前同步字体与行高。
        Method gvw = headerClass.getDeclaredMethod("getViewWidth", View.class);
        module.hook(gvw).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object a = chain.getArg(0);
            View h = (View) chain.getThisObject();
            TextView c = clock(h);
            if (a instanceof TextView && a != c && c != null) {
                syncFake((TextView) a, c, h);
            }
            return chain.proceed();
        });
        // VivoQSHeader 没有覆写 onMeasure，挂在父类 ConstraintLayout 上并按实例过滤
        Method om = headerClass.getSuperclass().getDeclaredMethod("onMeasure", int.class, int.class);
        module.hook(om).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object r = chain.proceed();
            Object self = chain.getThisObject();
            if (headerClass.isInstance(self) && active((View) self)) remeasure((View) self, (Integer) chain.getArg(0));
            return r;
        });
        Method ol = headerClass.getDeclaredMethod("onLayout", boolean.class, int.class, int.class, int.class, int.class);
        module.hook(ol).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object r = chain.proceed();
            View h = (View) chain.getThisObject();
            if (active(h)) {
                relayout(h);
            }
            return r;
        });
        // 日期文本由 VivoDateView.updateDate 按「M月d日\nEEEE」生成（日期变化、语言、时区等都会重设），每次生成后合并成一行
        try {
            Class<?> dv = cl.loadClass("com.vivo.systemuiplugin.systemui.statusbar.header.VivoDateView");
            Method updateDate = dv.getDeclaredMethod("updateDate");
            module.hook(updateDate).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                TextView t = (TextView) chain.getThisObject();
                CharSequence before = t.getText();
                Object r = chain.proceed();
                ViewParent p = t.getParent();
                if (p instanceof View && headerClass.isInstance(p)) {
                    if (!TextUtils.equals(before, t.getText())) dates.remove(t); // VivoDateView 这次确实写入了新原文
                    updateDateText((View) p, t);
                }
                return r;
            });
        } catch (Throwable t) {
            Log.w(TAG, "nc header: date view hook failed: " + t);
        }
        Log.i(TAG, "nc header hooks installed, on=" + on + " scale=" + scale);
    }


    private void track(View h) {
        synchronized (headers) {
            if (!headers.containsKey(h)) headers.put(h, null);
        }
    }

    private boolean isNc(View h) {
        Boolean c;
        synchronized (headers) {
            c = headers.get(h);
        }
        if (c != null) return c;
        ViewParent p = h.getParent();
        if (p == null) return false; // 尚未挂到父级，下次再判定
        boolean nc = false;
        for (int i = 0; i < 6 && p != null; i++, p = p.getParent()) {
            if (CONTAINER.equals(p.getClass().getName())) {
                nc = true;
                break;
            }
        }
        synchronized (headers) {
            headers.put(h, nc);
        }
        Log.i(TAG, "nc header " + Integer.toHexString(System.identityHashCode(h)) + " notification=" + nc);
        return nc;
    }

    private boolean active(View h) {
        boolean portrait = h.getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
        return on && (portrait || landSplit) && isNc(h);
    }

    private TextView clock(View h) {
        try {
            Object c = fClock.get(h);
            return c instanceof TextView ? (TextView) c : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private View child(View h, String name, int fallback, boolean date) {
        int id = date ? idDate : idIcons;
        if (id == 0) {
            id = h.getResources().getIdentifier(name, "id", PKG);
            if (id == 0) id = fallback;
            if (date) idDate = id;
            else idIcons = id;
        }
        return h.findViewById(id);
    }

    /** 时间字号 = 系统字号 × 倍数；日期文字居中。关闭或不适用时恢复系统值。 */
    private void applyStyle(View h) {
        boolean act = active(h);
        TextView c = clock(h);
        if (c != null) {
            sizeClock(h, c, act);
        }
        View d = child(h, "right_date", ID_DATE, true);
        if (d instanceof TextView) {
            TextView t = (TextView) d;
            updateDateText(h, t);
            if (!gravity.containsKey(t)) gravity.put(t, t.getGravity());
            int g = act ? Gravity.CENTER_HORIZONTAL : gravity.get(t);
            if (t.getGravity() != g) t.setGravity(g);
        }
    }

    private void sizeClock(View h, TextView c, boolean act) {
        float now = c.getTextSize();
        float[] st = sizes.get(c);
        float base = st != null && Float.compare(now, st[1]) == 0 ? st[0] : now;
        float want = act ? base * scale : base;
        Integer aw;
        synchronized (availW) {
            aw = availW.get(h);
        }
        if (act && aw != null && aw > 0) {
            float tw = templateWidth(c, want);
            if (tw > aw) want = (float) Math.floor(want * aw / tw);
        }
        if (st == null) sizes.put(c, st = new float[2]);
        st[0] = base;
        st[1] = want;
        if (Float.compare(want, now) != 0) c.setTextSize(TypedValue.COMPLEX_UNIT_PX, want);
    }

    /** 按 size 排版时文字的宽度，所有数字按最宽的那个计算（不随时间变化）。 */
    private static float templateWidth(TextView c, float size) {
        CharSequence cs = c.getText();
        if (cs == null || cs.length() == 0) return 0;
        android.text.TextPaint p = new android.text.TextPaint(c.getPaint());
        p.setTextSize(size);
        char wide = '0';
        float ww = -1;
        for (char ch = '0'; ch <= '9'; ch++) {
            float w = p.measureText(String.valueOf(ch));
            if (w > ww) {
                ww = w;
                wide = ch;
            }
        }
        StringBuilder sb = new StringBuilder(cs.length());
        for (int i = 0; i < cs.length(); i++) {
            char ch = cs.charAt(i);
            sb.append(ch >= '0' && ch <= '9' ? wide : ch);
        }
        return p.measureText(sb.toString()) + c.getPaddingLeft() + c.getPaddingRight() + 1;
    }

    // Preserve the original limit mode (lines vs pixels) and restore it on exit.
    private void constrainDate(TextView t, boolean single) {
        if (single) {
            if (!dateBounds.containsKey(t)) {
                dateBounds.put(t, new DateBounds(t.getMaxLines(), t.getMaxHeight(), t.getEllipsize()));
            }
            if (t.getMaxLines() != 1) t.setMaxLines(1);
            if (t.getEllipsize() != TextUtils.TruncateAt.END) t.setEllipsize(TextUtils.TruncateAt.END);
        } else {
            DateBounds old = dateBounds.remove(t);
            if (old == null) return;
            if (t.getMaxLines() == 1) {
                if (old.lines() >= 0) t.setMaxLines(old.lines());
                else if (old.pixels() >= 0) t.setMaxHeight(old.pixels());
            }
            if (t.getEllipsize() == TextUtils.TruncateAt.END) t.setEllipsize(old.ellipsis());
        }
    }

    private void checkDateBeforeMeasure(View h, TextView t) {
        if (!dateOneLine || !portrait(h)) {
            if (dateBounds.containsKey(t)) updateDateText(h, t);
            return;
        }
        DateText saved = dates.get(t);
        if (saved == null || !TextUtils.equals(t.getText(), saved.rendered())) updateDateText(h, t);
        else constrainDate(t, true);
    }

    private void updateDateText(View h, TextView t) {
        if (!isNc(h) && !dateBounds.containsKey(t)) return;
        boolean single = active(h) && dateOneLine && portrait(h);
        constrainDate(t, single);
        CharSequence current = t.getText();
        DateText previous = dates.get(t);
        CharSequence original = previous != null && TextUtils.equals(current, previous.rendered())
                ? previous.original() : current;
        if (TextUtils.isEmpty(original)) return;
        String rendered = original.toString();
        if (single) rendered = rendered.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ')
                .replace('\u2028', ' ').replace('\u2029', ' ');
        if (!single && TextUtils.equals(original, rendered)) {
            dates.remove(t);
            if (!TextUtils.equals(current, original)) t.setText(original);
        } else {
            dates.put(t, new DateText(original, rendered));
            if (!TextUtils.equals(current, rendered)) t.setText(rendered);
        }
    }

    private void syncFake(TextView fake, TextView c, View h) {
        fake.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        fake.layout(fake.getLeft(), fake.getTop(), fake.getLeft() + fake.getMeasuredWidth(),
                fake.getTop() + fake.getMeasuredHeight());
    }

    /**
     * 紧凑模式（自选字体）下数字的可见上下沿，相对时间控件顶部；系统字体或未排版时返回 null。
     * 用「0123456789:」的边界，分钟变化时高度不跳动。
     */
    private int[] glyphs(TextView t) {
        if (!metrics.containsKey(t) || t.getLayout() == null) return null;
        Rect b = new Rect();
        String s = "0123456789:";
        t.getPaint().getTextBounds(s, 0, s.length(), b);
        if (b.height() <= 0) return null;
        int base = t.getPaddingTop() + t.getLayout().getLineBaseline(0);
        return new int[]{base + b.top, base + b.bottom};
    }

    private static int gap(View h) {
        return Math.round(6 * h.getResources().getDisplayMetrics().density);
    }

    /** 高度改为「日期一行 + 大号时间」。 */
    private void remeasure(View h, int wSpec) {
        View c = clock(h), d = child(h, "right_date", ID_DATE, true);
        if (c == null || d == null) return;
        int w = View.MeasureSpec.getSize(wSpec);
        if (w <= 0) w = h.getMeasuredWidth();
        int avail = Math.max(0, w - h.getPaddingLeft() - h.getPaddingRight());
        int at = View.MeasureSpec.makeMeasureSpec(avail, View.MeasureSpec.AT_MOST);
        int un = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        synchronized (availW) {
            availW.put(h, avail);
        }
        sizeClock(h, (TextView) c, true); // 文字（如显秒）或宽度变了时重新适配，未变时不做任何事
        c.measure(at, un);
        if (d instanceof TextView date) checkDateBeforeMeasure(h, date);
        d.measure(at, un);
        int[] g = glyphs((TextView) c);
        int content = d.getMeasuredHeight() + (g == null ? c.getMeasuredHeight() : gap(h) + g[1] - g[0] + gap(h));
        int need = h.getPaddingTop() + topOffset(h, content) + content + h.getPaddingBottom();
        if (need <= h.getMeasuredHeight()) return;
        try {
            mSetMeasured.invoke(h, h.getMeasuredWidthAndState(), need);
        } catch (Throwable t) {
            Log.w(TAG, "nc header measure failed", t);
        }
    }

    /** 日期居中在上，时间居中在下，右侧按钮与日期同一行。 */
    private void relayout(View h) {
        View c = clock(h), d = child(h, "right_date", ID_DATE, true), ic = child(h, "icon_container", ID_ICONS, false);
        if (c == null || d == null) return;
        int dw = d.getMeasuredWidth(), dh = d.getMeasuredHeight();
        int cw = c.getMeasuredWidth(), ch = c.getMeasuredHeight();
        int[] g = glyphs((TextView) c);
        int vis = g == null ? ch : gap(h) + g[1] - g[0] + gap(h); // 时间实际占用的高度
        int W = h.getWidth(), top = h.getPaddingTop() + topOffset(h, dh + vis);
        int dx = (W - dw) / 2;
        d.layout(dx, top, dx + dw, top + dh);
        int cx = (W - cw) / 2, cy = top + dh;
        if (g != null) cy += gap(h) - g[0]; // 让数字可见部分紧贴日期下方，控件上方的空白与日期重叠（日期在上层，点按不受影响）
        c.layout(cx, cy, cx + cw, cy + ch);
        synchronized (VISUAL_BOTTOM) {
            if (g != null) VISUAL_BOTTOM.put(c, g[1]);
            else VISUAL_BOTTOM.remove(c);
        }
        if (ic != null && ic.getVisibility() != View.GONE) {
            int iw = ic.getWidth(), ih = ic.getHeight(), il, it;
            if (h.getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT) {
                il = ic.getLeft(); // 竖屏：与日期同一行，横向位置不变
                it = top + Math.max(0, (dh - ih) / 2);
            } else {
                il = -firstVisibleLeft(ic); // 横屏：左半屏左上角（状态栏下方）
                it = landIconTop(h);
            }
            ic.layout(il, it, il + iw, it + ih);
        }
        h.setPivotX(cx + cw / 2f); // 系统展开动画以时间为中心缩放
        h.setPivotY(g == null ? cy + ch / 2f : cy + (g[0] + g[1]) / 2f);
    }


    private static int firstVisibleLeft(View v) {
        if (!(v instanceof android.view.ViewGroup)) return 0;
        android.view.ViewGroup g = (android.view.ViewGroup) v;
        int min = Integer.MAX_VALUE;
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (c.getVisibility() == View.VISIBLE) min = Math.min(min, c.getLeft());
        }
        return min == Integer.MAX_VALUE ? 0 : min;
    }

    private static int landIconTop(View h) {
        int id = h.getResources().getIdentifier("status_bar_height", "dimen", "android");
        int sb = id == 0 ? 0 : h.getResources().getDimensionPixelSize(id);
        int y = 0;
        for (View v = h; v != null; ) {
            y += v.getTop();
            ViewParent p = v.getParent();
            v = p instanceof View ? (View) p : null;
        }
        return Math.max(0, sb + Math.round(8 * h.getResources().getDisplayMetrics().density) - y);
    }

    /** 竖屏：下移距离；横屏分栏：在所在半屏垂直居中。按布局位置计算（不含动画位移），测量与布局一致。 */
    private int topOffset(View h, int content) {
        if (h.getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT) return offset(h);
        int y = 0;
        View v = h;
        while (v != null) {
            y += v.getTop();
            ViewParent p = v.getParent();
            v = p instanceof View ? (View) p : null;
        }
        int screenH = h.getResources().getDisplayMetrics().heightPixels;
        return Math.max(0, (screenH - content) / 2 - y - h.getPaddingTop());
    }

    private int offset(View h) {
        return Math.round(offsetDp * h.getResources().getDisplayMetrics().density);
    }

    private static boolean portrait(View h) {
        return h.getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
    }

    private void refreshAll() {
        List<View> hs;
        synchronized (headers) {
            hs = new ArrayList<>(headers.keySet());
        }
        for (View h : hs) {
            try {
                    applyStyle(h);
                    h.requestLayout();
            } catch (Throwable t) {
                Log.w(TAG, "nc header refresh failed", t);
            }
        }
    }

    private void load() {
        on = !"0".equals(Conf.get("persist.land.nc_bigclock", "1").trim());
        try {
            float v = Float.parseFloat(Conf.get("persist.land.nc_clock_scale", "2").trim());
            scale = Float.isNaN(v) ? 2f : Math.max(1f, Math.min(3f, v));
        } catch (Throwable t) {
            scale = 2f;
        }
        try {
            float v = Float.parseFloat(Conf.get("persist.land.nc_clock_offset", "42").trim());
            offsetDp = Float.isNaN(v) ? 42f : Math.max(0f, Math.min(200f, v));
        } catch (Throwable t) {
            offsetDp = 42f;
        }
        landSplit = !"0".equals(Conf.get("persist.land.nc_land_split", "1").trim());
        dateOneLine = !"0".equals(Conf.get("persist.land.nc_date_oneline", "1").trim());
    }
}
