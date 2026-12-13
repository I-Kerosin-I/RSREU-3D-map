package org.rsreu.map.android;

import android.app.Dialog;
import android.content.Intent;
import android.net.Uri;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import org.rsreu.map.application.usecase.FindRoomsUseCase;
import org.rsreu.map.content.InMemoryCampusRepository;
import org.rsreu.map.controller.MapController;
import org.rsreu.map.controller.MapUiState;
import org.rsreu.map.domain.campus.Campus;
import org.rsreu.map.domain.campus.Space;
import org.rsreu.map.schedule.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Consumer;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static org.rsreu.map.android.AndroidLauncher.*;

/** Каждый экран владеет своим списком. Запоздалый ответ сети не заменит новый экран. */
final class MapPanels {
    private final AndroidLauncher app;
    private final MapController controller;
    private final Campus campus;
    private final FindRoomsUseCase find;
    private final RsreuScheduleService service = new RsreuScheduleService();

    MapPanels(AndroidLauncher app, MapController controller, Campus campus) {
        this.app = app;
        this.controller = controller;
        this.campus = campus;
        find = new FindRoomsUseCase(new InMemoryCampusRepository(campus));
    }

    void search() {
        Panel panel = new Panel("Объекты");
        var types = new LinkedHashMap<String, String>();
        for (Space space : campus.getAllSpaces()) {
            if (space.edited()) types.put(space.objectType().id(), space.objectType().name());
        }
        panel.filter("Номер, название или описание", query -> {
            if (query.isBlank()) {
                types.forEach((id, name) -> panel.add(name, "Показать список", () -> category(id, name)));
            } else {
                for (Space space : find.findByQuery(query)) addSpace(panel, space);
            }
        });
    }

    private void category(String id, String name) {
        Panel panel = new Panel(name);
        panel.add("Выделить все на карте", null, () -> app.postRunnable(() -> controller.selectCategory(id, null)));
        var groups = new LinkedHashMap<String, String>();
        List<Space> spaces = find.findByType(id, null);
        for (Space space : spaces) {
            if (space.edited() && space.objectGroup() != null)
                groups.put(MapController.objectGroupId(space), space.objectGroup());
        }
        groups.forEach((group, label) -> panel.add(label, "Выделить на карте",
            () -> app.postRunnable(() -> controller.selectCategory(id, group))));
        for (Space space : spaces) if (space.edited()) addSpace(panel, space);
        panel.refresh();
    }

    String categoryTitle(MapUiState state) {
        var spaces = find.findByType(state.selectedCategoryId(), state.selectedSubcategoryId());
        if (spaces.isEmpty()) return "Объекты";
        Space first = spaces.get(0);
        String group = state.selectedSubcategoryId() == null ? "" : " · " + first.objectGroup();
        return first.objectType().name() + group + " (" + spaces.size() + ")";
    }

    private void addSpace(Panel panel, Space space) {
        panel.add(space.displayName() + "  ·  Этаж " + space.floorId().value(), space.description(),
            () -> app.postRunnable(() -> controller.selectObject(space)));
    }

    void schedule() {
        Panel panel = new Panel("Расписание");
        panel.add("По группе", null, () -> directory(ScheduleDirectory.GROUP));
        panel.add("По преподавателю", null, () -> directory(ScheduleDirectory.LECTURER));
        panel.add("По аудитории", "Выберите помещение на карте и нажмите «Занятия»", this::search);
        panel.refresh();
    }

    private void directory(ScheduleDirectory directory) {
        boolean group = directory == ScheduleDirectory.GROUP;
        Panel panel = new Panel(group ? "Группы" : "Преподаватели");
        panel.loading();
        service.fetchDirectoryAsync(directory, result -> app.runOnUiThread(() -> {
            if (!panel.dialog.isShowing()) return;
            if (result.error() != null) {
                panel.error(result.error(), group ? service.groupBrowserUrl() : service.lecturerBrowserUrl());
                return;
            }
            panel.filter(group ? "Номер группы" : "Фамилия", query -> {
                for (ScheduleOption option : result.options()) {
                    if (query.isBlank() || option.matches(query)) {
                        panel.add(option.label(), null, () -> {
                            Panel week = new Panel(option.label());
                            week.loading();
                            service.fetchSelectionAsync(directory, option, week::lessons);
                        });
                    }
                }
            });
        }));
    }

    void room(Space space) {
        Panel panel = new Panel(space.displayName());
        panel.loading();
        String number = space.displayName().trim().replaceFirst("^а\\.\\s*", "");
        service.fetchAsync(RsreuScheduleService.MAIN_BUILDING, number, panel::lessons);
    }

    private record Entry(String title, String subtitle, Runnable action) {}

    private final class Panel extends BaseAdapter {
        final Dialog dialog = new Dialog(app, android.R.style.Theme_Material_NoActionBar);
        final LinearLayout root = app.column();
        final ListView list = new ListView(app);
        final List<Entry> rows = new ArrayList<>();

        Panel(String title) {
            root.setBackgroundColor(BACKGROUND);
            root.setFitsSystemWindows(true);
            root.setPadding(app.dp(16), app.dp(12), app.dp(16), 0);
            LinearLayout header = app.row();
            header.addView(app.label(title, 21, WHITE), app.weighted(ViewGroup.LayoutParams.WRAP_CONTENT));
            header.addView(app.button("К карте", dialog::dismiss));
            root.addView(header);
            list.setAdapter(this);
            list.setOnItemClickListener((parent, view, index, id) -> {
                Runnable action = rows.get(index).action();
                if (action == null) return;
                dialog.dismiss();
                action.run();
            });
            root.addView(list, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
            dialog.setContentView(root);
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            dialog.show();
        }

        void filter(String hint, Consumer<String> fill) {
            EditText field = new EditText(app);
            field.setSingleLine();
            field.setHint(hint);
            field.setTextColor(WHITE);
            field.setHintTextColor(MUTED);
            field.setMinHeight(app.dp(56));
            root.addView(field, 1);
            field.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                public void onTextChanged(CharSequence s, int start, int before, int count) {}
                public void afterTextChanged(Editable s) {
                    rows.clear();
                    fill.accept(s.toString());
                    refresh();
                    list.setSelection(0);
                }
            });
            field.setText("");
            field.requestFocus();
            field.post(() -> {
                var insets = field.getWindowInsetsController();
                if (insets != null) insets.show(android.view.WindowInsets.Type.ime());
            });
        }

        void add(String title, String subtitle, Runnable action) {
            rows.add(new Entry(title, subtitle, action));
        }

        void refresh() {
            if (rows.isEmpty()) add("Ничего не найдено", null, null);
            notifyDataSetChanged();
        }

        void loading() {
            add("Загрузка…", null, null);
            refresh();
        }

        void error(String error, String url) {
            rows.clear();
            add("Не удалось получить расписание", error, null);
            add("Открыть rasp.rsreu.ru", null, () -> app.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))));
            refresh();
        }

        void lessons(ScheduleResult result) {
            app.runOnUiThread(() -> {
                if (!dialog.isShowing()) return;
                if (!result.isSuccess()) {
                    error(result.error(), result.url());
                    return;
                }
                if (result.lessons().isEmpty()) {
                    rows.clear();
                    add("На этой неделе занятий нет", null, null);
                    refresh();
                    return;
                }
                list.setOnItemClickListener(null);
                list.setDivider(null);
                list.setAdapter(new LessonCards(app, result.lessons(), campus, space -> {
                    dialog.dismiss();
                    app.postRunnable(() -> controller.selectObject(space));
                }));
            });
        }

        public int getCount() { return rows.size(); }
        public Entry getItem(int position) { return rows.get(position); }
        public long getItemId(int position) { return position; }
        public boolean areAllItemsEnabled() { return false; }
        public boolean isEnabled(int position) { return getItem(position).action() != null; }

        public View getView(int position, View recycled, ViewGroup parent) {
            Entry item = getItem(position);
            LinearLayout row = recycled == null ? app.column() : (LinearLayout) recycled;
            if (recycled == null) {
                row.setPadding(app.dp(6), app.dp(14), app.dp(6), app.dp(14));
                row.addView(app.label("", 17, WHITE));
                row.addView(app.label("", 14, MUTED));
            }
            TextView title = (TextView) row.getChildAt(0);
            title.setText(item.title());
            title.setTextColor(item.action() == null ? WHITE : ACCENT);
            TextView subtitle = (TextView) row.getChildAt(1);
            subtitle.setText(item.subtitle());
            subtitle.setVisibility(item.subtitle() == null ? View.GONE : View.VISIBLE);
            return row;
        }
    }
}
