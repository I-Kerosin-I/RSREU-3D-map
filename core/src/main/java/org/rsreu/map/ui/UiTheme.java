package org.rsreu.map.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.NinePatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import com.badlogic.gdx.scenes.scene2d.ui.Button;
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.List;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.ui.Tree;
import com.badlogic.gdx.scenes.scene2d.ui.Window;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.badlogic.gdx.utils.Disposable;

/**
 * Единая система оформления интерфейса: палитра, шкала типографики, отступы,
 * радиусы, генерируемые шрифты с кириллицей (встроенный PT Sans), общие изображения
 * и стили виджетов. Все виджеты получают оформление отсюда, поэтому визуальный
 * дизайн можно менять, не затрагивая логику интерфейса.
 * <p>
 * Оформление следует «техническому минимализму»: спокойная тёмная нейтральная
 * основа, один холодный синий акцент для интерактивных и выбранных состояний,
 * плоские поверхности, разделённые тонкими границами вместо теней.
 */
public final class UiTheme implements Disposable {

    // === Палитра. ===
    /** Фон области 3D-сцены; также основа всплывающих подсказок. */
    public static final Color APP_BG = new Color(0x171B24FF);
    /** Полосы интерфейса, закреплённые панели и всплывающие элементы. */
    public static final Color PANEL_BG = new Color(0x202633FF);
    /** Вложенные поверхности: поля, кнопки, карточки. */
    public static final Color SURFACE = new Color(0x282F3DFF);
    /** Подсветка интерактивных элементов при наведении. */
    public static final Color SURFACE_HOVER = new Color(0x303949FF);
    /** Тонкие границы и разделители. */
    public static final Color BORDER = new Color(0x343D4DFF);
    public static final Color TEXT = new Color(0xE2E8F0FF);
    public static final Color TEXT_SECONDARY = new Color(0x929DB0FF);
    public static final Color TEXT_DISABLED = new Color(0x667286FF);
    /** Единый акцент для взаимодействия, выбора и фокуса; не для украшения. */
    public static final Color ACCENT = new Color(0x4EA1FFFF);
    public static final Color ACCENT_HOVER = new Color(0x69B0FFFF);
    /** Фон выбранных строк: приглушённый акцент вместо яркой заливки. */
    public static final Color SELECTED_BG = new Color(0x2D435EFF);
    public static final Color SUCCESS = new Color(0x65C59BFF);
    public static final Color WARNING = new Color(0xE5B567FF);
    public static final Color ERROR = new Color(0xE57878FF);
    private static final Color SCROLL_KNOB = new Color(0x46536BFF);
    private static final Color TOOLTIP_BG = new Color(0x1A2029F2);

    // === Значения отступов (пиксели): 4 — минимальный, 8 — для тесно связанных элементов,
    // 12 — компактный внутренний, 16 — основной внутренний, 24 — между разделами. ===
    public static final float SPACE_XS = 4f;
    public static final float SPACE_S = 8f;
    public static final float SPACE_M = 12f;
    public static final float SPACE_L = 16f;
    public static final float SPACE_XL = 24f;

    // === Значения радиусов углов: 4 — мелкие элементы, 6 — кнопки и поля,
    // 8 — карточки и панели. ===
    public static final int RADIUS_S = 4;
    public static final int RADIUS_M = 6;
    public static final int RADIUS_L = 8;

    /** Общая высота однострочных элементов управления: полей и кнопок. */
    public static final float CONTROL_H = 32f;

    /** Готовые варианты оборудования, предлагаемые редактором аудиторий в виде флажков. */
    public static final java.util.List<String> EQUIPMENT_PRESETS =
        java.util.List.of("Компьютеры", "Проектор", "Интерактивная доска", "Лабораторные стенды");

    /** Стандартный набор ASCII из FreeTypeFontGenerator с русскими символами и знаками. */
    private static final String CHARACTERS = FreeTypeFontGenerator.DEFAULT_CHARS
        + "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯ"
        + "абвгдеёжзийклмнопрстуфхцчшщъыьэюя«»—–…№‹›·×";

    private final Skin skin;
    private final BitmapFont titleFont;      // 16, жирный: заголовки окон / панелей
    private final BitmapFont headingFont;    // 14, жирный: заголовки разделов, категории дерева
    private final BitmapFont defaultFont;    // 14, обычный: основной текст
    private final BitmapFont secondaryFont;  // 13, обычный: вторичные сведения
    private final BitmapFont smallFont;      // 12, обычный: подписи, состояние, подсказки

    private final Drawable tooltipBackground;
    private final Drawable popupBackground;
    private final Drawable cardBackground;
    private final java.util.Map<Integer, Drawable> capsuleBackgrounds = new java.util.HashMap<>();
    private final Drawable rowIdle;
    private final Drawable rowHover;
    private final Drawable rowSelected;
    private final Drawable fieldBackground;
    private final Drawable fieldBackgroundFocused;
    private final Drawable panelBackground;
    private final Drawable menuBarBackground;
    private final Drawable statusBarBackground;
    private final Drawable leftPanelBackground;
    private final Drawable rightPanelBackground;

    public UiTheme() {
        titleFont = createFont("assets/fonts/PTSans-Bold.ttf", 16);
        headingFont = createFont("assets/fonts/PTSans-Bold.ttf", 14);
        defaultFont = createFont("assets/fonts/PTSans-Regular.ttf", 14);
        secondaryFont = createFont("assets/fonts/PTSans-Regular.ttf", 13);
        smallFont = createFont("assets/fonts/PTSans-Regular.ttf", 12);

        skin = new Skin();
        skin.add("title", titleFont);
        skin.add("heading", headingFont);
        skin.add("regular", defaultFont);
        skin.add("secondary", secondaryFont);
        skin.add("small", smallFont);

        skin.add("white", new Texture(makeFlatPixmap(Color.WHITE)));

        tooltipBackground = roundedBordered(TOOLTIP_BG, BORDER, RADIUS_M);
        skin.add("tooltip_bg", tooltipBackground);
        popupBackground = roundedBordered(PANEL_BG, BORDER, RADIUS_M);
        skin.add("popup_bg", popupBackground);
        cardBackground = rounded(SURFACE, RADIUS_L);
        skin.add("card_bg", cardBackground);
        rowIdle = roundedPadded(new Color(0, 0, 0, 0), RADIUS_S, SPACE_S, SPACE_XS);
        skin.add("row_idle", rowIdle);
        rowHover = roundedPadded(SURFACE_HOVER, RADIUS_S, SPACE_S, SPACE_XS);
        skin.add("row_hover", rowHover);
        rowSelected = roundedBorderedPadded(SELECTED_BG, ACCENT, RADIUS_S, SPACE_S, SPACE_XS);
        skin.add("row_selected", rowSelected);
        fieldBackground = roundedBordered(SURFACE, BORDER, RADIUS_M);
        skin.add("field_bg", fieldBackground);
        fieldBackgroundFocused = roundedBordered(SURFACE_HOVER, ACCENT, RADIUS_M);
        skin.add("field_bg_focused", fieldBackgroundFocused);

        // Полосы интерфейса: непрозрачные тёмные, с прямыми углами и тонкой границей
        // со стороны рабочей области 3D-сцены.
        panelBackground = flat(PANEL_BG);
        menuBarBackground = edgePanel(PANEL_BG, false, false, false, true);
        statusBarBackground = edgePanel(PANEL_BG, false, false, true, false);
        leftPanelBackground = edgePanel(PANEL_BG, false, true, false, false);
        rightPanelBackground = edgePanel(PANEL_BG, true, false, false, false);

        addStyles();
    }

    public Skin skin() {
        return skin;
    }

    /** Простая непрозрачная заливка панели без границы. */
    public Drawable panelBackground() {
        return panelBackground;
    }

    /** Полоса меню: заливка панели с тонкой нижней границей. */
    public Drawable menuBarBackground() {
        return menuBarBackground;
    }

    /** Полоса состояния: заливка панели с тонкой верхней границей. */
    public Drawable statusBarBackground() {
        return statusBarBackground;
    }

    /** Левая закреплённая панель: заливка с тонкой правой границей. */
    public Drawable leftPanelBackground() {
        return leftPanelBackground;
    }

    /** Правая закреплённая панель: заливка с тонкой левой границей. */
    public Drawable rightPanelBackground() {
        return rightPanelBackground;
    }

    /** Фон контекстного меню и выпадающих списков. */
    public Drawable popupBackground() {
        return popupBackground;
    }

    /** Круглый индикатор взаимоисключающих режимов. */
    public Drawable menuRadio(boolean selected) {
        return skin.getDrawable(selected ? "radio-on" : "radio-off");
    }

    /** Флажок видимости панели совпадает с флажками редактора. */
    public Drawable menuCheck(boolean checked) {
        var style = skin.get(CheckBox.CheckBoxStyle.class);
        return checked ? style.checkboxOn : style.checkboxOff;
    }

    /** Скруглённый фон с рамкой для подсказки при наведении. */
    public Drawable tooltipBackground() {
        return tooltipBackground;
    }

    /** Скруглённая поверхность компактной информационной карточки (занятия расписания и т. п.). */
    public Drawable cardBackground() {
        return cardBackground;
    }

    /** Кешированные поверхности капсул; принадлежат набору оформления и освобождаются вместе с ним. */
    public Drawable capsuleBackground(Color color) {
        return capsuleBackgrounds.computeIfAbsent(color.toIntBits(), key -> rounded(color, 10));
    }

    /** Прозрачное исходное состояние с теми же размерами, что при наведении и выборе. */
    public Drawable rowIdle() {
        return rowIdle;
    }

    /** Скруглённая подсветка строки дерева / списка при наведении. */
    public Drawable rowHover() {
        return rowHover;
    }

    /** Скруглённая подсветка выбранной строки. */
    public Drawable rowSelected() {
        return rowSelected;
    }

    /** Скруглённый фон поля с рамкой; вариант с фокусом имеет акцентный контур. */
    public Drawable fieldBackground() {
        return fieldBackground;
    }

    public Drawable fieldBackgroundFocused() {
        return fieldBackgroundFocused;
    }

    /** Простое изображение 1×1, окрашенное указанным цветом. */
    public Drawable flat(Color color) {
        Texture white = skin.get("white", Texture.class);
        return new TextureRegionDrawable(new TextureRegion(white)).tint(color);
    }

    /**
     * Плоская прямоугольная заливка, отступы которой расширяют область подсветки
     * за пределы текста: стандартный вид пункта строки меню. Отступы находятся
     * внутри изображения, поэтому подсветки соседних пунктов примыкают друг к другу.
     * Отступы нужно задать в NinePatch до копирования в изображение:
     * его собственные поля отступов повторно не читаются из NinePatch.
     */
    private Drawable flatPadded(Color color, float padX, float padY) {
        Pixmap pixmap = makeFlatPixmap(color);
        Texture texture = new Texture(pixmap);
        pixmap.dispose();
        skin.add("flat_" + Integer.toHexString(color.toIntBits()) + "_" + Math.round(padX) + "_" + Math.round(padY), texture);
        NinePatch patch = new NinePatch(texture, 0, 0, 0, 0);
        patch.setPadding(Math.round(padX), Math.round(padX), Math.round(padY), Math.round(padY));
        return new NinePatchDrawable(patch);
    }

    private void addStyles() {
        // Уровни текста: заголовок 16 жирный → подзаголовок 14 жирный → основной 14 →
        // вторичный 13 → мелкий 12.
        skin.add("default", new Label.LabelStyle(defaultFont, TEXT));
        skin.add("title", new Label.LabelStyle(titleFont, TEXT));
        skin.add("heading", new Label.LabelStyle(headingFont, TEXT));
        skin.add("secondary", new Label.LabelStyle(secondaryFont, TEXT_SECONDARY));
        // Подкатегории дерева: вторичный размер, но основной цвет текста.
        skin.add("tree-sub", new Label.LabelStyle(secondaryFont, TEXT));
        skin.add("hint", new Label.LabelStyle(smallFont, TEXT_SECONDARY));
        skin.add("caption", new Label.LabelStyle(smallFont, TEXT_DISABLED));
        skin.add("accent", new Label.LabelStyle(defaultFont, ACCENT));
        skin.add("error", new Label.LabelStyle(smallFont, ERROR));

        // Поля ввода: скруглённая поверхность с рамкой; при фокусе контур становится
        // акцентным. Прозрачный вариант с отступами используется полем поиска,
        // рамка которого принадлежит окружающему составному элементу.
        TextField.TextFieldStyle field = new TextField.TextFieldStyle();
        field.font = defaultFont;
        field.fontColor = TEXT;
        field.messageFont = smallFont;
        field.messageFontColor = TEXT_DISABLED;
        field.background = roundedBorderedPadded(SURFACE, BORDER, RADIUS_M, SPACE_M + 2, SPACE_S);
        field.focusedBackground = roundedBorderedPadded(SURFACE_HOVER, ACCENT, RADIUS_M, SPACE_M + 2, SPACE_S);
        field.cursor = flat(TEXT);
        field.selection = flat(new Color(ACCENT.r, ACCENT.g, ACCENT.b, 0.35f));
        skin.add("default", field);
        skin.add("field", field);

        TextField.TextFieldStyle bare = new TextField.TextFieldStyle(field);
        bare.background = flatPadded(new Color(0, 0, 0, 0), SPACE_M + 2, SPACE_S);
        bare.focusedBackground = bare.background;
        skin.add("bare", bare);

        // Кнопки команд: поверхность с рамкой; наведение осветляет, нажатие затемняет
        // до фона выбора. checked остаётся null: Button переключает этот флаг
        // при каждом щелчке, и изображение выбранного состояния оставляло бы
        // кнопку подсвеченной до повторного щелчка.
        TextButton.TextButtonStyle button = new TextButton.TextButtonStyle();
        button.font = defaultFont;
        button.fontColor = TEXT;
        button.up = roundedBorderedPadded(SURFACE, BORDER, RADIUS_M, SPACE_M, SPACE_S);
        button.over = roundedBorderedPadded(SURFACE_HOVER, BORDER, RADIUS_M, SPACE_M, SPACE_S);
        button.down = roundedPadded(SELECTED_BG, RADIUS_M, SPACE_M, SPACE_S);
        skin.add("default", button);

        // Основное действие диалога (например, «Сохранить»): акцентная заливка.
        TextButton.TextButtonStyle primary = new TextButton.TextButtonStyle();
        primary.font = defaultFont;
        primary.fontColor = TEXT;
        primary.up = roundedPadded(ACCENT, RADIUS_M, SPACE_M, SPACE_S);
        primary.over = roundedPadded(ACCENT_HOVER, RADIUS_M, SPACE_M, SPACE_S);
        primary.down = roundedPadded(SELECTED_BG, RADIUS_M, SPACE_M, SPACE_S);
        skin.add("primary", primary);

        // Компактное действие внутри панели («Обновить», «+ атрибут»): мелкий, сдержанный текст.
        TextButton.TextButtonStyle compact = new TextButton.TextButtonStyle();
        compact.font = smallFont;
        compact.fontColor = TEXT_SECONDARY;
        compact.up = roundedPadded(SURFACE, RADIUS_S, SPACE_S, SPACE_XS);
        compact.over = roundedPadded(SURFACE_HOVER, RADIUS_S, SPACE_S, SPACE_XS);
        compact.down = roundedPadded(SELECTED_BG, RADIUS_S, SPACE_S, SPACE_XS);
        skin.add("compact", compact);

        // Сдержанная ссылка внизу («В браузере»): прозрачна до наведения.
        TextButton.TextButtonStyle link = new TextButton.TextButtonStyle();
        link.font = smallFont;
        link.fontColor = TEXT_SECONDARY;
        link.up = flatPadded(new Color(0, 0, 0, 0), SPACE_S, SPACE_XS);
        link.over = flatPadded(SURFACE_HOVER, SPACE_S, SPACE_XS);
        link.down = flatPadded(SELECTED_BG, SPACE_S, SPACE_XS);
        skin.add("link", link);

        // Элементы верхней панели и строки всплывающего меню: простой текст с плоской
        // нейтральной подсветкой, выходящей за текст на фиксированный отступ.
        // Все состояния имеют одинаковые отступы, поэтому размеры не меняются
        // при наведении, а соседние подсветки примыкают друг к другу,
        // создавая стандартный вид строки меню.
        int menuPadX = 10;
        int menuPadY = 4;
        Drawable menuUp = flatPadded(new Color(0, 0, 0, 0), menuPadX, menuPadY);
        Drawable menuHover = flatPadded(SURFACE_HOVER, menuPadX, menuPadY);

        TextButton.TextButtonStyle menuItem = new TextButton.TextButtonStyle();
        menuItem.font = defaultFont;
        menuItem.fontColor = TEXT;
        menuItem.up = menuUp;
        menuItem.over = menuHover;
        menuItem.down = menuHover;
        skin.add("menu-item", menuItem);

        Button.ButtonStyle panelToggle = new Button.ButtonStyle();
        panelToggle.up = rounded(SURFACE, RADIUS_M);
        panelToggle.over = rounded(SURFACE_HOVER, RADIUS_M);
        panelToggle.down = rounded(SELECTED_BG, RADIUS_M);
        skin.add("panel-toggle", panelToggle);
        skin.add("panel-chevron-left", panelChevron(false), Drawable.class);
        skin.add("panel-chevron-right", panelChevron(true), Drawable.class);
        skin.add("icon-search", searchIcon(), Drawable.class);
        skin.add("radio-on", radioPixmap(true), Drawable.class);
        skin.add("radio-off", radioPixmap(false), Drawable.class);

        CheckBox.CheckBoxStyle checkBox = new CheckBox.CheckBoxStyle();
        checkBox.font = defaultFont;
        checkBox.fontColor = TEXT;
        checkBox.checkboxOff = checkBoxPixmap(false);
        checkBox.checkboxOn = checkBoxPixmap(true);
        skin.add("default", checkBox);

        // Общий стиль прокрутки для панелей и выпадающего списка выбора.
        // Рисуется только сдержанный ползунок, без дорожки и стрелок.
        ScrollPane.ScrollPaneStyle scroll = new ScrollPane.ScrollPaneStyle();
        scroll.vScrollKnob = flatMinSize(SCROLL_KNOB, 6);
        scroll.hScrollKnob = flatMinSize(SCROLL_KNOB, 6);
        skin.add("default", scroll);

        List.ListStyle list = new List.ListStyle(defaultFont, TEXT, TEXT, null);
        list.selection = roundedPadded(SELECTED_BG, RADIUS_S, SPACE_S, SPACE_XS);
        list.background = popupBackground;
        skin.add("default", list);

        SelectBox.SelectBoxStyle selectBox = new SelectBox.SelectBoxStyle();
        selectBox.font = defaultFont;
        selectBox.fontColor = TEXT;
        selectBox.background = fieldBackground;
        selectBox.backgroundOver = fieldBackgroundFocused;
        selectBox.backgroundOpen = fieldBackgroundFocused;
        selectBox.scrollStyle = scroll;
        selectBox.listStyle = list;
        skin.add("default", selectBox);

        Window.WindowStyle window = new Window.WindowStyle();
        window.titleFont = titleFont;
        window.titleFontColor = TEXT;
        NinePatch windowPatch = roundedBordered(PANEL_BG, BORDER, RADIUS_L).getPatch();
        // Заголовок находится в полосе верхнего отступа фона окна.
        windowPatch.setPadding(SPACE_L, SPACE_L, 32, SPACE_L);
        window.background = new NinePatchDrawable(windowPatch);
        skin.add("default", window);

        Tree.TreeStyle tree = new Tree.TreeStyle();
        // Свёрнутые / развёрнутые поддеревья обозначаются маленькой стрелкой
        // вместо квадратов с плюсом / минусом.
        tree.plus = arrowChevron(false);
        tree.minus = arrowChevron(true);
        // Строки подсвечиваются собственными плашками; полоса выбора
        // на всю ширину отключена.
        tree.selection = null;
        skin.add("tree", tree);
    }

    /**
     * Генерирует растровый шрифт из встроенного TTF-файла. Набор символов нужно
     * задавать явно: FreeTypeFontGenerator по умолчанию растеризует только ASCII,
     * что незаметно исключило бы все кириллические буквы.
     */
    private static BitmapFont createFont(String path, int size) {
        FreeTypeFontGenerator generator = new FreeTypeFontGenerator(Gdx.files.internal(path));
        FreeTypeFontGenerator.FreeTypeFontParameter parameter =
            new FreeTypeFontGenerator.FreeTypeFontParameter();
        parameter.size = size;
        parameter.characters = CHARACTERS;
        parameter.minFilter = Texture.TextureFilter.Linear;
        parameter.magFilter = Texture.TextureFilter.Linear;
        BitmapFont font = generator.generateFont(parameter);
        generator.dispose();
        return font;
    }

    private static Pixmap makeFlatPixmap(Color color) {
        Pixmap pixmap = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
        pixmap.setColor(color);
        pixmap.fill();
        return pixmap;
    }

    /**
     * Скруглённые поверхности используют единый растеризатор покрытия. Каждый тексель
     * усредняет сетку 8×8 выборок по точному круглому углу, включая альфу;
     * линейная фильтрация сохраняет гладкий край при отрисовке NinePatch.
     * NinePatch растягивает только прямую середину, но не углы.
     */
    private NinePatchDrawable rounded(Color color, int radius) {
        return roundedSurface(color, null, radius);
    }

    /** Скруглённая поверхность с контуром 1 пиксель: поля, всплывающие элементы, окно. */
    private NinePatchDrawable roundedBordered(Color fill, Color border, int radius) {
        return roundedSurface(fill, border, radius);
    }

    private NinePatchDrawable roundedSurface(Color fill, Color border, int radius) {
        int size = radius * 2 + 2;
        Pixmap pixmap = roundedPixmap(fill, border, size, radius);
        Texture texture = new Texture(pixmap);
        pixmap.dispose();
        texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        skin.add("rounded_" + Integer.toHexString(fill.toIntBits()) + "_"
            + (border == null ? "plain" : Integer.toHexString(border.toIntBits()))
            + "_" + radius, texture);
        return new NinePatchDrawable(new NinePatch(texture, radius, radius, radius, radius));
    }

    private static Pixmap roundedPixmap(Color fill, Color border, int size, int radius) {
        return roundedPixmap(fill, border, size, radius, 1f);
    }

    private static Pixmap roundedPixmap(Color fill, Color border, int size, int radius, float borderWidth) {
        int samples = 8;
        Pixmap pixmap = new Pixmap(size, size, Pixmap.Format.RGBA8888);
        pixmap.setBlending(Pixmap.Blending.None);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int fillSamples = 0;
                int borderSamples = 0;
                for (int sy = 0; sy < samples; sy++) {
                    for (int sx = 0; sx < samples; sx++) {
                        float px = x + (sx + 0.5f) / samples;
                        float py = y + (sy + 0.5f) / samples;
                        if (roundedEdgeDistance(px, py, size, size, radius) > 0f) {
                            continue;
                        }
                        // Внутренняя кривая учитывает отступ рамки и соответствующий
                        // уменьшенный радиус каждого угла.
                        if (border != null && roundedEdgeDistance(px - borderWidth, py - borderWidth,
                            size - 2f * borderWidth, size - 2f * borderWidth,
                            Math.max(radius - borderWidth, 0f)) > 0f) {
                            borderSamples++;
                        } else {
                            fillSamples++;
                        }
                    }
                }
                float fillAlpha = fillSamples * fill.a;
                float borderAlpha = border == null ? 0f : borderSamples * border.a;
                float alpha = fillAlpha + borderAlpha;
                if (alpha == 0f) {
                    continue;
                }
                // Покрытие усредняется с предумноженной альфой, затем сохраняется
                // с обычной альфой для стандартного смешивания Scene2D.
                float r = fill.r * fillAlpha + (border == null ? 0f : border.r * borderAlpha);
                float g = fill.g * fillAlpha + (border == null ? 0f : border.g * borderAlpha);
                float b = fill.b * fillAlpha + (border == null ? 0f : border.b * borderAlpha);
                pixmap.drawPixel(x, y, Color.rgba8888(r / alpha, g / alpha, b / alpha,
                    alpha / (samples * samples)));
            }
        }
        return pixmap;
    }

    /** Скруглённый фон, отступы NinePatch которого сдвигают содержимое внутрь. */
    private NinePatchDrawable roundedPadded(Color color, int radius, float padX, float padY) {
        NinePatch patch = rounded(color, radius).getPatch();
        patch.setPadding(padX, padX, padY, padY);
        return new NinePatchDrawable(patch);
    }

    private NinePatchDrawable roundedBorderedPadded(Color fill, Color border, int radius, float padX, float padY) {
        NinePatch patch = roundedBordered(fill, border, radius).getPatch();
        patch.setPadding(padX, padX, padY, padY);
        return new NinePatchDrawable(patch);
    }

    /**
     * Непрозрачная заливка панели с тонкой границей вдоль одной стороны.
     * Линия находится в крайнем столбце / строке пикселей, поэтому NinePatch
     * сохраняет толщину ровно один пиксель при любом размере виджета.
     */
    private NinePatchDrawable edgePanel(Color fill, boolean left, boolean right, boolean top, boolean bottom) {
        int size = 8;
        Pixmap pixmap = new Pixmap(size, size, Pixmap.Format.RGBA8888);
        pixmap.setBlending(Pixmap.Blending.None);
        pixmap.setColor(fill);
        pixmap.fill();
        pixmap.setColor(BORDER);
        if (left) pixmap.fillRectangle(0, 0, 1, size);
        if (right) pixmap.fillRectangle(size - 1, 0, 1, size);
        if (top) pixmap.fillRectangle(0, 0, size, 1);
        if (bottom) pixmap.fillRectangle(0, size - 1, size, 1);
        Texture texture = new Texture(pixmap);
        pixmap.dispose();
        texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        skin.add("edge_" + Integer.toHexString(fill.toIntBits())
            + (left ? "L" : "") + (right ? "R" : "") + (top ? "T" : "") + (bottom ? "B" : ""), texture);
        return new NinePatchDrawable(new NinePatch(texture, 2, 2, 2, 2));
    }

    /** Плоская заливка с явным минимальным размером: шириной ползунка прокрутки. */
    private Drawable flatMinSize(Color color, float min) {
        Pixmap pixmap = new Pixmap(Math.round(min), Math.round(min), Pixmap.Format.RGBA8888);
        pixmap.setBlending(Pixmap.Blending.None);
        pixmap.setColor(color);
        pixmap.fill();
        Texture texture = new Texture(pixmap);
        pixmap.dispose();
        skin.add("flat_min_" + Integer.toHexString(color.toIntBits()) + "_" + Math.round(min), texture);
        TextureRegionDrawable drawable = new TextureRegionDrawable(new TextureRegion(texture));
        drawable.setMinWidth(min);
        drawable.setMinHeight(min);
        return drawable;
    }

    /**
     * Маленький треугольный маркер раскрытия дерева категорий: направлен вправо
     * при свёрнутом поддереве и вниз при развёрнутом. Рисуется с избыточной
     * дискретизацией для сглаживания штриха.
     */
    private Drawable arrowChevron(boolean expanded) {
        int scale = 4;
        int size = 10;
        Pixmap pixmap = new Pixmap(size * scale, size * scale, Pixmap.Format.RGBA8888);
        pixmap.setBlending(Pixmap.Blending.None);
        pixmap.setColor(TEXT_SECONDARY);
        // Два прямых штриха сходятся посередине: ">" — свёрнуто, "v" — развёрнуто.
        float x1 = expanded ? 2.5f : 3.5f, y1 = 2.5f;
        float x2 = expanded ? 5f : 7.5f, y2 = 5f;
        float x3 = expanded ? 7.5f : 3.5f, y3 = expanded ? 2.5f : 7.5f;
        stroke(pixmap, scale, x1, y1, x2, y2, 0.9f);
        stroke(pixmap, scale, x2, y2, x3, y3, 0.9f);
        Texture texture = new Texture(pixmap);
        pixmap.dispose();
        texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        skin.add("tree_chevron_" + (expanded ? "down" : "right"), texture);
        TextureRegionDrawable drawable = new TextureRegionDrawable(new TextureRegion(texture));
        drawable.setMinWidth(size);
        drawable.setMinHeight(size);
        return drawable;
    }

    /**
     * Сглаженная стрелка кнопок сворачивания панели, рисуемая независимо от шрифта интерфейса.
     */
    private Drawable panelChevron(boolean pointsRight) {
        int scale = 4;
        Pixmap pixmap = new Pixmap(12 * scale, 12 * scale, Pixmap.Format.RGBA8888);
        pixmap.setBlending(Pixmap.Blending.None);
        pixmap.setColor(TEXT_SECONDARY);
        for (int y = 0; y < 12 * scale; y++) {
            for (int x = 0; x < 12 * scale; x++) {
                float px = (x + 0.5f) / scale;
                float py = (y + 0.5f) / scale;
                if (!pointsRight) px = 12f - px;
                float edge = 8f - Math.abs(py - 6f);
                if (py >= 2f && py <= 10f && Math.abs(px - edge) <= 0.8f) {
                    pixmap.drawPixel(x, y);
                }
            }
        }
        Texture texture = new Texture(pixmap);
        pixmap.dispose();
        texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        skin.add("panel_chevron_" + pointsRight, texture);
        TextureRegionDrawable drawable = new TextureRegionDrawable(new TextureRegion(texture));
        drawable.setMinWidth(12f);
        drawable.setMinHeight(12f);
        return drawable;
    }

    /** Маленькая лупа поля поиска: кольцо с диагональной ручкой. */
    private Drawable searchIcon() {
        int scale = 4;
        int size = 14;
        Pixmap pixmap = new Pixmap(size * scale, size * scale, Pixmap.Format.RGBA8888);
        pixmap.setBlending(Pixmap.Blending.None);
        pixmap.setColor(TEXT_SECONDARY);
        float cx = 6f, cy = 6f, r = 3.6f;
        for (int y = 0; y < size * scale; y++) {
            for (int x = 0; x < size * scale; x++) {
                float px = (x + 0.5f) / scale;
                float py = (y + 0.5f) / scale;
                float dist = (float) Math.sqrt((px - cx) * (px - cx) + (py - cy) * (py - cy));
                if (Math.abs(dist - r) <= 0.75f) {
                    pixmap.drawPixel(x, y);
                    continue;
                }
                if (strokeDistance(px, py, 8.8f, 8.8f, 12.4f, 12.4f) <= 0.75f) {
                    pixmap.drawPixel(x, y);
                }
            }
        }
        Texture texture = new Texture(pixmap);
        pixmap.dispose();
        texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        skin.add("icon_search", texture);
        TextureRegionDrawable drawable = new TextureRegionDrawable(new TextureRegion(texture));
        drawable.setMinWidth(size);
        drawable.setMinHeight(size);
        return drawable;
    }

    /** Рисует прямой штрих, обходя пиксели рядом с отрезком. */
    private static void stroke(Pixmap pixmap, int scale, float x1, float y1, float x2, float y2, float width) {
        for (int y = 0; y < pixmap.getHeight(); y++) {
            for (int x = 0; x < pixmap.getWidth(); x++) {
                float px = (x + 0.5f) / scale;
                float py = (y + 0.5f) / scale;
                if (strokeDistance(px, py, x1, y1, x2, y2) <= width) {
                    pixmap.drawPixel(x, y);
                }
            }
        }
    }

    /** Расстояние от точки до отрезка (x1,y1)–(x2,y2). */
    private static float strokeDistance(float px, float py, float x1, float y1, float x2, float y2) {
        float dx = x2 - x1, dy = y2 - y1;
        float lengthSq = dx * dx + dy * dy;
        float t = lengthSq == 0 ? 0
            : ((px - x1) * dx + (py - y1) * dy) / lengthSq;
        t = Math.max(0f, Math.min(1f, t));
        float nearX = x1 + t * dx, nearY = y1 + t * dy;
        return (float) Math.sqrt((px - nearX) * (px - nearX) + (py - nearY) * (py - nearY));
    }

    private Drawable radioPixmap(boolean selected) {
        int scale = 4;
        int size = 16;
        Pixmap pixmap = roundedPixmap(SURFACE, selected ? ACCENT : TEXT_DISABLED,
            size * scale, size * scale / 2, 1.5f * scale);
        if (selected) {
            pixmap.setColor(ACCENT);
            pixmap.fillCircle(8 * scale, 8 * scale, 4 * scale);
        }
        return indicator("radio_" + selected, pixmap, size);
    }

    /** Квадратное изображение флажка; выбранный вариант содержит белую галочку. */
    private Drawable checkBoxPixmap(boolean checked) {
        int scale = 4;
        int size = 16;
        Pixmap pixmap = roundedPixmap(checked ? ACCENT : SURFACE,
            checked ? null : BORDER, size * scale, RADIUS_S * scale, scale);
        if (checked) {
            pixmap.setColor(TEXT);
            stroke(pixmap, scale, 4, 8.2f, 6.8f, 11f, 0.9f);
            stroke(pixmap, scale, 6.8f, 11f, 11.6f, 5f, 0.9f);
        }
        return indicator("checkbox_" + (checked ? "on" : "off"), pixmap, size);
    }

    private Drawable indicator(String name, Pixmap pixmap, int size) {
        Texture texture = new Texture(pixmap);
        pixmap.dispose();
        texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        skin.add(name, texture);
        TextureRegionDrawable drawable = new TextureRegionDrawable(new TextureRegion(texture));
        drawable.setMinWidth(size);
        drawable.setMinHeight(size);
        return drawable;
    }

    /** Знаковое расстояние до точного скруглённого прямоугольника: отрицательное внутри. */
    private static float roundedEdgeDistance(float px, float py, float width, float height, float radius) {
        float qx = Math.abs(px - width / 2f) - (width / 2f - radius);
        float qy = Math.abs(py - height / 2f) - (height / 2f - radius);
        float dx = Math.max(qx, 0f);
        float dy = Math.max(qy, 0f);
        return (float) Math.sqrt(dx * dx + dy * dy) + Math.min(Math.max(qx, qy), 0f) - radius;
    }

    @Override
    public void dispose() {
        // Освобождает набор оформления и все зарегистрированные в нём шрифты / текстуры.
        skin.dispose();
    }
}
