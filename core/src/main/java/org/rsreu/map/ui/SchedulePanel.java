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
import org.rsreu.map.schedule.ScheduleDirectory;
import org.rsreu.map.schedule.ScheduleOption;

import java.util.List;

/**
 * Правая панель показывает сведения и расписание выбранной аудитории либо
 * расписание группы / преподавателя с переходом к аудиториям. Занятия сгруппированы
 * по дням; у каждого время вынесено в отдельный столбец, вид обозначен цветной
 * капсулой, дисциплина — основным текстом, а подробности (группа, преподаватель) —
 * вторичными строками. При недоступности сайта или отсутствии аудитории показывает
 * ошибку и ссылку для открытия в браузере.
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
    private final TextButton lecturerTab;
    private final SearchDropdown groupPicker;
    private final SearchDropdown lecturerPicker;
    private enum Mode { CLASSROOM, GROUP, LECTURER }
    private Mode mode = Mode.CLASSROOM;
    private final java.util.Map<Mode, Table> lookupControls = new java.util.EnumMap<>(Mode.class);
    private final java.util.Map<Mode, ScheduleResult> lookupResults = new java.util.EnumMap<>(Mode.class);
    private final java.util.Map<Mode, ScheduleOption> requestedOptions = new java.util.EnumMap<>(Mode.class);
    private final java.util.Set<Mode> loadingDirectories = java.util.EnumSet.noneOf(Mode.class);
    private final Container<Table> lookupSlot = new Container<Table>().fillX().minWidth(0);
    private final Container<Table> infoSlot = new Container<Table>().fillX().minWidth(0);
    private final Container<Label> statusSlot = new Container<Label>().fillX().minWidth(0);
    private java.util.function.Function<ScheduleRoom, Boolean> roomSelectionHandler = room -> false;
    private boolean roomInitialized;
    private long requestVersion;
    private Cell<Actor> collapseCell;

    /** Аудитория, для которой запрошено расписание; защищает от устаревших асинхронных результатов. */
    private Space requestedRoom;
    private String lastUrl;

    public SchedulePanel(UiTheme theme, ScheduleSource service) {
        this.theme = theme;
        this.service = service;

        table = new Table() {
            @Override public void act(float delta) {
                super.act(delta);
                groupPicker.updatePopup();
                lecturerPicker.updatePopup();
            }
        };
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

        classroomTab = modeButton("Аудитория", "schedule-mode-classroom", () -> setMode(Mode.CLASSROOM));
        groupTab = modeButton("Группа", "schedule-mode-group", () -> setMode(Mode.GROUP));
        lecturerTab = modeButton("Преподаватель", "schedule-mode-lecturer", () -> setMode(Mode.LECTURER));
        classroomTab.setChecked(true);
        Table modeTabs = new Table();
        modeTabs.add(classroomTab).growX().minWidth(0).height(32).padRight(UiTheme.SPACE_XS);
        modeTabs.add(groupTab).growX().minWidth(0).height(32).padRight(UiTheme.SPACE_XS);
        modeTabs.add(lecturerTab).growX().minWidth(0).height(32);
        groupPicker = new SearchDropdown(theme, "schedule-group-number", "Найти группу…", option -> loadSelection(Mode.GROUP, option));
        lecturerPicker = new SearchDropdown(theme, "schedule-lecturer-name", "Найти преподавателя…", option -> loadSelection(Mode.LECTURER, option));
        lookupControls.put(Mode.GROUP, lookupControls(Mode.GROUP, groupPicker));
        lookupControls.put(Mode.LECTURER, lookupControls(Mode.LECTURER, lecturerPicker));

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
                String url = lastUrl != null ? lastUrl : mode == Mode.CLASSROOM
                    ? service.browserUrl(RsreuScheduleService.MAIN_BUILDING) : lookupUrl(mode);
                Gdx.app.getNet().openURI(url);
            }
        });

        lessonsScroll = new ContentScrollPane(lessons, theme.skin(), false);
        lessonsScroll.setFadeScrollBars(false);
        lessonsScroll.setScrollingDisabled(true, false);
        lessonsScroll.setScrollbarsOnTop(false);

        // Закреплённая панель — непрозрачный интерфейс: нажатия на неё
        // не должны перетаскивать камеру за ней.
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
        table.add(lookupSlot).growX().minWidth(0);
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
        button.getLabel().setEllipsis(true);
        button.getLabelCell().minWidth(0);
        button.setProgrammaticChangeEvents(false);
        button.addListener(new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) { action.run(); }
        });
        return button;
    }

    private Table lookupControls(Mode mode, SearchDropdown picker) {
        TextButton load = new TextButton("Показать", theme.skin(), "compact");
        load.setName(mode == Mode.GROUP ? "schedule-load-group" : "schedule-load-lecturer");
        load.addListener(new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) { loadCurrent(); }
        });
        Table controls = new Table();
        controls.add(picker).growX().minWidth(0).height(32);
        controls.add(load).height(32).padLeft(UiTheme.SPACE_XS);
        return controls;
    }

    private SearchDropdown picker(Mode mode) { return mode == Mode.GROUP ? groupPicker : lecturerPicker; }
    private ScheduleDirectory directory(Mode mode) { return mode == Mode.GROUP ? ScheduleDirectory.GROUP : ScheduleDirectory.LECTURER; }
    private String lookupUrl(Mode mode) { return mode == Mode.GROUP ? service.groupBrowserUrl() : service.lecturerBrowserUrl(); }
    private String lookupTitle(Mode mode, ScheduleOption option) {
        return (mode == Mode.GROUP ? "Группа " : "") + option.label() + " · текущая неделя";
    }

    private void ensureDirectory(Mode target) {
        SearchDropdown picker = picker(target);
        if (picker.isReady() || !loadingDirectories.add(target)) return;
        picker.setLoading();
        service.fetchDirectoryAsync(directory(target), result -> {
            loadingDirectories.remove(target);
            if (result.error() != null) {
                picker.setError(result.error());
                if (mode == target) setStatus(result.error(), UiTheme.ERROR);
            } else {
                picker.setOptions(result.options());
                if (mode == target && statusLabel.getText().toString().equals("Загрузка списка…")) setStatus("", UiTheme.TEXT_SECONDARY);
            }
        });
    }

    private void setMode(Mode mode) {
        classroomTab.setChecked(mode == Mode.CLASSROOM);
        groupTab.setChecked(mode == Mode.GROUP);
        lecturerTab.setChecked(mode == Mode.LECTURER);
        if (this.mode == mode) {
            if (mode != Mode.CLASSROOM) ensureDirectory(mode);
            return;
        }
        groupPicker.hidePopup();
        lecturerPicker.hidePopup();
        this.mode = mode;
        requestVersion++;
        lookupSlot.setActor(mode == Mode.CLASSROOM ? null : lookupControls.get(mode));
        lookupSlot.padTop(mode == Mode.CLASSROOM ? 0f : UiTheme.SPACE_S);
        fillInfoCard(null);
        lessons.clearChildren();
        setStatus("", UiTheme.TEXT_SECONDARY);
        if (mode == Mode.CLASSROOM) {
            loadRoom(requestedRoom);
        } else {
            lastUrl = lookupUrl(mode);
            ensureDirectory(mode);
            if (lookupResults.containsKey(mode)) {
                roomLabel.setText(lookupTitle(mode, requestedOptions.get(mode)));
                render(null, lookupResults.get(mode));
            } else {
                roomLabel.setText(mode == Mode.GROUP ? "Выберите группу из списка" : "Выберите преподавателя из списка");
                if (!picker(mode).isReady()) setStatus(picker(mode).error() == null ? "Загрузка списка…" : picker(mode).error(), UiTheme.TEXT_SECONDARY);
            }
        }
    }

    private void loadCurrent() {
        if (mode == Mode.CLASSROOM) return;
        SearchDropdown picker = picker(mode);
        if (!picker.isReady()) {
            ensureDirectory(mode);
            setStatus(picker.error() == null ? "Загрузка списка…" : picker.error(), picker.error() == null ? UiTheme.TEXT_SECONDARY : UiTheme.ERROR);
            return;
        }
        ScheduleOption option = picker.resolveSelection();
        if (option == null) {
            setStatus(mode == Mode.GROUP ? "Выберите группу из списка" : "Выберите преподавателя из списка", UiTheme.WARNING);
            picker.showPopup();
            return;
        }
        picker.hidePopup();
        loadSelection(mode, option);
    }

    private void loadSelection(Mode target, ScheduleOption option) {
        if (mode != target) return;
        requestedOptions.put(target, option);
        lookupResults.remove(target);
        long version = ++requestVersion;
        lessons.clearChildren();
        fillInfoCard(null);
        roomLabel.setText(lookupTitle(target, option));
        lastUrl = lookupUrl(target);
        setStatus("Загрузка…", UiTheme.TEXT_SECONDARY);
        service.fetchSelectionAsync(directory(target), option, result -> {
            if (mode != target || requestVersion != version) return;
            lookupResults.put(target, result);
            render(null, result);
        });
    }

    /** Размещает кнопку сворачивания в заголовке справа от обновления. */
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
        if (!visible) {
            groupPicker.hidePopup(); lecturerPicker.hidePopup();
            var stage = table.getStage();
            if (stage != null && stage.getKeyboardFocus() != null && stage.getKeyboardFocus().isDescendantOf(table)) {
                stage.setKeyboardFocus(null);
            }
        }
        table.setVisible(visible);
        table.setTouchable(visible
            ? Touchable.enabled
            : Touchable.disabled);
    }

    /** Отслеживает выбор аудитории; режим группы сохраняет текущее расписание и положение прокрутки. */
    public void showForRoom(Space space) {
        if (mode != Mode.CLASSROOM) {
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
            // Отбрасываем устаревшие результаты: пользователь мог уже выбрать другую аудиторию.
            if (mode != Mode.CLASSROOM || requestVersion != version) {
                return;
            }
            render(space, result);
        });
    }

    /** Повторно запрашивает расписание активного режима аудитории или группы. */
    public void refresh() {
        if (mode != Mode.CLASSROOM) loadCurrent();
        else loadRoom(requestedRoom);
    }

    /** Сведения об аудитории: описание и компактная строка метаданных. */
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

    /**
     * «Понедельник · 16.11» — сайт предоставляет день недели и дату,
     * иногда в одной ячейке.
     */
    private static String dayTitle(ScheduleLesson lesson) {
        String weekday = lesson.weekday() == null ? "" : lesson.weekday().trim();
        String date = lesson.date() == null ? "" : lesson.date().trim();
        if (!date.isEmpty() && weekday.contains(date)) {
            // Ячейка дня недели содержит и дату: разделяем их
            // и соединяем в едином порядке.
            String day = weekday.replace(date, " ").trim();
            return day.isEmpty() ? date : day + " · " + date;
        }
        if (weekday.isEmpty()) {
            return date;
        }
        return date.isEmpty() ? weekday : weekday + " · " + date;
    }

    /**
     * Время вынесено за карточку, чтобы текстовый столбец оставался выровненным и читаемым.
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
        if (mode != Mode.CLASSROOM) {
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

    /** Цветовые группы соответствуют rasp.rsreu.ru; яркость адаптирована к нашим тёмным панелям. */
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

    /** Номер аудитории в формате rasp.rsreu.ru, например "210" из "а.210". */
    private static String roomNumberOf(Space space) {
        String name = space.displayName().trim();
        if (name.startsWith("а.")) {
            return name.substring(2).trim();
        }
        return name;
    }
}
