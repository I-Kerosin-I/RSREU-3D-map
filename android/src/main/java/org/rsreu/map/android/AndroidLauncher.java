package org.rsreu.map.android;

import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.badlogic.gdx.backends.android.AndroidApplication;
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration;
import org.rsreu.map.MapGame;
import org.rsreu.map.controller.MapController;
import org.rsreu.map.controller.MapUiState;
import org.rsreu.map.domain.campus.Space;

import java.util.Objects;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Нативные панели обрамляют поверхность GL. Команды карты выполняются в потоке libGDX. */
public final class AndroidLauncher extends AndroidApplication implements MapGame.TouchUi {
    static final int BACKGROUND = 0xff171b24;
    static final int SURFACE = 0xff242d3e;
    static final int ACCENT = 0xff93c5ff;
    static final int MUTED = 0xffb3c2d8;
    static final int WHITE = 0xfff4f7ff;
    private LinearLayout root;
    private LinearLayout toolbar;
    private LinearLayout floors;
    private LinearLayout card;
    private TextView search;
    private TextView schedule;
    private TextView hint;
    private MapController controller;
    private MapPanels panels;
    private boolean selected;

    @Override
    public void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        AndroidApplicationConfiguration config = new AndroidApplicationConfiguration();
        config.depth = 24;
        config.numSamples = 4;
        config.disableAudio = true;
        config.useAccelerometer = false;
        config.useCompass = false;
        View scene = initializeForView(new MapGame(this), config);

        root = column();
        root.setBackgroundColor(BACKGROUND);
        root.setFitsSystemWindows(true);
        toolbar = row();
        search = button("Поиск по карте", null);
        search.setGravity(Gravity.CENTER_VERTICAL);
        search.setCompoundDrawablesWithIntrinsicBounds(android.R.drawable.ic_menu_search, 0, 0, 0);
        search.setCompoundDrawablePadding(dp(8));
        toolbar.addView(search, weighted(48));
        schedule = button("Расписание", null);
        schedule.setTextColor(ACCENT);
        schedule.setBackground(null);
        toolbar.addView(schedule);
        root.addView(toolbar);

        FrameLayout map = new FrameLayout(this);
        map.addView(scene);
        card = column();
        card.setBackground(round(SURFACE, 18));
        card.setPadding(dp(16), dp(10), dp(12), dp(10));
        card.setClickable(true);
        card.setVisibility(View.GONE);
        FrameLayout.LayoutParams overlay = new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM);
        overlay.setMargins(dp(14), 0, dp(14), dp(12));
        map.addView(card, overlay);
        root.addView(map, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        hint = label("Загружаем карту РГРТУ…", 13, MUTED);
        hint.setGravity(Gravity.CENTER);
        root.addView(hint);
        floors = row();
        layoutControls(getResources().getConfiguration());
        setContentView(root);
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        layoutControls(config);
    }

    private void layoutControls(Configuration config) {
        // Перемещаем только переключатель этажей, не пересоздавая поверхность GL.
        boolean wide = config.orientation == Configuration.ORIENTATION_LANDSCAPE && config.screenWidthDp >= 600;
        if (floors.getParent() != null) ((LinearLayout) floors.getParent()).removeView(floors);
        toolbar.setPadding(dp(14), dp(wide ? 6 : 12), dp(14), dp(4));
        if (wide) {
            floors.setPadding(0, 0, 0, 0);
            toolbar.addView(floors, weighted(48));
        } else {
            floors.setPadding(dp(12), dp(10), dp(12), dp(14));
            root.addView(floors, MATCH_PARENT, WRAP_CONTENT);
        }
        hint.setVisibility(wide && controller != null ? View.GONE : View.VISIBLE);
        var overlay = (FrameLayout.LayoutParams) card.getLayoutParams();
        overlay.width = wide ? dp(330) : MATCH_PARENT;
        overlay.gravity = Gravity.BOTTOM | Gravity.END;
        card.setLayoutParams(overlay);
    }

    @Override
    public void attach(MapController controller, Runnable reset) {
        var levels = controller.floors();
        var campus = controller.campus();
        controller.addStateListener(state -> {
            Space room = controller.findSpaceById(state.selectedRoomId()).orElse(null);
            runOnUiThread(() -> display(state, room));
        });
        runOnUiThread(() -> {
            this.controller = controller;
            panels = new MapPanels(this, controller, campus);
            search.setOnClickListener(v -> panels.search());
            schedule.setOnClickListener(v -> panels.schedule());
            addFloor("Все", null, reset);
            for (var level : levels) {
                String id = level.id().value();
                addFloor(id, id, () -> controller.selectFloor(id));
            }
            display(MapUiState.EMPTY, null);
            hint.setText(levels.isEmpty() ? "Не удалось загрузить список этажей"
                : "Один палец — поворот   ·   Два — сдвиг и масштаб");
            if (!levels.isEmpty() && floors.getParent() == toolbar) hint.setVisibility(View.GONE);
        });
    }

    private void addFloor(String name, String id, Runnable action) {
        TextView item = button(name, () -> postRunnable(action));
        item.setTag(id);
        item.setContentDescription(id == null ? "Все этажи" : "Этаж " + id);
        item.setPadding(0, 0, 0, 0);
        LinearLayout.LayoutParams size = weighted(48);
        if (id != null) size.setMarginStart(dp(5));
        floors.addView(item, size);
    }

    private void display(MapUiState state, Space room) {
        selected = state.selectedFloorId() != null || state.selectedCategoryId() != null;
        for (int i = 0; i < floors.getChildCount(); i++) {
            TextView child = (TextView) floors.getChildAt(i);
            boolean active = Objects.equals(child.getTag(), state.selectedFloorId()) && state.selectedCategoryId() == null;
            child.setBackground(round(active ? ACCENT : SURFACE, 14));
            child.setTextColor(active ? BACKGROUND : WHITE);
            child.setSelected(active);
        }
        card.removeAllViews();
        boolean showCard = room != null || state.selectedCategoryId() != null;
        card.setVisibility(showCard ? View.VISIBLE : View.GONE);
        if (!showCard) return;

        LinearLayout heading = row();
        String title = room == null ? panels.categoryTitle(state)
            : room.displayName() + "  ·  Этаж " + state.selectedFloorId();
        TextView name = label(title, 18, WHITE);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        heading.addView(name, weighted(WRAP_CONTENT));
        if (room != null) {
            TextView lessons = button("Занятия", () -> panels.room(room));
            lessons.setTextColor(ACCENT);
            heading.addView(lessons);
        }
        TextView close = button("×", () -> postRunnable(controller::clearSelection));
        close.setContentDescription("Снять выделение");
        close.setTextSize(24);
        heading.addView(close);
        card.addView(heading);
        if (room != null && room.description() != null) {
            TextView description = label(room.description(), 14, MUTED);
            description.setMaxLines(3);
            card.addView(description);
        }
    }

    @Override
    public void onBackPressed() {
        if (selected) postRunnable(controller::clearSelection);
        else super.onBackPressed();
    }

    int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    LinearLayout.LayoutParams weighted(int height) {
        return new LinearLayout.LayoutParams(0, height < 0 ? height : dp(height), 1);
    }

    LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    LinearLayout row() {
        LinearLayout layout = new LinearLayout(this);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    GradientDrawable round(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    TextView label(String title, int size, int color) {
        TextView view = new TextView(this);
        view.setText(title);
        view.setTextColor(color);
        view.setTextSize(size);
        return view;
    }

    TextView button(String title, Runnable action) {
        TextView view = label(title, 15, WHITE);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(dp(48));
        view.setPadding(dp(13), 0, dp(13), 0);
        view.setBackground(round(SURFACE, 14));
        if (action != null) view.setOnClickListener(v -> action.run());
        return view;
    }
}
