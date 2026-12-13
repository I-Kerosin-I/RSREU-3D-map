package org.rsreu.map.android;

import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.rsreu.map.domain.campus.Campus;
import org.rsreu.map.domain.campus.Space;
import org.rsreu.map.schedule.ScheduleLesson;
import org.rsreu.map.schedule.ScheduleRoom;
import org.rsreu.map.schedule.ScheduleRoomResolver;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static org.rsreu.map.android.AndroidLauncher.*;

/** Одна строка списка на занятие, в том числе при нескольких аудиториях. */
final class LessonCards extends BaseAdapter {
    private final AndroidLauncher app;
    private final List<ScheduleLesson> lessons;
    private final Consumer<Space> select;
    private final Map<ScheduleRoom, Optional<Space>> rooms = new HashMap<>();

    LessonCards(AndroidLauncher app, List<ScheduleLesson> lessons, Campus campus, Consumer<Space> select) {
        this.app = app;
        this.lessons = lessons;
        this.select = select;
        var resolver = new ScheduleRoomResolver();
        for (var lesson : lessons) {
            for (var room : lesson.rooms()) rooms.computeIfAbsent(room, key -> resolver.find(campus, key));
        }
    }

    @Override public int getCount() { return lessons.size(); }
    @Override public ScheduleLesson getItem(int position) { return lessons.get(position); }
    @Override public long getItemId(int position) { return position; }
    @Override public boolean areAllItemsEnabled() { return false; }
    @Override public boolean isEnabled(int position) { return false; }

    @Override
    public View getView(int position, View recycled, ViewGroup parent) {
        Card card = recycled == null ? new Card() : (Card) recycled;
        ScheduleLesson lesson = getItem(position);
        boolean first = position == 0 || !lesson.dayTitle().equals(getItem(position - 1).dayTitle());
        card.bind(lesson, first);
        return card;
    }

    private final class Card extends LinearLayout {
        final TextView day = app.label("", 16, ACCENT);
        final TextView time = app.label("", 16, WHITE);
        final TextView badge = app.label("", 14, WHITE);
        final TextView subject = app.label("", 17, WHITE);
        final TextView details = app.label("", 14, MUTED);
        final HorizontalScrollView links = new HorizontalScrollView(app);
        final LinearLayout places = app.row();

        Card() {
            super(app);
            setOrientation(VERTICAL);
            setPadding(0, 0, 0, app.dp(10));
            day.setPadding(app.dp(2), app.dp(14), 0, app.dp(10));
            day.setAccessibilityHeading(true);
            addView(day);
            LinearLayout body = app.column();
            body.setBackground(app.round(SURFACE, 16));
            body.setPadding(app.dp(16), app.dp(14), app.dp(16), app.dp(12));
            addView(body);
            LinearLayout header = app.row();
            time.setTypeface(Typeface.DEFAULT_BOLD);
            header.addView(time, app.weighted(WRAP_CONTENT));
            badge.setTypeface(Typeface.DEFAULT_BOLD);
            badge.setPadding(app.dp(11), app.dp(4), app.dp(11), app.dp(4));
            header.addView(badge);
            body.addView(header);
            subject.setPadding(0, app.dp(7), 0, 0);
            body.addView(subject);
            details.setPadding(0, app.dp(4), 0, 0);
            body.addView(details);
            links.addView(places);
            body.addView(links);
        }

        void bind(ScheduleLesson lesson, boolean first) {
            day.setText(lesson.dayTitle());
            day.setVisibility(first && !lesson.dayTitle().isBlank() ? VISIBLE : GONE);
            time.setText(lesson.time());
            styleBadge(lesson.type());
            subject.setText(lesson.subject());
            details.setText(lesson.details());
            details.setVisibility(lesson.details() == null || lesson.details().isBlank() ? GONE : VISIBLE);
            places.removeAllViews();
            links.scrollTo(0, 0);
            links.setVisibility(lesson.rooms().isEmpty() ? GONE : VISIBLE);
            for (ScheduleRoom room : lesson.rooms()) {
                Space space = rooms.get(room).orElse(null);
                TextView link = app.label(space == null ? room.label() : "а. " + room.number() + "  →",
                    15, space == null ? MUTED : ACCENT);
                link.setGravity(Gravity.CENTER_VERTICAL);
                link.setMinHeight(app.dp(48));
                link.setPadding(0, 0, app.dp(18), 0);
                if (space != null) {
                    link.setContentDescription("Показать аудиторию " + room.number() + " на карте");
                    link.setOnClickListener(v -> select.accept(space));
                }
                places.addView(link);
            }
        }

        // Цвета типов с rasp.rsreu.ru адаптированы к тёмному фону карты.
        void styleBadge(String type) {
            if (type == null || type.isBlank()) {
                badge.setVisibility(GONE);
                return;
            }
            badge.setVisibility(VISIBLE);
            badge.setText(type);
            String key = type.strip().toLowerCase(Locale.ROOT);
            int color = key.startsWith("лек") ? 0xff7ddb8c
                : key.startsWith("лаб") ? 0xffd696ee
                : key.startsWith("упр") || key.startsWith("прак") ? 0xff8fbeff
                : key.startsWith("конс") ? 0xffffb280
                : key.startsWith("зач") ? 0xff69d9cb
                : key.startsWith("экз") ? 0xffff9898 : MUTED;
            badge.setTextColor(color);
            badge.setBackground(app.round((color & 0x00ffffff) | 0x28000000, 50));
        }
    }
}
