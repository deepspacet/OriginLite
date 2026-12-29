package io.github.luze0y.fucsuperx; // Origin Lite modified this FucSuperX file on 2026-12-23. GPL-3.0. See THIRD_PARTY_NOTICES.md.

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.lang.reflect.Method;

/**
 * FucSuperX 模块界面，按 OriginOS 7 设置二级页（如 WLAN）的实测尺寸复刻（纯代码，无 AndroidX）。
 * 顶栏：状态栏 + 64dp，38dp 圆形返回键，标题 x=68dp；顶栏使用与 VToolbar 相同的系统玻璃材质
 * （setMaterial + setMaterialCustomized + setMaterialGradientAdd 底部渐隐），失败时回退为渐变底色。
 * 卡片：左右 20dp、圆角 14dp、行内边距 14dp、单行 52dp / 双行 68dp，按压高亮带过渡动画。
 */
public class SettingsActivity extends Activity {
    private static final String TAG = "FucSuperX";
    private static final PathInterpolator EASE_DOWN = new PathInterpolator(0.25f, 0.1f, 0.25f, 1f);
    private static final PathInterpolator EASE_UP = new PathInterpolator(0.33f, 0f, 0.67f, 1f);
    private static final PathInterpolator EASE_SWITCH = new PathInterpolator(0.2f, 0f, 0.1f, 1f);

    private boolean dark;
    private TextView saveStatus;
    private static final String WRITE_FAIL="配置保存失败";
    private int cBg, cCard, cTitle, cSummary, cHeading, cDivider, cAccent, cDanger, cTrackOff, cRingOff, cPress, cChevron, cCircle, cIcon;

    private final android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable prefsBoundCb = () -> mainHandler.post(this::onPrefsBound);
    private final Runnable buildOnceTask = this::buildOnce;

    private FrameLayout frame;
    private LinearLayout root;
    private ScrollView scroll;
    private FrameLayout bar;
    private View backBtn;
    private void palette() {
        dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        if (dark) {
            cBg = 0xFF000000; cCard = 0xFF1C1C1E; cTitle = 0xF2FFFFFF; cSummary = 0x80FFFFFF;
            cHeading = 0x80FFFFFF; cDivider = 0x1AFFFFFF; cAccent = 0xFF4A86FF; cDanger = 0xFFFF6961;
            cTrackOff = 0x29FFFFFF; cRingOff = 0x4DFFFFFF; cPress = 0x1AFFFFFF; cChevron = 0x59FFFFFF;
            cCircle = 0xFF2C2C2E; cIcon = 0xF2FFFFFF;
        } else {
            cBg = 0xFFF3F3F5; cCard = 0xFFFFFFFF; cTitle = 0xFF000000; cSummary = 0x80000000;
            cHeading = 0x80000000; cDivider = 0x14000000; cAccent = 0xFF2A70F6; cDanger = 0xFFE53935;
            cTrackOff = 0x14000000; cRingOff = 0x33000000; cPress = 0x0F000000; cChevron = 0x4D000000;
            cCircle = 0xFFF8F8FA; cIcon = 0xFF000000;
        }
    }

    private void applyThemeChrome() {
        palette();
        Window w = getWindow();
        if (w == null) return;
        w.getDecorView().setBackgroundColor(cBg);
        WindowInsetsController ic = w.getInsetsController();
        if (ic != null) {
            int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            ic.setSystemBarsAppearance(dark ? 0 : light, light);
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        super.onCreate(b);
        Window w = getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        w.setDecorFitsSystemWindows(false);
        w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        applyThemeChrome();

        // 等 LSPosed 服务绑定后再构建（读到远程偏好里的值）；800ms 内未绑定则显示激活指引，绑定后自动重建
        Prop.addListener(prefsBoundCb);
        mainHandler.postDelayed(buildOnceTask, 800);
    }
    private boolean built, builtRemote;

    /** 800ms 内没等到 LSPosed 服务时先显示激活指引；之后服务绑定（如框架启动较慢）再按真实设置重建一次。 */
    private void onPrefsBound() {
        if (isFinishing() || isDestroyed()) return;

        if (!built) {
            mainHandler.removeCallbacks(buildOnceTask);
            buildOnce();
            return;
        }
        if (builtRemote == Prop.remote()) return;
        builtRemote = Prop.remote();
        Log.i(TAG, "module UI rebuilt with remote prefs");
        rebuild();
    }

    private void buildOnce() {
        if (built || isFinishing() || isDestroyed()) return;
        built = true;
        builtRemote = Prop.remote();

        Log.i(TAG, "module UI mode=" + (Prop.remote() ? "remote-prefs" : "inactive"));
        build();
    }
    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyThemeChrome();

        if (built && !isFinishing() && !isDestroyed()) rebuild();
    }

    private void rebuild() {
        int y = scroll == null ? 0 : scroll.getScrollY();
        build();
        if (scroll != null) {
            ScrollView target = scroll;
            target.post(() -> target.scrollTo(0, y));
        }
    }

    boolean setSetting(String key, String value) {
        boolean ok = Prop.set(key, value);
        saveStatus.setText(ok ? "已保存" : "保存失败");
        return ok;
    }

    boolean flag(String key, String def) {
        return !"0".equals(Prop.get(key, def).trim());
    }

    @Override
    protected void onDestroy() {
        Prop.removeListener(prefsBoundCb);
        mainHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void build() {
        frame = new FrameLayout(this);
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(root);
        frame.addView(scroll, new FrameLayout.LayoutParams(-1, -1));

        buildBar();
        FrameLayout barRef = bar;
        LinearLayout rootRef = root;
        frame.setOnApplyWindowInsetsListener((v, in) -> {
            android.graphics.Insets s = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) barRef.getLayoutParams();
            lp.height = s.top + dp(64);
            barRef.setLayoutParams(lp);
            barRef.setPadding(0, s.top, 0, 0);
            rootRef.setPadding(0, s.top + dp(64) + dp(8), 0, s.bottom + dp(28));
            return WindowInsets.CONSUMED;
        });
        setContentView(frame);

        heading("通知中心", false);
        Card c = card();
        c.toggle("大号居中时钟", null, "persist.land.nc_bigclock", "1");
        c.toggle("使用桌面壁纸", null, NcBackgroundImage.MODE, "1");
        c.toggle("横屏分栏", null, "persist.land.nc_land_split", "1");
        heading("控制中心", true);
        card().toggle("控制中心使用桌面壁纸", null, NcBackgroundImage.SYNC_CONTROL_CENTER, "1");
        heading("背景设置", true);
        card().slider("背景遮罩强度", "同时调节通知中心和控制中心的背景亮度", "persist.land.nc_background_mask", "20", 0, 35, 5, false, 0, "%");
        heading("状态栏", true);
        c = card();
        c.toggle("双卡信号堆叠", null, SbSignalStack.PROP_ON, "1");
        c.toggle("隐藏网络制式", "双卡信号堆叠开启时生效", SbSignalStack.PROP_HIDE_TYPE, "1");
        heading("安全与维护", true);
        c = card();
        c.row("框架连接状态", Prop.remote() ? "已连接" : "未连接", null, null);
        saveStatus = valueText();
        saveStatus.setText(Prop.remote() ? "已读取" : "不可用");
        c.row("配置保存状态", null, saveStatus, null);
        c.link("运行诊断", null, () -> toast("Android " + android.os.Build.VERSION.RELEASE +
                (Prop.remote() ? " · 已连接远程偏好 · Hook 状态请查看 LSPosed 日志" : " · 未连接 LSPosed")));
        c.dangerLink("恢复默认设置", null, () -> new android.app.AlertDialog.Builder(this)
                .setMessage("恢复六个开关和背景遮罩的默认值？").setNegativeButton("取消", null)
                .setPositiveButton("恢复", (dialog, which) -> {
                    if (Prop.edit(e -> {
                        for (String key : new String[]{"nc_bigclock","nc_land_split","nc_background_mode",
                                "nc_background_sync_cc","sb_signal_stack","sb_signal_stack_hide_type",
                                "nc_background_mask"}) e.putString(key, key.endsWith("_mask") ? "20" : "1");
                    })) rebuild(); else toast(WRITE_FAIL);
                }).show());
        heading("关于", true);
        c = card();
        c.row("版本信息", "Origin Lite 2.0.1 (201)", null, null);
        c.link("原项目来源", "LuZe0y/FucSuperX", () -> openUrl("https://github.com/LuZe0y/FucSuperX"));
        c.link("开源许可", "GNU GPL v3", () -> openUrl("https://github.com/LuZe0y/FucSuperX/blob/ecb1fa24ce142a2ea9c6f186474ac1441b6f1651/LICENSE"));
    }
    private void openUrl(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))); }
        catch (RuntimeException e) { toast(url); }
    }
    private void buildBar() {
        bar = new FrameLayout(this);
        frame.addView(bar, new FrameLayout.LayoutParams(-1, dp(88), Gravity.TOP));

        // 返回键：38dp 圆形，左 20dp，垂直居中
        backBtn = new View(this) {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override
            protected void onDraw(Canvas c) {
                p.setColor(cIcon);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp(2f));
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeJoin(Paint.Join.ROUND);
                float cx = getWidth() / 2f - dp(1.5f), cy = getHeight() / 2f, s = dp(5.5f);
                c.drawLine(cx + s * 0.55f, cy - s, cx - s * 0.45f, cy, p);
                c.drawLine(cx - s * 0.45f, cy, cx + s * 0.55f, cy + s, p);
            }
        };
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(cCircle);
        backBtn.setBackground(circle);
        backBtn.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        backBtn.setElevation(dp(dark ? 0 : 3));
        backBtn.setOutlineAmbientShadowColor(0x40000000);
        backBtn.setOutlineSpotShadowColor(0x33000000);
        backBtn.setContentDescription(("返回"));
        pressScale(backBtn);
        backBtn.setOnClickListener(v -> finish());
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(dp(38), dp(38), Gravity.START | Gravity.CENTER_VERTICAL);
        bl.leftMargin = dp(20);
        bar.addView(backBtn, bl);

        String barTitle = "Origin Lite";
        TextView title = text(barTitle, 18, cTitle, true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.CENTER_VERTICAL);
        tl.leftMargin = dp(68);
        tl.rightMargin = dp(20);
        tl.topMargin = dp(2); // 与系统 OriginUI 顶栏标题基线对齐
        bar.addView(title, tl);

        final FrameLayout barView = bar;
        final View btn = backBtn;
        barView.post(() -> {
            if (barView == bar && !isFinishing() && !isDestroyed()) applyBarMaterial(barView);
        });
        btn.post(() -> {
            if (btn != backBtn || isFinishing() || isDestroyed()) return;
            if (applyButtonGlass(btn)) {
                btn.setBackground(null); // 玻璃成功：去掉实色底（与 OriginUI 一致）
                btn.setOutlineProvider(new ViewOutlineProvider() {
                    @Override
                    public void getOutline(View v, Outline o) {
                        o.setOval(0, 0, v.getWidth(), v.getHeight());
                    }
                });
            }
        });
    }

    /**
     * 复刻 OriginUI 顶栏圆形按钮（VToolbarMenuGroupView）的玻璃参数（设置 WLAN 页实测）：
     * setMaterial(409 浅 / 411 深, 1) → 圆角 = 半径 → alpha 1 → FPS 60 → 内描边高光 (-1, 0.6, 0, 1, 1, 3, 0.64)。
     */
    private boolean applyButtonGlass(View v) {
        Class<?> f = float.class, i = int.class;
        try {
            Object r = View.class.getMethod("setMaterial", i, i).invoke(v, dark ? 411 : 409, 1);
            if (!Boolean.TRUE.equals(r)) {
                Log.w(TAG, "button glass: setMaterial returned " + r);
                return false;
            }
        } catch (Throwable t) {
            Log.w(TAG, "button glass unavailable: " + t);
            return false;
        }
        float rad = dp(19);
        tryCall(v, "setMaterialCornerRadius", new Class<?>[]{f, f, f, f}, rad, rad, rad, rad);
        tryCall(v, "setMaterialAlpha", new Class<?>[]{f}, 1f);
        tryCall(v, "setMaterialFPS", new Class<?>[]{i, boolean.class}, 60, true);
        tryCall(v, "setGlassEffectInnerStrokeLight", new Class<?>[]{i, f, f, f, f, i, f}, -1, 0.6f, 0f, 1f, 1f, 3, 0.64f);
        Log.i(TAG, "button glass on (" + (dark ? 411 : 409) + ")");
        return true;
    }

    private static void tryCall(View v, String name, Class<?>[] types, Object... args) {
        try {
            View.class.getMethod(name, types).invoke(v, args);
        } catch (Throwable t) {
            Log.w(TAG, name + ": " + t);
        }
    }

    /** 复刻 VToolbar（AIOS）：setMaterial(0,1) → setMaterialCustomized → setMaterialGradientAdd（底部渐隐）。 */
    private void applyBarMaterial(View barView) {
        boolean ok = false;
        try {
            Method sm = View.class.getMethod("setMaterial", int.class, int.class);
            Object r = sm.invoke(barView, 0, 1);
            ok = !(r instanceof Boolean) || (Boolean) r;
            if (ok) ok = customize(barView);
            if (!ok) { // 回退：普通预设材质 type 2（浅 202 / 深 252）
                r = sm.invoke(barView, dark ? 252 : 202, 1);
                ok = !(r instanceof Boolean) || (Boolean) r;
            }
            if (ok) {
                Bundle g = new Bundle();
                String[] k = {"X0", "X1", "AlphaX0", "AlphaX1", "X2", "X3", "AlphaX2", "AlphaX3",
                        "Y0", "Y1", "AlphaY0", "AlphaY1", "Y2", "Y3", "AlphaY2", "AlphaY3"};
                float[] v = {0, 0, 0, 0, 0, 0, 0, 0, 0.74f, 0.9f, 1.0f, 0.6f, 0.9f, 1.0f, 0.6f, 0.02f};
                for (int i = 0; i < k.length; i++) g.putFloat("gradientAdd" + k[i], v[i]);
                try {
                    View.class.getMethod("setMaterialGradientAdd", Bundle.class).invoke(barView, g);
                } catch (Throwable t) {
                    Log.w(TAG, "bar gradient: " + t);
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "bar material unavailable: " + t);
            ok = false;
        }
        Log.i(TAG, "bar material " + (ok ? "on" : "fallback"));
        if (!ok) {
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{withAlpha(cBg, 0xF5), withAlpha(cBg, 0xE6), withAlpha(cBg, 0x00)});
            barView.setBackground(g);
        }
    }

    private static boolean customize(View v) {
        Class<?> f = float.class, i = int.class;
        try { // spaceFeatureVersion > 2
            Method m = View.class.getMethod("setMaterialCustomized", f, f, i, f, i, i, f, i, i, f, i, f, i);
            m.invoke(v, 0.05f, 0.4f, 0, 0f, 0, 0, 0f, 0, 0, 0f, 0, 1.0f, 0);
            return true;
        } catch (NoSuchMethodException ignored) {
        } catch (Throwable t) {
            Log.w(TAG, "customized13: " + t);
            return false;
        }
        try {
            Method m = View.class.getMethod("setMaterialCustomized", f, f, i, f, i, i, f, i, f, i);
            m.invoke(v, 0.05f, 0.4f, 0, 0f, 0, 0, 0f, 0, 1.0f, 0);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "customized10: " + t);
            return false;
        }
    }

    // ---------------- 组件 ----------------

    private void heading(String s, boolean gapAbove) {
        heading(root, s, gapAbove);
    }

    void heading(LinearLayout parent, String s, boolean gapAbove) {
        TextView t = text(s, 13.5f, cHeading, 500);
        t.setAccessibilityHeading(true);
        t.setPadding(dp(24), gapAbove ? dp(22) : dp(4), dp(24), dp(8));
        parent.addView(t);
    }

    private Card card() {
        return card(root);
    }

    Card card(LinearLayout parent) {
        Card c = new Card(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.leftMargin = lp.rightMargin = dp(20);
        parent.addView(c, lp);
        return c;
    }

    PressRow createPressRow() {
        return new PressRow(this);
    }

    Switch createSwitch() {
        return new Switch(this);
    }

    /** 行：按下 200ms 淡入高亮、松开 350ms 淡出（OriginUI vclickdrawable 节奏）。 */
    final class PressRow extends LinearLayout {
        private float a;
        private ValueAnimator an;
        private final Paint p = new Paint();

        PressRow(Context c) {
            super(c);
            setWillNotDraw(false);
        }

        @Override
        public void setPressed(boolean pressed) {
            boolean was = isPressed();
            super.setPressed(pressed);
            if (was == pressed || !isClickable()) return;
            if (an != null) an.cancel();
            an = ValueAnimator.ofFloat(a, pressed ? 1f : 0f).setDuration(pressed ? 200 : 350);
            an.setInterpolator(pressed ? EASE_DOWN : EASE_UP);
            an.addUpdateListener(x -> {
                a = (float) x.getAnimatedValue();
                invalidate();
            });
            an.start();
        }

        @Override
        protected void onDetachedFromWindow() {
            if (an != null) {
                an.cancel();
                an = null;
            }
            super.onDetachedFromWindow();
        }

        @Override
        public void draw(Canvas c) {
            super.draw(c);
            if (a <= 0f) return;
            p.setColor(cPress);
            p.setAlpha(Math.round(Color.alpha(cPress) * a));
            c.drawRect(0, 0, getWidth(), getHeight(), p);
        }
    }

    final class Card extends LinearLayout {
        private boolean leadingDivider;

        Card(Context ctx) {
            super(ctx);
            setOrientation(VERTICAL);
            GradientDrawable g = new GradientDrawable();
            g.setColor(cCard);
            g.setCornerRadius(dp(14));
            setBackground(g);
            setOutlineProvider(ViewOutlineProvider.BACKGROUND);
            setClipToOutline(true);
        }

        Card group() {
            Card group = new Card(getContext());
            group.setBackground(null);
            group.setClipToOutline(false);
            int count = getChildCount();
            group.leadingDivider = count > 0 && !(getChildAt(count - 1) instanceof TextView);
            addView(group, new LayoutParams(-1, -2));
            return group;
        }

        private void divider() {
            int count = getChildCount();
            if (count == 0) {
                if (!leadingDivider) return;
            } else if (getChildAt(count - 1) instanceof TextView) {
                return;
            }
            View d = new View(getContext());
            d.setBackgroundColor(cDivider);
            LayoutParams lp = new LayoutParams(-1, Math.max(1, dp(0.5f)));
            lp.leftMargin = lp.rightMargin = dp(14);
            addView(d, lp);
        }

        /** 卡片内分组小标题：自动处理上方分隔线，且不在标题与首项间重复画线。 */
        void subhead(String title) {
            divider();
            TextView t = text(title, 13, cAccent, true);
            t.setAccessibilityHeading(true);
            t.setPadding(dp(14), dp(12), dp(14), dp(2));
            addView(t, new LayoutParams(-1, -2));
        }

        /** 无按压态的块：标题（+ 摘要）+ 右侧可选控件，下方由调用方追加内容。 */
        LinearLayout block(String title, String summary, View right) {
            divider();
            LinearLayout box = new LinearLayout(getContext());
            box.setOrientation(VERTICAL);
            box.setPadding(dp(14), dp(13), dp(14), dp(13));
            LinearLayout top = new LinearLayout(getContext());
            top.setOrientation(HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout texts = new LinearLayout(getContext());
            texts.setOrientation(VERTICAL);
            TextView tv = text(title, 16, cTitle, false);
            tv.setLineSpacing(dp(2), 1f);
            texts.addView(tv);
            if (summary != null) {
                TextView s = text(summary, 13, cSummary, false);
                s.setLineSpacing(dp(2), 1f);
                s.setPadding(0, dp(3), 0, 0);
                texts.addView(s);
            }
            top.addView(texts, new LayoutParams(0, -2, 1f));
            if (right != null) {
                LayoutParams rl = new LayoutParams(-2, -2);
                rl.leftMargin = dp(12);
                top.addView(right, rl);
            }
            box.addView(top, new LayoutParams(-1, -2));
            addView(box, new LayoutParams(-1, -2));
            return box;
        }

        TextView row(String title, String summary, View widget, View.OnClickListener click) {
            return row(text(title, 16, cTitle, false), summary, widget, click);
        }

        private TextView row(TextView title, String summary, View widget, View.OnClickListener click) {
            divider();
            PressRow r = new PressRow(getContext());
            r.setOrientation(HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setMinimumHeight(dp(summary == null ? 52 : 68));
            r.setPadding(dp(14), dp(12), dp(14), dp(12));
            LinearLayout texts = new LinearLayout(getContext());
            texts.setOrientation(VERTICAL);
            title.setLineSpacing(dp(2), 1f);
            texts.addView(title);
            TextView summaryView = null;
            if (summary != null) {
                summaryView = text(summary, 13, cSummary, false);
                summaryView.setLineSpacing(dp(2), 1f);
                summaryView.setPadding(0, dp(3), 0, 0);
                texts.addView(summaryView);
            }
            r.addView(texts, new LayoutParams(0, -2, 1f));
            if (widget != null) {
                LayoutParams wl = new LayoutParams(-2, -2);
                wl.leftMargin = dp(12);
                r.addView(widget, wl);
            }
            if (click != null) {
                r.setOnClickListener(click);
            } else {
                r.setClickable(false);
                r.setFocusable(false);
            }
            addView(r, new LayoutParams(-1, -2));
            return summaryView;
        }

        TextView toggle(String title, String summary, String key, String def) {
            return toggle(title, summary, key, def, null);
        }

        TextView toggle(String title, String summary, String key, String def, java.util.function.Consumer<Boolean> onChanged) {
            return toggle(title, summary, () -> flag(key, def), on -> {
                if (!setSetting(key, on ? "1" : "0")) return false;
                if (onChanged != null) onChanged.accept(on);
                return true;
            });
        }

        /** 开关行：读写由调用方提供（如模块界面本地设置），写入失败时开关弹回。 */
        TextView toggle(String title, String summary, java.util.function.BooleanSupplier get,
                        java.util.function.Predicate<Boolean> set) {
            Switch sw = new Switch(getContext());
            sw.setChecked(get.getAsBoolean(), false);
            return row(title, summary, sw, v -> {
                boolean on = !sw.checked;
                sw.setChecked(on, true); // 先动画，写入失败再弹回
                if (!set.test(on)) {
                    sw.setChecked(!on, true);
                    toast((WRITE_FAIL));
                }
            });
        }

        void slider(String title, String summary, String key, String def, float min, float max, float step,
                    boolean allowDefault, int decimals) {
            slider(title, summary, key, def, min, max, step, allowDefault, decimals, null, null);
        }

        void slider(String title, String summary, String key, String def, float min, float max, float step,
                    boolean allowDefault, int decimals, String unit) {
            slider(title, summary, key, def, min, max, step, allowDefault, decimals, unit, null);
        }

        void slider(String title, String summary, String key, String def, float min, float max, float step,
                    boolean allowDefault, int decimals, String unit,
                    java.util.function.Function<Float, String> dynamicSummary) {
            TextView val = text("", 13.5f, cSummary, 500);
            val.setGravity(Gravity.CENTER);
            val.setSingleLine(true);
            val.setMinWidth(dp(48));
            val.setPadding(dp(10), dp(4), dp(10), dp(4));
            val.setContentDescription(("点按恢复默认值"));
            GradientDrawable valBg = new GradientDrawable();
            valBg.setCornerRadius(dp(8));
            val.setBackground(valBg);
            LinearLayout box = block(title, dynamicSummary != null ? "" : summary, val);
            box.setPadding(dp(14), dp(13), dp(14), dp(9));
            TextView summaryView = null;
            if (dynamicSummary != null) {
                LinearLayout top = (LinearLayout) box.getChildAt(0);
                LinearLayout texts = (LinearLayout) top.getChildAt(0);
                if (texts.getChildCount() > 1 && texts.getChildAt(1) instanceof TextView) {
                    summaryView = (TextView) texts.getChildAt(1);
                }
            }
            final TextView dynSummaryView = summaryView;
            Slider s = new Slider(getContext());
            final int n = Math.max(1, Math.round((max - min) / step)), off = allowDefault ? 1 : 0;
            s.max = n + off;
            java.util.function.IntFunction<String> raw = idx -> {
                if (allowDefault && idx == 0) return "-1";
                float v = min + (idx - off) * step;
                return decimals == 0 ? String.valueOf(Math.round(v))
                        : String.format(java.util.Locale.US, "%." + decimals + "f", v);
            };
            java.util.function.ToIntFunction<String> toIdx = str -> {
                float v;
                try {
                    v = Float.parseFloat(str.trim());
                    if (!Float.isFinite(v)) v = Float.parseFloat(def);
                } catch (Throwable t) {
                    v = Float.parseFloat(def);
                }
                if (allowDefault && v < 0) return 0;
                if (!allowDefault && min >= 0f && v < 0f) v = Float.parseFloat(def);
                return off + Math.max(0, Math.min(n, Math.round((v - min) / step)));
            };
            final int defIdx = toIdx.applyAsInt(def);
            final String defaultLabel = ("默认");
            final String suffix = unit == null ? "" : unit;
            java.util.function.IntFunction<String> label = idx -> allowDefault && idx == 0
                    ? defaultLabel : raw.apply(idx) + suffix;
            java.util.function.IntConsumer paintVal = idx -> {
                val.setText(label.apply(idx));
                boolean modified = idx != defIdx;
                val.setTextColor(modified ? cAccent : cSummary);
                valBg.setColor(modified ? withAlpha(cAccent, dark ? 0x2E : 0x1A) : cTrackOff);
                if (dynSummaryView != null) {
                    float cur = allowDefault && idx == 0 ? -1f : min + (idx - off) * step;
                    String text = dynamicSummary.apply(cur);
                    if (text == null || text.isEmpty()) {
                        dynSummaryView.setVisibility(View.GONE);
                    } else {
                        dynSummaryView.setVisibility(View.VISIBLE);
                        dynSummaryView.setText(text);
                    }
                }
            };
            final String[] last = {null};
            final long[] lastAt = {0};
            s.setIndex(toIdx.applyAsInt(Prop.get(key, def)));
            last[0] = raw.apply(s.index);
            paintVal.accept(s.index);
            s.onChange = (idx, fin) -> {
                paintVal.accept(idx);
                String v = raw.apply(idx);
                long now = android.os.SystemClock.uptimeMillis();
                if (v.equals(last[0]) || (!fin && (!Prop.remote() || now - lastAt[0] < 100))) return;
                lastAt[0] = now;
                if (setSetting(key, v)) {
                    last[0] = v;
                } else if (fin) {
                    toast((WRITE_FAIL));
                }
            };
            val.setOnClickListener(v -> {
                if (s.index == defIdx) return;
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                s.setIndex(defIdx);
                s.onChange.accept(s.index, true);
            });
            LayoutParams lp = new LayoutParams(-1, -2);
            lp.topMargin = dp(6);
            box.addView(s, lp);
        }
        void link(String title, String summary, Runnable go) {
            row(title, summary, withChevron(null), v -> go.run());
        }

        /** 跳转行并返回摘要 TextView，便于联动刷新摘要。 */
        TextView linkSummary(String title, String summary, Runnable go) {
            return row(title, summary, withChevron(null), v -> go.run());
        }

        void dangerLink(String title, String summary, Runnable go) {
            row(text(title, 16, cDanger, false), summary, withChevron(null), v -> go.run());
        }
    }
    TextView valueText() {
        TextView t = text("", 14.5f, cSummary, false);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setMaxWidth(dp(148));
        t.setGravity(Gravity.END);
        return t;
    }

    View withChevron(View value) {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        if (value != null) l.addView(value);
        View chev = new View(this) {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override
            protected void onDraw(Canvas c) {
                p.setColor(cChevron);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp(1.5f));
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeJoin(Paint.Join.ROUND);
                float w = getWidth(), h = getHeight(), s = dp(3.5f);
                float cx = w / 2f + s / 2f, cy = h / 2f;
                c.drawLine(cx - s, cy - s * 1.8f, cx, cy, p);
                c.drawLine(cx, cy, cx - s, cy + s * 1.8f, p);
            }
        };
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(10), dp(24));
        lp.leftMargin = dp(6);
        l.addView(chev, lp);
        return l;
    }

    private void pressScale(View v) {
        v.setOnTouchListener((x, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                x.animate().scaleX(0.9f).scaleY(0.9f).setDuration(200).setInterpolator(EASE_DOWN).start();
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                x.animate().scaleX(1f).scaleY(1f).setDuration(350).setInterpolator(EASE_UP).start();
            }
            return false;
        });
    }

    /** OS7 开关：细轨道 + 白色圆钮（开：强调色描边环 / 关：灰色描边环），带过渡动画。 */
    final class Switch extends View {
        boolean checked;
        float pos;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private ValueAnimator anim;

        Switch(Context c) {
            super(c);
            setClickable(false);
            setFocusable(false);
            setLayerType(LAYER_TYPE_SOFTWARE, null); // 圆钮阴影
        }

        void setChecked(boolean on, boolean animate) {
            checked = on;
            if (anim != null) anim.cancel();
            if (!animate) {
                pos = on ? 1 : 0;
                invalidate();
                return;
            }
            anim = ValueAnimator.ofFloat(pos, on ? 1 : 0).setDuration(300);
            anim.setInterpolator(EASE_SWITCH);
            anim.addUpdateListener(a -> {
                pos = (float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        }

        @Override
        protected void onDetachedFromWindow() {
            if (anim != null) {
                anim.cancel();
                anim = null;
            }
            super.onDetachedFromWindow();
        }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension(dp(46), dp(30));
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            return false;
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float knob = dp(24), th = dp(16), pad = dp(2);
            float cy = h / 2f;
            // 轨道
            r.set(pad + dp(2), cy - th / 2f, w - pad - dp(2), cy + th / 2f);
            p.setStyle(Paint.Style.FILL);
            p.setColor(blend(cTrackOff, withAlpha(cAccent, 0x4D), pos));
            c.drawRoundRect(r, th / 2f, th / 2f, p);
            // 圆钮
            float x = pad + knob / 2f + (w - pad * 2 - knob) * pos;
            p.setColor(0xFFFFFFFF);
            p.setShadowLayer(dp(2f), 0, dp(0.5f), 0x33000000);
            c.drawCircle(x, cy, knob / 2f, p);
            p.clearShadowLayer();
            p.setStyle(Paint.Style.STROKE);
            float ring = dp(2.5f);
            p.setStrokeWidth(ring);
            p.setColor(blend(cRingOff, cAccent, pos));
            c.drawCircle(x, cy, knob / 2f - ring / 2f, p);
        }
    }

    private final class Slider extends View {
        int max = 100, index;
        java.util.function.BiConsumer<Integer, Boolean> onChange;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final int slop;
        private float downX, downY;
        private boolean dragging;

        Slider(Context c) {
            super(c);
            slop = android.view.ViewConfiguration.get(c).getScaledTouchSlop();
            setLayerType(LAYER_TYPE_SOFTWARE, null); // 圆钮阴影
        }

        void setIndex(int i) {
            index = Math.max(0, Math.min(max, i));
            invalidate();
        }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension(MeasureSpec.getSize(w), dp(36));
        }

        private float left() {
            return dp(12);
        }

        private float right() {
            return getWidth() - dp(12);
        }

        @Override
        protected void onDraw(Canvas c) {
            float h = getHeight(), cy = h / 2f, th = dp(6), l = left(), rt = right();
            float x = l + (rt - l) * (max == 0 ? 0 : index / (float) max);
            p.setStyle(Paint.Style.FILL);
            r.set(l, cy - th / 2f, rt, cy + th / 2f);
            p.setColor(cTrackOff);
            c.drawRoundRect(r, th / 2f, th / 2f, p);
            r.set(l, cy - th / 2f, Math.max(l + th, x), cy + th / 2f);
            p.setColor(cAccent);
            c.drawRoundRect(r, th / 2f, th / 2f, p);
            float knob = dp(22);
            p.setColor(0xFFFFFFFF);
            p.setShadowLayer(dp(2f), 0, dp(0.5f), 0x33000000);
            c.drawCircle(x, cy, knob / 2f, p);
            p.clearShadowLayer();
            p.setStyle(Paint.Style.STROKE);
            float ring = dp(2.5f);
            p.setStrokeWidth(ring);
            p.setColor(cAccent);
            c.drawCircle(x, cy, knob / 2f - ring / 2f, p);
        }

        private void update(float x, boolean fin) {
            float l = left(), rt = right();
            if (rt <= l) return;
            int i = Math.round(Math.max(0f, Math.min(1f, (x - l) / (rt - l))) * max);
            boolean changed = i != index;
            index = i;
            if (changed) {
                invalidate();
                performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            }
            if ((changed || fin) && onChange != null) onChange.accept(i, fin);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = x;
                    downY = y;
                    dragging = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!dragging) {
                        float dx = Math.abs(x - downX), dy = Math.abs(y - downY);
                        if (dx > slop && dx > dy) {
                            dragging = true;
                            getParent().requestDisallowInterceptTouchEvent(true);
                        } else {
                            return true; // 竖向滑动由 ScrollView 拦截
                        }
                    }
                    update(x, false);
                    return true;
                case MotionEvent.ACTION_UP:
                    if (dragging || Math.abs(x - downX) <= slop) update(x, true);
                    dragging = false;
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    if (dragging && onChange != null) onChange.accept(index, true);
                    dragging = false;
                    return true;
            }
            return false;
        }
    }

    // ---------------- 工具 ----------------

    TextView text(String s, float sp, int color, boolean bold) {
        return text(s, sp, color, bold ? 700 : 400);
    }

    private TextView text(String s, float sp, int color, int weight) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        if (weight != 400) t.setTypeface(Typeface.create(Typeface.DEFAULT, weight, false));
        return t;
    }

    int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    int pressColor() {
        return cPress;
    }
    void toast(String s) {
        if (WRITE_FAIL.equals(s)) s = (WRITE_FAIL);
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private static int indexOf(String[] a, String v) {
        for (int i = 0; i < a.length; i++) if (a[i].equalsIgnoreCase(v)) return i;
        return -1;
    }

    private static int withAlpha(int c, int a) {
        return (c & 0x00FFFFFF) | (a << 24);
    }

    private static int blend(int a, int b, float t) {
        int aa = Color.alpha(a), ar = Color.red(a), ag = Color.green(a), ab = Color.blue(a);
        int ba = Color.alpha(b), br = Color.red(b), bg = Color.green(b), bb = Color.blue(b);
        return Color.argb(Math.round(aa + (ba - aa) * t), Math.round(ar + (br - ar) * t),
                Math.round(ag + (bg - ag) * t), Math.round(ab + (bb - ab) * t));
    }
    static final class Prop {
        private static final String PREFIX = "persist.land.";
        private static volatile android.content.SharedPreferences prefs;
        private static volatile io.github.libxposed.service.XposedService service;
        private static final java.util.Set<Runnable> listeners = new java.util.LinkedHashSet<>();
        private static boolean listening;

        static synchronized void addListener(Runnable cb) {
            if (cb != null) listeners.add(cb);
            if (listening) {
                if (prefs != null && cb != null) cb.run();
                return;
            }
            listening = true;
            io.github.libxposed.service.XposedServiceHelper.registerListener(
                    new io.github.libxposed.service.XposedServiceHelper.OnServiceListener() {
                        @Override
                        public void onServiceBind(io.github.libxposed.service.XposedService s) {
                            service = s;
                            try {
                                prefs = s.getRemotePreferences("config");
                                Log.i(TAG, "remote prefs bound, framework=" + s.getFrameworkName() + " api=" + s.getApiVersion());
                            } catch (Throwable t) {
                                Log.w(TAG, "remote prefs: " + t);
                            }
                            java.util.List<Runnable> copy;
                            synchronized (Prop.class) {
                                copy = new java.util.ArrayList<>(listeners);
                            }
                            for (Runnable r : copy) r.run();
                        }

                        @Override
                        public void onServiceDied(io.github.libxposed.service.XposedService s) {
                            prefs = null;
                            synchronized (Prop.class) {
                                for (Runnable cb : new java.util.ArrayList<>(listeners)) cb.run();
                            }
                            service = null;
                        }
                    });
        }

        static synchronized void removeListener(Runnable cb) {
            if (cb != null) listeners.remove(cb);
        }

        static boolean remote() {
            return prefs != null;
        }

        static io.github.libxposed.service.XposedService service() {
            return service;
        }

        private static boolean edit(java.util.function.Consumer<android.content.SharedPreferences.Editor> fn) {
            android.content.SharedPreferences p = prefs;
            if (p == null) return false;
            try {
                android.content.SharedPreferences.Editor e = p.edit();
                fn.accept(e);
                try {
                    return e.commit();
                } catch (UnsupportedOperationException u) {
                    e.apply();
                    return true;
                }
            } catch (Throwable t) {
                Log.w(TAG, "prefs edit: " + t);
                return false;
            }
        }

        private static String rk(String key) {
            return key.startsWith(PREFIX) ? key.substring(PREFIX.length()) : key;
        }

        static String get(String key, String def) {
            return raw(key, def);
        }
        static String raw(String key, String def) {
            android.content.SharedPreferences p = prefs;
            if (p != null) {
                try {
                    String v = p.getString(rk(key), null);
                    if (v != null && !v.isEmpty()) return v;
                } catch (Throwable ignored) {
                }
            }
            return def;
        }

        static boolean set(String key, String value) {
            return edit(e -> e.putString(rk(key), value));
        }
    }
}
