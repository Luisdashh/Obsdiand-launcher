package com.obsidian.launcher;

import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.*;
import android.view.*;
import java.util.*;

public class MainActivity extends Activity {
    private ObsidianView ui;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        applyImmersiveMode();
        ui = new ObsidianView(this);
        setContentView(ui);
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyImmersiveMode();
        if (ui != null) {
            ui.reload();
            ui.startTicker();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (ui != null) {
            ui.stopTicker();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (ui != null) {
            ui.stopTicker();
        }
    }

    private void applyImmersiveMode() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        );
    }

    @Override
    public boolean onKeyDown(int key, KeyEvent e) {
        if (ui != null) {
            if (key == KeyEvent.KEYCODE_DPAD_DOWN || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
                ui.move(1);
                return true;
            }
            if (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_LEFT) {
                ui.move(-1);
                return true;
            }
            if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_BUTTON_A) {
                ui.openSelected();
                return true;
            }
            if (key == KeyEvent.KEYCODE_MENU) {
                ui.reload();
                return true;
            }
            if (key == KeyEvent.KEYCODE_BACK) {
                if (ui.isShowingAllApps()) {
                    ui.showUserApps();
                }
                return true;
            }
        }
        return super.onKeyDown(key, e);
    }

    static class AppEntry {
        String label;
        String pkg;
        Drawable icon;
        AppEntry(String l, String p, Drawable i) {
            label = l;
            pkg = p;
            icon = i;
        }
    }

    class ObsidianView extends View {
        private static final String ACTION_MORE_APPS = "__obsidian_more_apps__";
        private static final String ACTION_BACK = "__obsidian_back__";

        // Segmentos 7-seg: [a=top, b=top-right, c=bot-right, d=bottom, e=bot-left, f=top-left, g=middle]
        private final boolean[][] SEGMENTS = {
                {true, true, true, true, true, true, false},     // 0
                {false, true, true, false, false, false, false}, // 1
                {true, true, false, true, true, false, true},    // 2
                {true, true, true, true, false, false, true},    // 3
                {false, true, true, false, false, true, true},   // 4
                {true, false, true, true, false, true, true},    // 5
                {true, false, true, true, true, true, true},     // 6
                {true, true, true, false, false, false, false},  // 7
                {true, true, true, true, true, true, true},      // 8
                {true, true, true, true, false, true, true}      // 9
        };

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        ArrayList<AppEntry> userApps = new ArrayList<>();
        ArrayList<AppEntry> allApps = new ArrayList<>();
        ArrayList<AppEntry> apps = new ArrayList<>();
        boolean showingAllApps = false;
        int selected = 0;
        int savedUserSelected = 0;

        float scrollOffset = 0f;
        long lastFrameTime = 0;
        boolean wifiOn = false, ethOn = false, btOn = false;
        long lastStatusCheck = 0;

        Handler h = new Handler(Looper.getMainLooper());
        float density;
        float touchY;
        ColorMatrixColorFilter monoFilter;
        Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);
        Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        Typeface light = Typeface.create("sans-serif-light", Typeface.NORMAL);

        Runnable ticker = new Runnable() {
            @Override
            public void run() {
                invalidate();
                h.postDelayed(this, 500);
            }
        };

        ObsidianView(Context c) {
            super(c);
            density = getResources().getDisplayMetrics().density;
            setFocusable(true);
            setFocusableInTouchMode(true);
            ColorMatrix cm = new ColorMatrix();
            cm.setSaturation(0f);
            monoFilter = new ColorMatrixColorFilter(cm);
            loadApps();
            updateStatus();
        }

        boolean isShowingAllApps() {
            return showingAllApps;
        }

        void startTicker() {
            h.removeCallbacks(ticker);
            h.post(ticker);
        }

        void stopTicker() {
            h.removeCallbacks(ticker);
        }

        float d(float x) {
            return x * density;
        }

        void loadApps() {
            PackageManager pm = getPackageManager();
            LinkedHashMap<String, AppEntry> mapAll = new LinkedHashMap<>();
            LinkedHashMap<String, AppEntry> mapUser = new LinkedHashMap<>();

            String[] categories = {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER};
            for (String cat : categories) {
                Intent it = new Intent(Intent.ACTION_MAIN, null);
                it.addCategory(cat);
                List<ResolveInfo> list = pm.queryIntentActivities(it, 0);
                for (ResolveInfo r : list) {
                    String pkg = r.activityInfo.packageName;
                    if (pkg.equals(getPackageName()) || mapAll.containsKey(pkg)) continue;
                    try {
                        String label = r.loadLabel(pm).toString();
                        Drawable icon = r.loadIcon(pm);
                        AppEntry entry = new AppEntry(label, pkg, icon);
                        mapAll.put(pkg, entry);

                        int flags = r.activityInfo.applicationInfo.flags;
                        boolean isSystemApp = (flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                        if (!isSystemApp) {
                            mapUser.put(pkg, entry);
                        }
                    } catch (Exception ignored) {}
                }
            }

            userApps.clear();
            userApps.addAll(mapUser.values());
            Collections.sort(userApps, (a, b) -> a.label.compareToIgnoreCase(b.label));
            Drawable moreIcon = getDrawable(android.R.drawable.ic_input_add);
            userApps.add(new AppEntry("Más apps...", ACTION_MORE_APPS, moreIcon));

            allApps.clear();
            Drawable backIcon = getDrawable(android.R.drawable.ic_menu_revert);
            allApps.add(new AppEntry("← Volver", ACTION_BACK, backIcon));
            ArrayList<AppEntry> sortedAll = new ArrayList<>(mapAll.values());
            Collections.sort(sortedAll, (a, b) -> a.label.compareToIgnoreCase(b.label));
            allApps.addAll(sortedAll);

            apps = showingAllApps ? allApps : userApps;
            if (apps.isEmpty()) {
                apps.add(new AppEntry("Ajustes", "com.android.settings", getApplicationIconSafe()));
            }
            selected = Math.max(0, Math.min(selected, apps.size() - 1));
            invalidate();
        }

        void showAllApps() {
            if (showingAllApps) return;
            savedUserSelected = selected;
            showingAllApps = true;
            apps = allApps;
            selected = apps.size() > 1 ? 1 : 0;
            scrollOffset = 1.2f;
            lastFrameTime = SystemClock.uptimeMillis();
            postInvalidateOnAnimation();
        }

        void showUserApps() {
            if (!showingAllApps) return;
            showingAllApps = false;
            apps = userApps;
            selected = Math.max(0, Math.min(savedUserSelected, apps.size() - 1));
            scrollOffset = -1.2f;
            lastFrameTime = SystemClock.uptimeMillis();
            postInvalidateOnAnimation();
        }

        void updateStatus() {
            wifiOn = false;
            ethOn = false;
            btOn = false;
            try {
                ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
                if (cm != null) {
                    Network n = cm.getActiveNetwork();
                    NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                    if (nc != null) {
                        wifiOn = nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
                        ethOn = nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
                    }
                }
            } catch (Exception ignored) {}
            try {
                BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
                btOn = (a != null && a.isEnabled());
            } catch (Exception ignored) {}
            lastStatusCheck = System.currentTimeMillis();
        }

        Drawable getApplicationIconSafe() {
            return getDrawable(android.R.drawable.ic_menu_manage);
        }

        void reload() {
            loadApps();
            updateStatus();
        }

        void move(int n) {
            if (apps.isEmpty()) return;
            selected = (selected + n + apps.size()) % apps.size();
            scrollOffset += n;
            if (Math.abs(scrollOffset) > 2.5f) {
                scrollOffset = Math.signum(scrollOffset) * 2.5f;
            }
            lastFrameTime = SystemClock.uptimeMillis();
            postInvalidateOnAnimation();
        }

        void openSelected() {
            if (apps.isEmpty()) return;
            String pkg = apps.get(selected).pkg;
            if (ACTION_MORE_APPS.equals(pkg)) {
                showAllApps();
                return;
            }
            if (ACTION_BACK.equals(pkg)) {
                showUserApps();
                return;
            }
            PackageManager pm = getPackageManager();
            Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
            if (i == null) {
                i = pm.getLaunchIntentForPackage(pkg);
            }
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    startActivity(i);
                } catch (Exception ignored) {}
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            long now = System.currentTimeMillis();
            long frameNow = SystemClock.uptimeMillis();

            if (now - lastStatusCheck > 3000) {
                updateStatus();
            }

            boolean animating = false;
            if (Math.abs(scrollOffset) > 0.004f) {
                float dt = lastFrameTime == 0 ? 16f : Math.min(48f, frameNow - lastFrameTime);
                float factor = 1f - (float) Math.exp(-dt * 0.015f);
                scrollOffset *= (1f - factor);
                animating = true;
            } else {
                scrollOffset = 0f;
            }
            lastFrameTime = frameNow;

            float w = getWidth(), hh = getHeight();
            float pulse = (float) (Math.sin(now / 4500.0) + 1) / 2f;

            // Fondo oscuro animado sutilmente
            c.drawColor(Color.rgb(7, 8, 10));
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(
                    0, 0, w, hh,
                    new int[]{
                            Color.rgb(8 + (int) (pulse * 6), 9 + (int) (pulse * 6), 12 + (int) (pulse * 8)),
                            Color.rgb(22 + (int) (pulse * 4), 23 + (int) (pulse * 4), 27 + (int) (pulse * 5)),
                            Color.rgb(6, 7, 9)
                    },
                    null,
                    Shader.TileMode.CLAMP
            ));
            c.drawRect(0, 0, w, hh, p);
            p.setShader(null);

            float left = w * 0.085f;

            // 1. Reloj LED estilo antiguo (7 segmentos)
            drawLedClock(c, left, hh * 0.36f, now);

            // 2. Íconos de estado (solo íconos, blanco activo / gris inactivo)
            drawStatusIcons(c, left, hh * 0.57f);

            // 3. Lista de apps compacta y animada (sin línea abajo)
            drawAppList(c, w, hh);

            if (animating) {
                postInvalidateOnAnimation();
            }
        }

        void drawAppList(Canvas c, float w, float hh) {
            if (apps.isEmpty()) return;

            float x = w * 0.58f;
            float center = hh * 0.50f;
            float step = d(50);

            // Etiqueta discreta arriba de la lista para distinguir las 2 secciones
            p.setStyle(Paint.Style.FILL);
            p.setTypeface(medium);
            p.setTextSize(d(10));
            p.setColor(0x55FFFFFF);
            c.drawText(showingAllApps ? "MÁS APPS  (ATRÁS PARA VOLVER)" : "MIS APPS", x - d(50), d(38), p);

            // Caja de selección fija con borde sutil
            float boxHeight = d(54);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.WHITE);
            p.setAlpha(18);
            c.drawRoundRect(x - d(56), center - boxHeight / 2f, w - d(40), center + boxHeight / 2f, d(14), d(14), p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(d(1));
            p.setColor(Color.WHITE);
            p.setAlpha(35);
            c.drawRoundRect(x - d(56), center - boxHeight / 2f, w - d(40), center + boxHeight / 2f, d(14), d(14), p);
            p.setStyle(Paint.Style.FILL);
            p.setAlpha(255);

            for (int k = -3; k <= 3; k++) {
                int idx = (selected + k + apps.size()) % apps.size();
                float pos = k + scrollOffset;
                float dist = Math.abs(pos);
                if (dist > 3.6f) continue;

                float focus = Math.max(0f, 1f - Math.min(1f, dist));
                float y = center + pos * step;

                float textSize = d(14f + focus * 15f);
                int alpha = (int) (focus * 255 + (1f - focus) * Math.max(30f, 130f - dist * 32f));
                alpha = Math.max(0, Math.min(255, alpha));

                AppEntry entry = apps.get(idx);
                boolean isSpecial = ACTION_MORE_APPS.equals(entry.pkg) || ACTION_BACK.equals(entry.pkg);

                // Texto de la app
                p.setColor(isSpecial ? 0xFFE0E0E0 : Color.WHITE);
                p.setAlpha(alpha);
                p.setTypeface(focus > 0.55f ? medium : regular);
                p.setTextSize(textSize);
                if (focus > 0.6f) {
                    p.setShadowLayer(d(10) * focus, 0, 0, 0x55FFFFFF);
                }

                String label = entry.label;
                float maxW = w - x - d(58);
                while (p.measureText(label) > maxW && label.length() > 3) {
                    label = label.substring(0, label.length() - 1);
                }

                Paint.FontMetrics fm = p.getFontMetrics();
                float textY = y - (fm.ascent + fm.descent) / 2f;
                c.drawText(label, x, textY, p);
                p.clearShadowLayer();

                // Ícono de la app
                Drawable icon = entry.icon;
                if (icon != null) {
                    int s = (int) d(18f + focus * 18f);
                    int iconCenterX = (int) (x - d(28));
                    int iy = (int) (y - s / 2f);
                    icon.setBounds(iconCenterX - s / 2, iy, iconCenterX + s / 2, iy + s);
                    if (isSpecial) {
                        icon.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
                    } else if (focus > 0.55f) {
                        icon.clearColorFilter();
                    } else {
                        icon.setColorFilter(monoFilter);
                    }
                    icon.setAlpha(alpha);
                    icon.draw(c);
                    icon.setAlpha(255);
                    icon.clearColorFilter();
                }
            }
            p.setAlpha(255);
        }

        void drawLedClock(Canvas c, float x, float y, long now) {
            Calendar cal = Calendar.getInstance();
            cal.setTimeInMillis(now);
            int hour24 = cal.get(Calendar.HOUR_OF_DAY);
            int hour12 = hour24 % 12;
            if (hour12 == 0) hour12 = 12;
            int min = cal.get(Calendar.MINUTE);
            boolean isPm = hour24 >= 12;
            boolean colonVisible = (now / 500) % 2 == 0;

            float digitW = d(50);
            float digitH = d(96);
            float thick = d(9.5f);
            float gap = d(12);
            float colonSpace = d(22);

            float topY = y - digitH * 0.5f;
            float cx = x;

            drawLedDigit(c, cx, topY, digitW, digitH, thick, hour12 >= 10 ? (hour12 / 10) : -1);
            cx += digitW + gap;
            drawLedDigit(c, cx, topY, digitW, digitH, thick, hour12 % 10);
            cx += digitW + colonSpace * 0.5f;

            float dotR = thick * 0.58f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x1EFFFFFF);
            c.drawCircle(cx, topY + digitH * 0.30f, dotR, p);
            c.drawCircle(cx, topY + digitH * 0.70f, dotR, p);
            if (colonVisible) {
                p.setColor(0xFFFFFFFF);
                p.setShadowLayer(d(12), 0, 0, 0xAAFFFFFF);
                c.drawCircle(cx, topY + digitH * 0.30f, dotR, p);
                c.drawCircle(cx, topY + digitH * 0.70f, dotR, p);
                p.clearShadowLayer();
            }

            cx += colonSpace * 0.5f;

            drawLedDigit(c, cx, topY, digitW, digitH, thick, min / 10);
            cx += digitW + gap;
            drawLedDigit(c, cx, topY, digitW, digitH, thick, min % 10);

            p.setTextSize(d(12));
            p.setTypeface(medium);
            float ampX = cx + digitW + d(12);
            p.setColor(!isPm ? 0xFFFFFFFF : 0x33FFFFFF);
            if (!isPm) p.setShadowLayer(d(6), 0, 0, 0x88FFFFFF);
            c.drawText("AM", ampX, topY + d(18), p);
            p.clearShadowLayer();

            p.setColor(isPm ? 0xFFFFFFFF : 0x33FFFFFF);
            if (isPm) p.setShadowLayer(d(6), 0, 0, 0x88FFFFFF);
            c.drawText("PM", ampX, topY + digitH - d(6), p);
            p.clearShadowLayer();
        }

        void drawLedDigit(Canvas c, float x, float y, float w, float h, float t, int value) {
            float halfH = h / 2f;
            float g = d(1.8f);

            p.setStyle(Paint.Style.FILL);
            p.setColor(0x16FFFFFF);
            p.clearShadowLayer();
            for (int s = 0; s < 7; s++) {
                drawSegment(c, x, y, w, h, halfH, t, g, s);
            }

            if (value >= 0 && value <= 9) {
                p.setColor(0xFFFFFFFF);
                p.setShadowLayer(d(14), 0, 0, 0x88FFFFFF);
                for (int s = 0; s < 7; s++) {
                    if (SEGMENTS[value][s]) {
                        drawSegment(c, x, y, w, h, halfH, t, g, s);
                    }
                }
                p.clearShado
