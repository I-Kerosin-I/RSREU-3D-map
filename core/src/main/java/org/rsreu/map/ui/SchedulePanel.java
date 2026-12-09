package org.rsreu.map.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Cell;
import com.badlogic.gdx.scenes.scene2d.ui.Container;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;

import org.rsreu.map.domain.campus.ObjectAttribute;
import org.rsreu.map.domain.campus.ObjectCatalog;
import org.rsreu.map.domain.campus.Space;
import org.rsreu.map.schedule.RsreuScheduleService;
import org.rsreu.map.schedule.ScheduleLesson;
import org.rsreu.map.schedule.ScheduleResult;
import org.rsreu.map.schedule.ScheduleSource;
import org.rsreu.map.schedule.ScheduleRoom;

import java.util.List;

/**
 * The right dock shows either the selected room's summary and classroom schedule,
 * or a group's schedule with classroom navigation. Lessons are grouped by day, each
 * lesson has an external time column and a colored type capsule, the
 * subject as the main text and the details (group, lecturer) as secondary
 * lines. Falls back to an error state and a browser link when the site is
 * unreachable or the room is not found.
 */
public final class SchedulePanel {

    private final UiTheme theme;
    private final ScheduleSource service;

    private final Table table;
    private final Table header;
    private final Label roomLabel;
    private final Table infoCard;
    private final Label infoDescription;
    private final Label infoMeta;
    private final Label statusLabel;
    private final Table lessons;
    private final ScrollPane lessonsScroll;
    private final TextButton browserButton;
    private final TextButton classroomTab;
    private final TextButton groupTab;
    private final TextField groupField;
    private final Table groupControls;
    private final Container<Table> groupSlot = new Container<Table>().fillX().minWidth(0);
    private final Container<Table> infoSlot = new Container<Table>().fillX().minWidth(0);
    private final Container<Label> statusSlot = new Container<Label>().fillX().minWidth(0);
    private java.util.function.Function<ScheduleRoom, Boolean> roomSelectionHandler = room -> false;
    private boolean groupMode;
    private boolean roomInitialized;
    private long requestVersion;
    private String requestedGroup = "";
    private ScheduleResult groupResult;
    private Cell<Actor> collapseCell;

    /** The room whose schedule was requested; guards stale async results. */
    private Space requestedRoom;
    private String lastUrl;

    public SchedulePanel(UiTheme theme, ScheduleSource service) {
        this.theme = theme;
        this.service = service;

        table = new Table();
        table.setBackground(theme.rightPanelBackground());
        table.pad(UiTheme.SPACE_M, UiTheme.SPACE_S, UiTheme.SPACE_M, UiTheme.SPACE_S);

        TextButton refreshButton = new TextButton("Обновить", theme.skin(), "compact");
        refreshButton.addListener(new ClickListener() {
            @Override
            public void clicked(com.badlogic.gdx.scenes.scene2d.InputEvent event, float x, float y) {
                refresh();
            }
        });

        header = new Table();
        Label title = new Label("Расписание", theme.skin(), "title");
        title.setEllipsis(true);
        header.add(title).left().growX().minWidth(0);
        header.add(refreshButton).right();

        classroomTab = modeButton("Аудитория", "schedule-mode-classroom", () -> setGroupMode(false));
        groupTab = modeButton("Группа", "schedule-mode-group", () -> setGroupMode(true));
        classroomTab.setChecked(true);
        Table modeTabs = new Table();
        modeTabs.add(classroomTab).growX().minWidth(0).height(32).padRight(UiTheme.SPACE_XS);
        modeTabs.add(groupTab).growX().minWidth(0).height(32);
        groupField = new TextField("", theme.skin());
        groupField.setName("schedule-group-number");
        groupField.setMessageText("Номер группы, например 645");
        groupField.setOnlyFontChars(false);
        groupField.setMaxLength(32);
        groupField.setFocusTraversal(false);
        groupField.setTextFieldListener((field, key) -> { if (key == '\r' || key == '\n') loadGroup(); });
        TextButton loadGroup = new TextButton("Показать", theme.skin(), "compact");
        loadGroup.setName("schedule-load-group");
        loadGroup.addListener(new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) { loadGroup(); }
        });
        groupControls = new Table();
        groupControls.add(groupField).growX().minWidth(0).height(32);
        groupControls.add(loadGroup).height(32).padLeft(UiTheme.SPACE_XS);

        roomLabel = new Label("", theme.skin(), "hint");
        roomLabel.setEllipsis(true);

        infoDescription = new Label("", theme.skin(), "secondary");
        infoDescription.setWrap(true);
        infoMeta = new Label("", theme.skin(), "hint");
        infoMeta.setWrap(true);
        infoCard = new Table();
        infoCard.setBackground(theme.cardBackground());
        infoCard.pad(UiTheme.SPACE_S, UiTheme.SPACE_M, UiTheme.SPACE_S, UiTheme.SPACE_M);
        infoCard.add(infoDescription).left().growX();
        infoCard.row();
        infoCard.add(infoMeta).left().growX().padTop(UiTheme.SPACE_XS);
        infoCard.setVisible(false);

        statusLabel = new Label("", theme.skin(), "hint");
        statusLabel.setName("schedule-status");
        statusLabel.setWrap(true);

        lessons = new Table().left().top().padLeft(UiTheme.SPACE_S);

        browserButton = new TextButton("В браузере", theme.skin(), "link");
        browserButton.addListener(new ClickListener() {
            @Override
            public void clicked(com.badlogic.gdx.scenes.scene2d.InputEvent event, float x, float y) {
                String url = lastUrl != null ? lastUrl : groupMode ? service.groupBrowserUrl() : service.browserUrl(RsreuScheduleService.MAIN_BUILDING);
                Gdx.app.getNet().openURI(url);
            }
        });

        lessonsScroll = new ContentScrollPane(lessons, theme.skin(), false);
        lessonsScroll.setFadeScrollBars(false);
        lessonsScroll.setScrollingDisabled(true, false);
        lessonsScroll.setScrollbarsOnTop(false);

        // The docked panel is opaque UI: presses on it must never drag the
        // camera behind it.
        table.addListener(new ClickListener() {
            @Override
            public boolean touchDown(com.badlogic.gdx.scenes.scene2d.InputEvent event,
                                     float x, float y, int pointer, int button) {
                return true;
            }
        });

        table.add(header).growX().minWidth(0);
        table.row();
        table.add(modeTabs).growX().minWidth(0).padTop(UiTheme.SPACE_S);
        table.row();
        table.add(groupSlot).growX().minWidth(0);
        table.row();
        table.add(roomLabel).left().growX().padTop(2f);
        table.row();
        table.add(infoSlot).left().growX().minWidth(0);
        table.row();
        table.add(statusSlot).left().growX().minWidth(0);
        table.row();
        table.add(lessonsScroll).grow().padTop(UiTheme.SPACE_S);
        table.row();
        table.add(browserButton).left().padTop(UiTheme.SPACE_XS);
    }

    public Actor getActor() {
        return table;
    }

    public void setRoomSelectionHandler(java.util.function.Function<ScheduleRoom, Boolean> handler) {
        roomSelectionHandler = handler == null ? room -> false : handler;
    }

    private TextButton modeButton(String text, String name, Runnable action) {
        var style = new TextButton.TextButtonStyle(theme.skin().get("compact", TextButton.TextButtonStyle.class));
        style.checked = theme.rowSelected();
        style.checkedFontColor = UiTheme.ACCENT;
        TextButton button = new TextButton(text, style);
        button.setName(name);
        button.setProgrammaticChangeEvents(false);
        button.addListener(new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) { action.run(); }
        });
        return button;
    }

    private void setGroupMode(boolean groupMode) {
        classroomTab.setChecked(!groupMode);
        groupTab.setChecked(groupMode);
        if (this.groupMode == groupMode) return;
        this.groupMode = groupMode;
        requestVersion++;
        groupSlot.setActor(groupMode ? groupControls : null);
        groupSlot.padTop(groupMode ? UiTheme.SPACE_S : 0f);
        fillInfoCard(null);
        lessons.clearChildren();
        setStatus("", UiTheme.TEXT_SECONDARY);
        if (groupMode) {
            lastUrl = service.groupBrowserUrl();
            if (groupResult != null) {
                roomLabel.setText("Группа " + requestedGroup + " · текущая неделя");
                render(null, groupResult);
            } else {
                roomLabel.setText("Введите номер группы и нажмите «Показать»");
            }
        } else {
            loadRoom(requestedRoom);
        }
    }

    private void loadGroup() {
        if (!groupMode) return;
        String number = groupField.getText().strip();
        if (number.isEmpty()) {
            setStatus("Введите номер группы", UiTheme.WARNING);
            return;
        }
        requestedGroup = number;
        groupResult = null;
        long version = ++requestVersion;
        lessons.clearChildren();
        fillInfoCard(null);
        roomLabel.setText("Группа " + number + " · текущая неделя");
        lastUrl = service.groupBrowserUrl();
        setStatus("Загрузка…", UiTheme.TEXT_SECONDARY);
        service.fetchGroupAsync(number, result -> {
            if (!groupMode || requestVersion != version) return;
            groupResult = result;
            render(null, result);
        });
    }

    /** Places the panel collapse toggle into the header, right of the refresh action. */
    public void setCollapseButton(Actor button) {
        if (collapseCell == null) {
            collapseCell = header.add(button).size(28f, 36f).fill().padLeft(UiTheme.SPACE_S);
        } else {
            collapseCell.setActor(button);
        }
    }

    public boolean isVisible() {
        return table.isVisible();
    }

    public void setVisible(boolean visible) {
        table.setVisible(visible);
        table.setTouchable(visible
            ? Touchable.enabled
            : Touchable.disabled);
    }

    /** Tracks the room selection; group mode keeps its current schedule and scroll position. */
    public void showForRoom(Space space) {
        if (groupMode) {
            requestedRoom = space;
            return;
        }
        if (roomInitialized && java.util.Objects.equals(space, requestedRoom)) return;
        loadRoom(space);
    }

    private void loadRoom(Space space) {
        roomInitialized = true;
        long version = ++requestVersion;
        roomLabel.setText("Выберите аудиторию, чтобы увидеть расписание");
        fillInfoCard(null);
        lessons.clearChildren();
        setStatus("", UiTheme.TEXT_SECONDARY);
        requestedRoom = space;
        lastUrl = null;

        if (space == null) {
            return;
        }
        roomLabel.setText(space.displayName());
        fillInfoCard(space);
        setStatus("Загрузка…", UiTheme.TEXT_SECONDARY);
        service.fetchAsync(RsreuScheduleService.MAIN_BUILDING, roomNumberOf(space), result -> {
            // Drop stale results: the user may have selected another room meanwhile.
            if (groupMode || requestVersion != version) {
                return;
            }
            render(space, result);
        });
    }

    /** Re-requests the schedule of the active classroom or group view. */
    public void refresh() {
        if (groupMode) loadGroup();
        else loadRoom(requestedRoom);
    }

    /** The room summary: description and the compact meta line. */
    private void fillInfoCard(Space space) {
        if (space == null) {
            infoCard.setVisible(false);
            infoSlot.setActor(null);
            infoSlot.padTop(0);
            return;
        }
        String description = space.description();
        boolean hasDescription = description != null && !description.isBlank();
        infoDescription.setText(hasDescription ? description : "");
        infoDescription.setVisible(hasDescription);

        StringBuilder meta = new StringBuilder("Этаж " + space.floorId().value());
        for (ObjectAttribute attribute : space.objectAttributes()) {
            if (attribute.kind() == ObjectAttribute.Kind.INTEGER
                && attribute.key().equals(ObjectCatalog.key(ObjectAttribute.SEATS))) {
                meta.append(" · мест: ").append(attribute.value());
            }
        }
        List<String> equipment = space.objectAttributes().stream()
            .filter(attribute -> attribute.kind() == ObjectAttribute.Kind.BOOLEAN && Boolean.TRUE.equals(attribute.value()))
            .map(ObjectAttribute::name).toList();
        if (!equipment.isEmpty()) {
            meta.append(" · ").append(String.join(", ", equipment));
        }
        infoMeta.setText(meta.toString());
        infoCard.setVisible(true);
        infoSlot.setActor(infoCard);
        infoSlot.padTop(UiTheme.SPACE_S);
    }

    private void setStatus(String text, com.badlogic.gdx.graphics.Color color) {
        statusLabel.setText(text);
        statusLabel.setColor(color);
        statusLabel.setVisible(!text.isEmpty());
        statusSlot.setActor(text.isEmpty() ? null : statusLabel);
        statusSlot.padTop(text.isEmpty() ? 0 : UiTheme.SPACE_S);
    }

    private void render(Space space, ScheduleResult result) {
        lastUrl = result.url();

        lessons.clearChildren();
        if (!result.isSuccess()) {
            setStatus(result.error(), UiTheme.ERROR);
            return;
        }

        List<ScheduleLesson> lessonsList = result.lessons();
        if (lessonsList.isEmpty()) {
            setStatus("Занятия не найдены", UiTheme.TEXT_SECONDARY);
            return;
        }
        setStatus("", UiTheme.TEXT_SECONDARY);

        String lastDay = null;
        for (ScheduleLesson lesson : lessonsList) {
            String day = dayTitle(lesson);
            if (!day.equals(lastDay)) {
                Label dayLabel = new Label(day, theme.skin(), "hint");
                lessons.add(dayLabel).left().growX()
                    .padTop(lastDay == null ? 0 : UiTheme.SPACE_M)
                    .padBottom(UiTheme.SPACE_XS);
                lessons.row();
                lastDay = day;
            }
            lessons.add(lessonRow(lesson)).left().growX().minWidth(0).padBottom(UiTheme.SPACE_S);
            lessons.row();
        }
    }

    /** «Понедельник · 16.11» — the site provides the weekday and the date,
     *  sometimes both in one cell. */
    private static String dayTitle(ScheduleLesson lesson) {
        String weekday = lesson.weekday() == null ? "" : lesson.weekday().trim();
        String date = lesson.date() == null ? "" : lesson.date().trim();
        if (!date.isEmpty() && weekday.contains(date)) {
            // The weekday cell carries the date itself: split them apart and
            // rejoin in a consistent order.
            String day = weekday.replace(date, " ").trim();
            return day.isEmpty() ? date : day + " · " + date;
        }
        if (weekday.isEmpty()) {
            return date;
        }
        return date.isEmpty() ? weekday : weekday + " · " + date;
    }

    /**
     * The time is outside the card, keeping the card's text column aligned and readable.
     */
    private Table lessonRow(ScheduleLesson lesson) {
        Table row = new Table();
        row.setName("lesson-row");
        Table time = new Table().top().right();
        time.setName("lesson-time");
        String[] times = lesson.time().split("\\s*[–—-]\\s*", 2);
        Label start = new Label(times[0].strip(), theme.skin(), "default");
        start.setAlignment(Align.right);
        time.add(start).right().row();
        if (times.length == 2) time.add(new Label(times[1].strip(), theme.skin(), "hint")).right();
        row.add(time).width(42).top().padTop(UiTheme.SPACE_S).padRight(UiTheme.SPACE_S);

        Table card = new Table();
        card.setName("lesson-card");
        card.setBackground(theme.cardBackground());
        card.pad(UiTheme.SPACE_S);
        card.left().top();

        if (lesson.type() != null && !lesson.type().isBlank()) {
            card.add(typeCapsule(lesson.type())).left().padBottom(UiTheme.SPACE_XS);
            card.row();
        }

        Label subject = new Label(lesson.subject(), theme.skin(), "default");
        subject.setWrap(true);
        card.add(subject).left().growX().minWidth(0);
        card.row();

        if (!lesson.details().isEmpty()) {
            Label details = new Label(lesson.details(), theme.skin(), "secondary");
            details.setWrap(true);
            card.add(details).left().growX().minWidth(0).padTop(UiTheme.SPACE_XS);
            card.row();
        }
        if (groupMode) {
            Table roomActions = new Table().left();
            for (ScheduleRoom room : lesson.rooms()) {
                TextButton roomButton = new TextButton(room.label(), theme.skin(), "compact");
                roomButton.getLabel().setEllipsis(true);
                roomButton.setName("schedule-room:" + room.building() + ":" + room.number());
                roomButton.addListener(new ClickListener() {
                    @Override public void clicked(InputEvent event, float x, float y) {
                        navigateTo(room);
                        event.stop();
                    }
                });
                roomActions.add(roomButton).left().growX().minWidth(0).height(28).padTop(UiTheme.SPACE_XS);
                roomActions.row();
            }
            if (lesson.rooms().isEmpty()) {
                Label noRoom = new Label("Аудитория не указана", theme.skin(), "hint");
                noRoom.setWrap(true);
                roomActions.add(noRoom).growX().minWidth(0).padTop(UiTheme.SPACE_XS);
            }
            card.add(roomActions).growX().minWidth(0).left();
            card.addListener(new ClickListener() {
                @Override public void clicked(InputEvent event, float x, float y) {
                    if (event.getTarget().isDescendantOf(roomActions)) return;
                    if (lesson.rooms().size() == 1) navigateTo(lesson.rooms().get(0));
                    else setStatus(lesson.rooms().isEmpty() ? "Для этой пары аудитория не указана"
                        : "Выберите одну из аудиторий под занятием", UiTheme.WARNING);
                }

                @Override public void enter(InputEvent event, float x, float y, int pointer, Actor fromActor) {
                    if (pointer == -1) card.setBackground(theme.rowHover());
                }

                @Override public void exit(InputEvent event, float x, float y, int pointer, Actor toActor) {
                    if (pointer == -1 && (toActor == null || !toActor.isDescendantOf(card))) card.setBackground(theme.cardBackground());
                }
            });
        }
        row.add(card).growX().minWidth(0).top();
        return row;
    }

    private void navigateTo(ScheduleRoom room) {
        if (Boolean.TRUE.equals(roomSelectionHandler.apply(room))) {
            setStatus("На карте: " + room.number() + " · " + room.buildingName(), UiTheme.TEXT_SECONDARY);
        } else {
            setStatus("Этой аудитории ещё нет на карте :(\n" + room.number() + " · " + room.buildingName(), UiTheme.WARNING);
        }
    }

    /** Color families match rasp.rsreu.ru; luminance is adapted to our dark panels. */
    private Table typeCapsule(String type) {
        String normalized = type.strip().toLowerCase(java.util.Locale.ROOT);
        Color background, foreground;
        if (normalized.startsWith("лек")) {
            background = new Color(0x1B952D33); foreground = new Color(0x7DDB8CFF);
        } else if (normalized.startsWith("лаб")) {
            background = new Color(0xC05FDD33); foreground = new Color(0xD696EEFF);
        } else if (normalized.startsWith("упр") || normalized.startsWith("прак")) {
            background = new Color(0x4386BB33); foreground = new Color(0x8FBEE5FF);
        } else if (normalized.startsWith("конс")) {
            background = new Color(0xFF712B33); foreground = new Color(0xFFB280FF);
        } else if (normalized.startsWith("зач")) {
            background = new Color(0x13A89A33); foreground = new Color(0x69D9CBFF);
        } else if (normalized.startsWith("экз")) {
            background = new Color(0xFF3E3E33); foreground = new Color(0xFF9898FF);
        } else {
            background = UiTheme.SELECTED_BG; foreground = UiTheme.TEXT;
        }
        var style = new Label.LabelStyle(theme.skin().get("hint", Label.LabelStyle.class));
        style.fontColor = foreground;
        Table capsule = new Table();
        capsule.setName("lesson-type");
        capsule.setBackground(theme.capsuleBackground(background));
        capsule.pad(3, 8, 3, 8);
        capsule.add(new Label(type, style));
        return capsule;
    }

    /** The room number as rasp.rsreu.ru knows it, e.g. "210" from "а.210". */
    private static String roomNumberOf(Space space) {
        String name = space.displayName().trim();
        if (name.startsWith("а.")) {
            return name.substring(2).trim();
        }
        return name;
    }
}
