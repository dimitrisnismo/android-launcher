package com.dimitrisnismo.thumb;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.dimitrisnismo.thumb.core.Initials;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Search: a text field that sits on top of the keyboard, with the matches stacked above it and
 * the best one nearest the thumb. Nothing to reach for.
 */
final class SearchDialog extends Dialog {
    interface Listener {
        void onPick(AppEntry app);

        /** Nothing on the phone matched; look the words up on the web instead. */
        void onWeb(String query);
    }

    private static final int MAX_RESULTS = 30;
    private static final int IDLE_RESULTS = 8;
    private static final int ROW_DP = 54;
    private static final int ROWS_SHOWN = 4;

    private final List<AppEntry> ranked;
    private final Listener listener;
    /** Best match first. The list shows them bottom-up. */
    private final List<AppEntry> results = new ArrayList<>();
    private final float density;
    private Rows rows;
    private ListView list;
    private boolean picked;
    /** What was typed, when no app matches it: the one row then offers a web search. */
    private String webQuery;

    SearchDialog(Context context, List<AppEntry> ranked, Listener listener) {
        super(context, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        this.ranked = new ArrayList<>(ranked);
        this.listener = listener;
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
        outer.setPadding(px(12), px(12), px(12), px(12));

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.card(px(22), Ui.CARD, Ui.CARD_LINE, Math.max(1, px(1))));
        card.setPadding(px(6), px(6), px(6), px(6));
        outer.addView(card, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        list = new ListView(ctx);
        list.setStackFromBottom(true);
        list.setDivider(null);
        list.setVerticalScrollBarEnabled(false);
        list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list.setSelector(new ColorDrawable(0x22FFFFFF));
        rows = new Rows();
        list.setAdapter(rows);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                if (results.isEmpty()) {
                    pickWeb();
                } else {
                    pick(rows.getItem(position));
                }
            }
        });
        card.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(ROW_DP)));

        final EditText edit = new EditText(ctx);
        edit.setSingleLine(true);
        edit.setHint(R.string.search_hint);
        edit.setTextColor(Ui.TEXT);
        edit.setHintTextColor(Ui.MUTED);
        edit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        edit.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        edit.setBackground(Ui.card(px(16), Ui.FIELD, Ui.FIELD_LINE, Math.max(1, px(1))));
        edit.setPadding(px(16), px(12), px(16), px(12));
        LinearLayout.LayoutParams editParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        editParams.topMargin = px(6);
        card.addView(edit, editParams);

        edit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                filter(s == null ? "" : s.toString());
            }
        });
        edit.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (!results.isEmpty()) {
                    pick(results.get(0));
                } else {
                    pickWeb();
                }
                return true;
            }
        });

        setContentView(outer);
        setCanceledOnTouchOutside(true);
        Window w = getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.setDimAmount(0.6f);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        filter("");
        edit.requestFocus();
    }

    private void pick(AppEntry app) {
        // Enter arrives as key down and key up; only the first one counts.
        if (app == null || picked) return;
        picked = true;
        dismiss();
        if (listener != null) listener.onPick(app);
    }

    private void pickWeb() {
        if (webQuery == null || picked) return;
        picked = true;
        dismiss();
        if (listener != null) listener.onWeb(webQuery);
    }

    private void filter(String text) {
        final String q = Initials.fold(text);
        results.clear();
        webQuery = null;
        if (q.isEmpty()) {
            for (int i = 0; i < ranked.size() && i < IDLE_RESULTS; i++) results.add(ranked.get(i));
        } else {
            final List<int[]> hits = new ArrayList<>();
            for (int i = 0; i < ranked.size(); i++) {
                int score = Initials.match(ranked.get(i).folded, q);
                if (score > 0) hits.add(new int[] {i, score});
            }
            Collections.sort(hits, new Comparator<int[]>() {
                @Override
                public int compare(int[] a, int[] b) {
                    return a[1] != b[1] ? b[1] - a[1] : a[0] - b[0];
                }
            });
            for (int i = 0; i < hits.size() && i < MAX_RESULTS; i++) results.add(ranked.get(hits.get(i)[0]));
            if (results.isEmpty()) webQuery = text.trim();
        }
        if (rows != null) rows.notifyDataSetChanged();
        // The card is only as tall as what it has to show, up to four rows.
        if (list != null) {
            ViewGroup.LayoutParams lp = list.getLayoutParams();
            int height = px(ROW_DP * Math.max(1, Math.min(ROWS_SHOWN, results.size())));
            if (lp != null && lp.height != height) {
                lp.height = height;
                list.setLayoutParams(lp);
            }
        }
    }

    private final class Rows extends BaseAdapter {
        @Override
        public int getCount() {
            return results.isEmpty() && webQuery != null ? 1 : results.size();
        }

        @Override
        public AppEntry getItem(int position) {
            int i = results.size() - 1 - position;
            return i >= 0 && i < results.size() ? results.get(i) : null;
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            LinearLayout row;
            ImageView icon;
            TextView name;
            if (convertView instanceof LinearLayout) {
                row = (LinearLayout) convertView;
                icon = (ImageView) row.getChildAt(0);
                name = (TextView) row.getChildAt(1);
            } else {
                Context ctx = parent.getContext();
                row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(px(12), 0, px(12), 0);
                row.setLayoutParams(new ListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(ROW_DP)));
                icon = new ImageView(ctx);
                row.addView(icon, new LinearLayout.LayoutParams(px(36), px(36)));
                name = new TextView(ctx);
                name.setTextColor(Ui.TEXT);
                name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                name.setSingleLine(true);
                name.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.leftMargin = px(14);
                row.addView(name, lp);
            }
            AppEntry app = getItem(position);
            if (app != null) {
                icon.setVisibility(View.VISIBLE);
                icon.setImageBitmap(app.icon);
                name.setText(app.label);
                name.setTextColor(Ui.TEXT);
            } else if (webQuery != null) {
                icon.setVisibility(View.INVISIBLE);
                name.setText(getContext().getString(R.string.search_web, webQuery));
                name.setTextColor(Ui.ACCENT);
            }
            return row;
        }
    }
}
