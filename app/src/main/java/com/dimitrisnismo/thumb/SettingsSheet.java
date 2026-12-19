package com.dimitrisnismo.thumb;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

/**
 * The launcher's own settings: one sheet over the lower part of the screen, where the thumb is.
 * Everything changes the screen behind it straight away, so you see what a choice does before
 * you leave.
 */
final class SettingsSheet extends Dialog {
    interface Host {
        /** A setting was saved; {@code what} is one of the constants below. */
        void settingChanged(String what);

        void pickWallpaper();

        void addWidget();

        void addShortcut();

        void resortNow();

        void showHiddenApps();

        int hiddenCount();

        boolean isDefaultHome();

        void becomeHome();

        String versionName();

        /** What the chosen share of the screen comes to here: so many apps, so many rows of widgets. */
        String roomSummary();
    }

    static final String LAYOUT = "layout";
    static final String HAND = "hand";
    static final String HOME = "home";
    static final String BACKDROP = "backdrop";
    static final String REACH = "reach";
    static final String TABS = "tabs";
    static final String FILL = "fill";
    static final String ROOM = "room";

    private interface Pick {
        void pick(int index);
    }

    private interface Toggle {
        void set(boolean on);
    }

    private static final String[] LAYOUTS = {AppsView.CLOUD, AppsView.FAN, AppsView.COLUMN};

    private final Store store;
    private final Host host;
    private final float density;
    private LinearLayout body;
    private ScrollView scroll;
    private Dialog picker;
    /** Rebuilding is posted, never done inside the click that asked for it. */
    private final Runnable rebuild = new Runnable() {
        @Override
        public void run() {
            if (isShowing()) build();
        }
    };

    SettingsSheet(Context context, Store store, Host host) {
        super(context, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        this.store = store;
        this.host = host;
        this.density = context.getResources().getDisplayMetrics().density;
    }

    private int px(float dp) {
        return Math.round(dp * density);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Context ctx = getContext();

        FrameLayout outer = new FrameLayout(ctx);
        outer.setPadding(px(10), px(10), px(10), px(10));

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.card(px(24), Ui.CARD, Ui.CARD_LINE, Math.max(1, px(1))));
        card.setClipToOutline(true);
        outer.addView(card, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView title = text(ctx.getString(R.string.settings_title), 19f, Ui.TEXT, true);
        title.setPadding(px(20), px(16), px(20), px(8));
        card.addView(title);

        scroll = new ScrollView(ctx);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        // Rows fade out under the title and at the bottom instead of being cut through.
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(px(22));
        body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, px(14));
        scroll.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(outer);
        setCanceledOnTouchOutside(true);
        Window w = getWindow();
        if (w != null) {
            int height = Math.round(ctx.getResources().getDisplayMetrics().heightPixels * 0.62f);
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, height);
            w.setGravity(Gravity.BOTTOM);
            // Light dimming: the point is to see the home screen change behind the sheet.
            w.setDimAmount(0.25f);
        }
        build();
    }

    @Override
    public void dismiss() {
        if (picker != null) {
            try {
                picker.dismiss();
            } catch (RuntimeException e) {
                // Already gone with its window.
            }
            picker = null;
        }
        super.dismiss();
    }

    /** Fills the sheet from what is saved. Called again after a choice that changes other rows. */
    private void build() {
        final int keep = scroll.getScrollY();
        body.removeAllViews();
        Context ctx = getContext();

        section(R.string.set_layout);
        int layoutIndex = AppsView.FAN.equals(store.layout()) ? 1 : AppsView.COLUMN.equals(store.layout()) ? 2 : 0;
        choice(new String[] {ctx.getString(R.string.layout_cloud), ctx.getString(R.string.layout_fan),
                ctx.getString(R.string.layout_column)}, layoutIndex, new Pick() {
            @Override
            public void pick(int index) {
                store.setLayout(LAYOUTS[index]);
                host.settingChanged(LAYOUT);
            }
        });
        choice(new String[] {ctx.getString(R.string.hand_right), ctx.getString(R.string.hand_left)},
                store.left() ? 1 : 0, new Pick() {
            @Override
            public void pick(int index) {
                store.setLeft(index == 1);
                host.settingChanged(HAND);
            }
        });

        section(R.string.set_home);
        TextView roomText = text(ctx.getString(R.string.set_room_text), 12.5f, Ui.MUTED, false);
        roomText.setPadding(px(20), 0, px(20), px(6));
        body.addView(roomText);
        choice(new String[] {ctx.getString(R.string.room_widgets), ctx.getString(R.string.room_even),
                ctx.getString(R.string.room_apps)}, store.room(), new Pick() {
            @Override
            public void pick(int index) {
                store.setRoom(index);
                host.settingChanged(ROOM);
            }
        });
        if (AppsView.CLOUD.equals(store.layout())) {
            choice(new String[] {ctx.getString(R.string.cols_4), ctx.getString(R.string.cols_5)},
                    store.cols() >= 5 ? 1 : 0, new Pick() {
                @Override
                public void pick(int index) {
                    store.setCols(index == 1 ? 5 : 4);
                    host.settingChanged(ROOM);
                }
            });
        }
        final TextView roomNow = text(host.roomSummary(), 12.5f, Ui.TEXT_2, false);
        roomNow.setPadding(px(20), 0, px(20), px(8));
        body.addView(roomNow);
        // The screen behind is worked out again after a choice; say what it came to once it has been.
        roomNow.postDelayed(new Runnable() {
            @Override
            public void run() {
                roomNow.setText(host.roomSummary());
            }
        }, 250);
        toggle(R.string.set_always_title, R.string.set_always_text, store.always(), new Toggle() {
            @Override
            public void set(boolean on) {
                store.setAlways(on);
                host.settingChanged(HOME);
            }
        });
        toggle(R.string.set_fill_title, R.string.set_fill_text, store.fill(), new Toggle() {
            @Override
            public void set(boolean on) {
                store.setFill(on);
                host.settingChanged(FILL);
            }
        });
        toggle(R.string.set_tabs_title, R.string.set_tabs_text, store.tabs(), new Toggle() {
            @Override
            public void set(boolean on) {
                store.setTabs(on);
                host.settingChanged(TABS);
            }
        });
        toggle(R.string.set_reach_title, 0, store.reach(), new Toggle() {
            @Override
            public void set(boolean on) {
                store.setReach(on);
                host.settingChanged(REACH);
            }
        });

        section(R.string.set_wallpaper);
        toggle(R.string.set_wallpaper_title, R.string.set_wallpaper_text, store.wallpaper(), new Toggle() {
            @Override
            public void set(boolean on) {
                store.setWallpaper(on);
                host.settingChanged(BACKDROP);
                body.post(rebuild);
            }
        });
        if (store.wallpaper()) {
            slider();
            action(ctx.getString(R.string.set_wallpaper_change), null, new Runnable() {
                @Override
                public void run() {
                    host.pickWallpaper();
                }
            });
        }

        section(R.string.set_gestures);
        TextView how = text(ctx.getString(R.string.set_gestures_text), 12.5f, Ui.MUTED, false);
        how.setPadding(px(20), 0, px(20), px(6));
        body.addView(how);
        gesture(R.string.g_up, Store.G_UP);
        gesture(R.string.g_down, Store.G_DOWN);
        gesture(R.string.g_left, Store.G_LEFT);
        gesture(R.string.g_right, Store.G_RIGHT);
        gesture(R.string.g_double, Store.G_DOUBLE);
        gesture(R.string.g_hold, Store.G_HOLD);
        if (store.gesturesChanged()) {
            action(ctx.getString(R.string.g_reset), ctx.getString(R.string.g_reset_text), new Runnable() {
                @Override
                public void run() {
                    store.resetGestures();
                    body.post(rebuild);
                }
            });
        }

        section(R.string.set_apps);
        int hidden = host.hiddenCount();
        action(ctx.getString(R.string.set_hidden_title), hidden == 0 ? ctx.getString(R.string.set_hidden_none)
                : ctx.getResources().getQuantityString(R.plurals.hidden_count, hidden, hidden), new Runnable() {
            @Override
            public void run() {
                host.showHiddenApps();
            }
        });
        action(ctx.getString(R.string.set_resort_title), ctx.getString(R.string.set_resort_text), new Runnable() {
            @Override
            public void run() {
                host.resortNow();
            }
        });
        action(ctx.getString(R.string.menu_add_widget), null, new Runnable() {
            @Override
            public void run() {
                host.addWidget();
            }
        });
        action(ctx.getString(R.string.set_add_shortcut), ctx.getString(R.string.set_add_shortcut_text), new Runnable() {
            @Override
            public void run() {
                host.addShortcut();
            }
        });
        if (!host.isDefaultHome()) {
            action(ctx.getString(R.string.menu_home), null, new Runnable() {
                @Override
                public void run() {
                    host.becomeHome();
                }
            });
        }

        TextView about = text(ctx.getString(R.string.app_name) + " " + host.versionName(), 12f, Ui.MUTED, false);
        about.setPadding(px(20), px(18), px(20), px(4));
        body.addView(about);

        scroll.post(new Runnable() {
            @Override
            public void run() {
                scroll.scrollTo(0, keep);
            }
        });
    }

    // ---- rows -------------------------------------------------------------------------------------

    private TextView text(CharSequence value, float sp, int color, boolean bold) {
        TextView t = new TextView(getContext());
        t.setText(value);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(bold ? Ui.bold() : Ui.medium());
        return t;
    }

    private void section(int title) {
        TextView t = text(getContext().getString(title).toUpperCase(java.util.Locale.getDefault()), 11.5f, Ui.ACCENT, true);
        t.setLetterSpacing(0.08f);
        t.setPadding(px(20), px(18), px(20), px(8));
        body.addView(t);
    }

    /** A row of choices, one of them chosen. */
    private void choice(String[] labels, int selected, final Pick pick) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBackground(Ui.card(px(18), Ui.FIELD, Ui.FIELD_LINE, Math.max(1, px(1))));
        row.setPadding(px(3), px(3), px(3), px(3));
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            boolean on = i == selected;
            TextView t = text(labels[i], 14f, on ? Ui.BG : Ui.TEXT_2, on);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            if (on) t.setBackground(Ui.card(px(15), Ui.ACCENT, 0, 0));
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    pick.pick(index);
                    body.post(rebuild);
                }
            });
            row.addView(t, new LinearLayout.LayoutParams(0, px(40), 1f));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(px(16), 0, px(16), px(8));
        body.addView(row, lp);
    }

    private LinearLayout row(CharSequence title, CharSequence summary) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(px(54));
        row.setPadding(px(20), px(8), px(16), px(8));
        LinearLayout words = new LinearLayout(getContext());
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(text(title, 15.5f, Ui.TEXT, false));
        if (summary != null && summary.length() > 0) {
            TextView s = text(summary, 12.5f, Ui.MUTED, false);
            s.setPadding(0, px(2), 0, 0);
            words.addView(s);
        }
        row.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        body.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private void toggle(int title, int summary, boolean on, final Toggle toggle) {
        Context ctx = getContext();
        LinearLayout row = row(ctx.getString(title), summary == 0 ? null : ctx.getString(summary));
        final Switch sw = new Switch(ctx);
        sw.setChecked(on);
        sw.setClickable(false);
        int[][] states = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new ColorStateList(states, new int[] {Ui.ACCENT, Ui.OFF_KNOB}));
        sw.setTrackTintList(new ColorStateList(states, new int[] {Ui.fade(Ui.ACCENT, 0.5f), Ui.OFF_TRACK}));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = px(12);
        row.addView(sw, lp);
        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton button, boolean checked) {
                toggle.set(checked);
            }
        });
        // The whole row is the target, not just the little switch.
        pressable(row);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sw.setChecked(!sw.isChecked());
            }
        });
    }

    /** The system's own pressed look, so a row answers the finger. */
    private void pressable(View row) {
        TypedValue value = new TypedValue();
        if (getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true)
                && value.resourceId != 0) {
            row.setBackgroundResource(value.resourceId);
        }
    }

    private void action(CharSequence title, CharSequence summary, final Runnable run) {
        LinearLayout row = row(title, summary);
        pressable(row);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                run.run();
            }
        });
    }

    /** How dark the wallpaper is behind the home screen. */
    private void slider() {
        Context ctx = getContext();
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(20), px(8), px(20), px(4));
        final TextView head = text(ctx.getString(R.string.set_dim_title, store.dim()), 15.5f, Ui.TEXT, false);
        box.addView(head);
        SeekBar bar = new SeekBar(ctx);
        bar.setMax(80);
        bar.setProgress(store.dim());
        bar.setProgressTintList(ColorStateList.valueOf(Ui.ACCENT));
        bar.setThumbTintList(ColorStateList.valueOf(Ui.ACCENT));
        bar.setPadding(px(8), px(12), px(8), px(12));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                store.setDim(progress);
                head.setText(getContext().getString(R.string.set_dim_title, store.dim()));
                host.settingChanged(BACKDROP);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        box.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        body.addView(box);
    }

    // ---- gestures ---------------------------------------------------------------------------------

    static int actionLabel(String action) {
        return Store.NOTIFICATIONS.equals(action) ? R.string.act_notifications
                : Store.HOME.equals(action) ? R.string.act_home
                : Store.QUICK.equals(action) ? R.string.act_quick
                : Store.APPS.equals(action) ? R.string.act_apps
                : Store.SEARCH.equals(action) ? R.string.act_search
                : Store.SETTINGS.equals(action) ? R.string.act_settings
                : Store.WIDGETS.equals(action) ? R.string.handle_widgets
                : Store.MENU.equals(action) ? R.string.act_menu : R.string.act_none;
    }

    private void gesture(final int title, final String which) {
        final Context ctx = getContext();
        action(ctx.getString(title), ctx.getString(actionLabel(store.gesture(which))), new Runnable() {
            @Override
            public void run() {
                final CharSequence[] labels = new CharSequence[Store.ACTIONS.length];
                int checked = 0;
                for (int i = 0; i < labels.length; i++) {
                    labels[i] = ctx.getString(actionLabel(Store.ACTIONS[i]));
                    if (Store.ACTIONS[i].equals(store.gesture(which))) checked = i;
                }
                picker = new AlertDialog.Builder(ctx, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle(title)
                        .setSingleChoiceItems(labels, checked, new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int index) {
                                store.setGesture(which, Store.ACTIONS[index]);
                                d.dismiss();
                                body.post(rebuild);
                            }
                        })
                        .create();
                Window w = picker.getWindow();
                if (w != null) {
                    w.setGravity(Gravity.BOTTOM);
                    WindowManager.LayoutParams lp = w.getAttributes();
                    lp.y = px(28);
                    w.setAttributes(lp);
                }
                picker.show();
            }
        });
    }
}
