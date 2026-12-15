package com.livemonitor.app;

import android.app.Activity;
import android.content.Intent;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.util.TypedValue;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;

import com.google.android.material.bottomnavigation.BottomNavigationView;

/** Shared navigation and screen chrome for the app's primary sections. */
public final class AppChrome {
    private AppChrome() {}

    public static View wrapWithBottomNav(Activity activity, View content, int selectedItemId) {
        EdgeSwipeFrameLayout root = new EdgeSwipeFrameLayout(activity);
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setBackgroundResource(R.drawable.lm_screen_background);
        // Like Home, this view uses the window decor's default system bar fitting.
        column.addView(content, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        BottomNavigationView nav = (BottomNavigationView) LayoutInflater.from(activity)
            .inflate(R.layout.view_bottom_nav, column, false);
        LinearLayout.LayoutParams navParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        int margin = Math.round(14 * activity.getResources().getDisplayMetrics().density);
        navParams.setMargins(margin, 0, margin, Math.round(22 * activity.getResources().getDisplayMetrics().density));
        column.addView(nav, navParams);
        setupNav(activity, nav, selectedItemId);
        setupNavSwipe(activity, nav, selectedItemId);
        root.addView(column, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        return root;
    }

    public static View wrapWithEdgeSwipe(Activity activity, View content) {
        EdgeSwipeFrameLayout root = new EdgeSwipeFrameLayout(activity);
        root.addView(content, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return root;
    }

    public static void setupNav(Activity current, BottomNavigationView nav, int selectedItemId) {
        nav.setItemBackgroundResource(R.drawable.lm_bottom_nav_selected_background);
        nav.setSelectedItemId(selectedItemId);
        nav.setOnItemSelectedListener(item -> {
            int itemId = item.getItemId();
            if (itemId == selectedItemId ||
                (current instanceof ServerLogActivity && itemId == R.id.nav_logs)) {
                return true;
            }

            Class<?> target;
            if (itemId == R.id.nav_monitoring) target = MainActivity.class;
            else if (itemId == R.id.nav_server) target = ServerRecordingsActivity.class;
            else if (itemId == R.id.nav_files) target = DownloadedFilesActivity.class;
            else if (itemId == R.id.nav_logs) target = ServerLogActivity.class;
            else return false;

            Intent intent = new Intent(current, target);
            if (target == MainActivity.class) {
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            } else {
                intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            }
            current.startActivity(intent);
            current.overridePendingTransition(0, 0);
            return false;
        });
    }

    private static void setupNavSwipe(Activity current, BottomNavigationView nav, int selectedItemId) {
        final float threshold = 48f * current.getResources().getDisplayMetrics().density;
        final float[] down = new float[2];
        final boolean[] swiping = {false};
        final int[] swipeDirection = {0};
        final int[] tabs = {R.id.nav_server, R.id.nav_monitoring, R.id.nav_files, R.id.nav_logs};
        nav.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    down[0] = event.getX();
                    down[1] = event.getY();
                    swiping[0] = false;
                    swipeDirection[0] = 0;
                    return false;
                case MotionEvent.ACTION_MOVE: {
                    float dx = event.getX() - down[0];
                    float dy = event.getY() - down[1];
                    if (Math.abs(dx) > threshold && Math.abs(dx) > Math.abs(dy) * 1.4f) {
                        swiping[0] = true;
                        swipeDirection[0] = dx < 0 ? 1 : -1;
                        return true;
                    }
                    return swiping[0];
                }
                case MotionEvent.ACTION_UP:
                    if (swiping[0]) {
                        int index = 0;
                        while (index < tabs.length && tabs[index] != selectedItemId) index++;
                        int next = index + swipeDirection[0];
                        if (index < tabs.length && next >= 0 && next < tabs.length) {
                            nav.setSelectedItemId(tabs[next]);
                        }
                        swiping[0] = false;
                        swipeDirection[0] = 0;
                        return true;
                    }
                    return false;
                case MotionEvent.ACTION_CANCEL:
                    boolean consumed = swiping[0];
                    swiping[0] = false;
                    swipeDirection[0] = 0;
                    return consumed;
                default:
                    return swiping[0];
            }
        });
    }

    /** Reassert this screen's tab after REORDER_TO_FRONT without firing navigation. */
    public static void selectCurrentTab(Activity activity, int itemId) {
        View navView = activity.findViewById(R.id.bottomNavigation);
        if (!(navView instanceof BottomNavigationView)) return;
        BottomNavigationView nav = (BottomNavigationView) navView;
        nav.setOnItemSelectedListener(null);
        nav.setSelectedItemId(itemId);
        setupNav(activity, nav, itemId);
    }

    public static ImageButton settingsButton(Activity activity) {
        ImageButton button = new ImageButton(activity);
        int size = Math.round(48 * activity.getResources().getDisplayMetrics().density);
        button.setLayoutParams(new ViewGroup.LayoutParams(size, size));
        button.setPadding(Math.round(9 * activity.getResources().getDisplayMetrics().density),
            Math.round(9 * activity.getResources().getDisplayMetrics().density),
            Math.round(9 * activity.getResources().getDisplayMetrics().density),
            Math.round(9 * activity.getResources().getDisplayMetrics().density));
        button.setImageResource(R.drawable.ic_settings);
        button.setImageTintList(android.content.res.ColorStateList.valueOf(0xffAEB7C2));
        TypedValue ripple = new TypedValue();
        activity.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true);
        button.setBackgroundResource(ripple.resourceId);
        button.setContentDescription("Settings");
        button.setOnClickListener(v -> openSettings(activity));
        return button;
    }

    private static void openSettings(Activity activity) {
        activity.startActivity(new Intent(activity, SettingsActivity.class));
    }

    private static final class EdgeSwipeFrameLayout extends FrameLayout {
        private final Activity activity;
        private final float edgeWidth;
        private final float swipeThreshold;
        private float downX, downY;
        private boolean edgeTracking, openingGesture;

        EdgeSwipeFrameLayout(Activity activity) {
            super(activity);
            this.activity = activity;
            float density = activity.getResources().getDisplayMetrics().density;
            edgeWidth = 24f * density;
            swipeThreshold = 80f * density;
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent event) {
            if (openingGesture) return true;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = event.getX();
                    downY = event.getY();
                    edgeTracking = getWidth() - downX <= edgeWidth;
                    openingGesture = false;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (edgeTracking) {
                        float dx = event.getX() - downX;
                        float dy = event.getY() - downY;
                        if (dx < -swipeThreshold && Math.abs(dx) > Math.abs(dy) * 1.4f) {
                            openingGesture = true;
                            return true;
                        }
                    }
                    break;
                case MotionEvent.ACTION_CANCEL:
                case MotionEvent.ACTION_UP:
                    edgeTracking = false;
                    break;
            }
            return false;
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (!openingGesture) return super.onTouchEvent(event);
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                openingGesture = false;
                edgeTracking = false;
                openSettings(activity);
                return true;
            }
            if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                openingGesture = false;
                edgeTracking = false;
            }
            return true;
        }
    }

    public static void handleBack(Activity activity) {
        Intent intent = new Intent(activity, ServerRecordingsActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        activity.startActivity(intent);
        activity.overridePendingTransition(0, 0);
        activity.finish();
    }
}
