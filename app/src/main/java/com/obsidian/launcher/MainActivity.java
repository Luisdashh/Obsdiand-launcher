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
import java.text.SimpleDateFormat;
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
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        ArrayList<AppEntry> apps = new ArrayList<>();
        int selected = 0;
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
                h.postDelayed(this, 1000);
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
            LinkedHashMap<String, AppEntry> map = new LinkedHashMap<>();

            String[] categories = {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER};
            for (String cat : categories) {
                Intent it = new Intent(Intent.ACTION_MAIN, null);
                it.addCategory(cat);
                List<ResolveInfo> list = pm.queryIntentActivities(it, 0);
                for (ResolveInfo r : list) {
                    String pkg = r.activityInfo.packageName;
                    if (pkg.equals(getPackageName()) || map.containsKey(pkg)) continue;
                    try {
                        String label = r.loadLabel(pm).toString();
                        Drawable icon = r.loadIcon(pm);
                        map.put(pkg, new AppEntry(label, pkg, icon));
                    } catch (Exception ignored) {}
                }
            }

            apps.clear();
            apps.addAll(map.values());
            Collections.sort(apps, (a, b) -> a.label.compareToIgnoreCase(b.label));

            if (apps.isEmpty()) {
                apps.add(new AppEntry("Ajustes", "com.android.settings", getApplicationIconSafe()));
            }
            selected = Math.max(0, Math.min(selected, apps.size() - 1));
            invalidate();
        }

        Drawable getApplicationIconSafe() {
            return getDrawable(android.R.drawable.ic_menu_manage);
        }

        void reload() {
            loadApps();
        }

        void move(int n) {
            if (apps.isEmpty()) return;
            selected = (selected + n + apps.size()) % apps.size();
            invalidate();
        }

        void openSelected() {
            if (apps.isEmpty()) return;
            String pkg = apps.get(selected).pkg;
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
            float w = getWidth(), hh = getHeight();
            long t = System.currentTimeMillis();
            float pulse = (float) (Math.sin(t / 4800.0) + 1) / 2;

            c.drawColor(Color.rgb(7, 8, 10));
            p.setShader(new LinearGradient(
                    0, 0, w, hh,
                    new int[]{
                            Color.rgb(10 + (int) (pulse * 4), 11 + (int) (pulse * 4), 14 + (int) (pulse * 5)),
                            Color.rgb(25, 26, 29),
                            Color.rgb(8, 9, 11)
                    },
                    null,
                    Shader.TileMode.CLAMP
            ));
            c.drawRect(0, 0, w, hh, p);
            p.setShader(null);

            float left = w * .095f;
            drawClock(c, left, hh * .40f, t);
            drawStatus(c, left, hh * .58f);

            float x = w * .57f, center = hh * .50f, step = d(74);
            for (int k = -2; k <= 2; k++) {
                if (apps.isEmpty()) break;
                int idx = (selected + k + apps.size()) % apps.size();
                float y = center + k * step;
                float dist = Math.abs(k);
                int alpha = k == 0 ? 255 : Math.max(40, (int) (155 - dist * 48));
                float size = k == 0 ? d(25) : d(18);

                if (k == 0) {
                    p.setColor(Color.WHITE);
                    p.setAlpha(17);
                    c.drawRoundRect(x - d(22), y - d(29), w - d(48), y + d(29), d(13), d(13), p);
                    p.setAlpha(255);
                }

                p.setColor(Color.WHITE);
                p.setAlpha(alpha);
                p.setTypeface(k == 0 ? medium : regular);
                p.setTextSize(size);
                String label = apps.get(idx).label;
                float max = w - x - d(70);
                while (p.measureText(label) > max && label.length() > 3) {
                    label = label.substring(0, label.length() - 1);
                }
                c.drawText(label, x, y + d(7), p);

                Drawable icon = apps.get(idx).icon;
                if (icon != null) {
                    int s = (int) (k == 0 ? d(29) : d(22));
                    int iy = (int) (y - s / 2f);
                    icon.setBounds((int) (x - d(48)), iy, (int) (x - d(48)) + s, iy + s);
                    if (k == 0) {
                        icon.clearColorFilter();
                    } else {
                        icon.setColorFilter(monoFilter);
                    }
                    icon.setAlpha(alpha);
                    icon.draw(c);
                    icon.setAlpha(255);
                    icon.clearColorFilter();
                }
                p.setAlpha(255);
            }

            p.setColor(0x44FFFFFF);
            p.setStrokeWidth(d(1));
            c.drawLine(x - d(25), center + d(43), w - d(48), center + d(43), p);
            p.setColor(0x55FFFFFF);
            p.setTextSize(d(9));
            p.setTypeface(light);
            c.drawText("OBSIDIAN  /  HOME", left, hh - d(28), p);
        }

        void drawClock(Canvas c, float x, float y, long now) {
            SimpleDateFormat time = new SimpleDateFormat("hh:mm", Locale.getDefault());
            SimpleDateFormat ap = new SimpleDateFormat("a", Locale.getDefault());
            p.setTypeface(light);
            p.setTextSize(d(62));
            p.setColor(0xFFF5F5F5);
            p.setShadowLayer(d(15), 0, 0, 0x88FFFFFF);
            c.drawText(time.format(new Date(now)), x, y, p);
            p.clearShadowLayer();
            p.setTypeface(medium);
            p.setTextSize(d(14));
            p.setColor(0xFFDADADA);
            c.drawText(ap.format(new Date(now)).toUpperCase(Locale.getDefault()), x + d(4), y + d(29), p);
        }

        void drawStatus(Canvas c, float x, float y) {
            p.setTypeface(regular);
            p.setTextSize(d(13));
            p.setColor(0xFFBDBDBD);
            String net = "○  OFFLINE";
            try {
                ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
                Network n = cm.getActiveNetwork();
                NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                if (nc != null) {
                    if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) net = "◉  WI-FI";
                    else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) net = "▰  ETHERNET";
                    else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) net = "◉  NETWORK";
                }
            } catch (Exception ignored) {}
            c.drawText(net, x, y, p);

            String bt = "◈  BLUETOOTH";
            try {
                BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
                bt = (a != null && a.isEnabled() ? "◆" : "◇") + "  BLUETOOTH";
            } catch (Exception ignored) {}
            p.setColor(0xFF9B9B9B);
            c.drawText(bt, x, y + d(27), p);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                touchY = e.getY();
                return true;
            }
            if (e.getAction() == MotionEvent.ACTION_UP) {
                float dy = e.getY() - touchY;
                if (Math.abs(dy) > d(18)) move(dy < 0 ? 1 : -1);
                else if (e.getX() > getWidth() * .48f) openSelected();
                return true;
            }
            return true;
        }
    }
}
