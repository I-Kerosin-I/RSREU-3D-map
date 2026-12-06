package org.rsreu.map.ui;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Cell;
import com.badlogic.gdx.scenes.scene2d.ui.Container;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextArea;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.ui.Window;
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.UIUtils;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Array;

import org.rsreu.map.domain.campus.ObjectAttribute;
import org.rsreu.map.domain.campus.ObjectAttribute.Kind;
import org.rsreu.map.domain.campus.ObjectCatalog;
import org.rsreu.map.domain.campus.ObjectCatalog.AttributeDefinition;
import org.rsreu.map.domain.campus.ObjectType;
import org.rsreu.map.domain.campus.Space;
import org.rsreu.map.domain.campus.SpaceType;
import org.rsreu.map.domain.model.FloorId;
import org.rsreu.map.domain.model.RoomId;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** A modal editor. Catalog additions and per-type inputs are local drafts until a successful save. */
public final class RoomEditorDialog {

    @FunctionalInterface
    public interface SaveHandler {
        /** Throwing leaves the form and its draft open. */
        void onSave(Space space, String floorId) throws Exception;
    }

    private static final float MAX_WIDTH = 508f;
    private static final float MAX_HEIGHT = 558f;
    private static final float GAP = UiTheme.SPACE_S;
    private static final float FIELD_HEIGHT = UiTheme.CONTROL_H;
    private static final String HITBOX_SUFFIX = "_hitbox";

    private static final Choice<ObjectType> TYPE_PLACEHOLDER = new Choice<>("Выберите тип", null);
    private static final Choice<ObjectType> NEW_TYPE = new Choice<>("Добавить тип…", null);
    private static final Choice<AttributeDefinition> ATTRIBUTE_PLACEHOLDER = new Choice<>("Добавить атрибут…", null);
    private static final Choice<AttributeDefinition> NEW_ATTRIBUTE = new Choice<>("Создать атрибут…", null);
    private static final Choice<Kind> KIND_PLACEHOLDER = new Choice<>("Выберите вид", null);
    private static final Choice<String> VALUE_PLACEHOLDER = new Choice<>("Выберите значение", null);
    private static final Choice<String> NEW_OPTION = new Choice<>("Добавить значение…", null);

    // Commands and placeholders are not strings masquerading as catalog values.
    private record Choice<T>(String label, T value) {
        @Override public String toString() { return label; }
    }

    private final UiTheme theme;
    private final SaveHandler saveHandler;
    private final Window window;
    private final Table contents;
    private final ScrollPane body;
    private final TextField idField;
    private final TextField nameField;
    private final TextArea descriptionArea;
    private final SelectBox<Choice<ObjectType>> typeSelect;
    private final TextField newTypeName;
    private final Table newTypeForm;
    private final Container<Table> newTypeSlot = new Container<Table>().fillX().minWidth(0);
    private final Label warning;
    private final Container<Label> warningSlot = new Container<Label>().fillX().minWidth(0);
    private final Container<Table> attributesSlot = new Container<Table>().fillX().minWidth(0);
    private final Label error;
    private final Cell<Container<Label>> errorCell;
    private final Drawable divider;
    private final SelectBox.SelectBoxStyle selectStyle;

    private final Map<String, ObjectType> types = new LinkedHashMap<>();
    private final Map<String, AttributeDraft> drafts = new LinkedHashMap<>();
    private ObjectCatalog catalog;
    private Space original;
    private String hitboxNodeName;
    private String floorId;
    private Actor previousKeyboardFocus;
    private Actor previousScrollFocus;
    private SelectBox<?> activeDropdown;
    private float viewportWidth = -1f;
    private float viewportHeight = -1f;

    public RoomEditorDialog(UiTheme theme, SaveHandler saveHandler) {
        this.theme = theme;
        this.saveHandler = saveHandler;
        divider = theme.flat(UiTheme.BORDER);
        selectStyle = new SelectBox.SelectBoxStyle(theme.skin().get(SelectBox.SelectBoxStyle.class));
        Drawable chevron = theme.flat(UiTheme.TEXT_SECONDARY);
        selectStyle.background = selectorBackground(selectStyle.background, chevron);
        selectStyle.backgroundOver = selectorBackground(selectStyle.backgroundOver, chevron);
        selectStyle.backgroundOpen = selectorBackground(selectStyle.backgroundOpen, chevron);

        Window.WindowStyle style = new Window.WindowStyle(theme.skin().get(Window.WindowStyle.class));
        style.stageBackground = theme.flat(new Color(0f, 0f, 0f, 0.36f));
        window = new Window("Редактор объекта", style) {
            @Override public void act(float delta) {
                fitToStage();
                keepModalFocus();
                super.act(delta);
            }
        };
        window.setModal(true);
        window.setMovable(true);
        window.setResizable(false);
        window.pad(34f, UiTheme.SPACE_M, GAP, UiTheme.SPACE_M);

        idField = textField("Идентификатор объекта");
        nameField = textField("Название объекта");
        descriptionArea = new TextArea("", theme.skin());
        descriptionArea.setOnlyFontChars(false);
        descriptionArea.setFocusTraversal(false);
        descriptionArea.setMessageText("Можно оставить пустым");

        typeSelect = selectBox();
        newTypeName = textField("Название типа");
        onChange(typeSelect, () -> {
            updateType();
            if (typeSelect.getSelected() == NEW_TYPE) focus(newTypeName);
        });
        newTypeForm = new Table();
        newTypeForm.add(newTypeName).growX().minWidth(0).height(FIELD_HEIGHT);
        newTypeForm.add(button("Добавить", "compact", this::addType)).height(FIELD_HEIGHT).padLeft(GAP);

        warning = wrappedLabel("", "hint");
        Label.LabelStyle warningStyle = new Label.LabelStyle(warning.getStyle());
        warningStyle.fontColor = UiTheme.WARNING;
        warning.setStyle(warningStyle);

        contents = new Table();
        contents.top().pad(GAP, 0, UiTheme.SPACE_M, GAP);
        addField(contents, "ID", idField, FIELD_HEIGHT);
        addField(contents, "Название *", nameField, FIELD_HEIGHT);
        addField(contents, "Тип *", typeSelect, FIELD_HEIGHT);
        contents.add(newTypeSlot).growX().minWidth(0);
        contents.row();
        contents.add(warningSlot).growX().minWidth(0).padTop(UiTheme.SPACE_XS);
        contents.row();
        addField(contents, "Описание", descriptionArea, 70f);
        contents.add(new Image(divider)).growX().height(1f).padTop(UiTheme.SPACE_M).padBottom(GAP);
        contents.row();
        contents.add(new Label("Атрибуты", theme.skin(), "heading")).left().padBottom(UiTheme.SPACE_XS);
        contents.row();
        contents.add(attributesSlot).growX().minWidth(0);

        body = new ScrollPane(contents, theme.skin());
        body.setScrollingDisabled(true, false);
        body.setFadeScrollBars(false);
        body.setOverscroll(false, false);
        body.setFlickScroll(false);
        window.add(new Image(divider)).growX().height(1f);
        window.row();
        window.add(body).grow().minSize(0f).prefSize(0f);
        window.row();
        window.add(new Image(divider)).growX().height(1f);
        window.row();

        error = wrappedLabel("", "error");
        Container<Label> errorClip = new Container<>(error).fill().minSize(0f).clip();
        errorCell = window.add(errorClip).growX().minWidth(0).height(0f);
        window.row();
        Table actions = new Table();
        actions.add(button("Отмена", "default", this::hide)).height(FIELD_HEIGHT).padRight(GAP);
        actions.add(button("Сохранить", "primary", this::save)).height(FIELD_HEIGHT);
        window.add(actions).right().padTop(GAP);
        configureInput();
    }

    /** Opens an existing object or starts a new one linked to the selected hitbox. */
    public void show(Actor openedOn, Space space, ObjectCatalog catalog, String hitboxNodeName, String floorId) {
        Stage stage = openedOn == null ? null : openedOn.getStage();
        if (stage == null) return;
        hide();
        this.original = space;
        this.catalog = catalog;
        this.hitboxNodeName = hitboxNodeName;
        this.floorId = floorId == null && space != null ? space.floorId().value() : floorId;
        previousKeyboardFocus = stage.getKeyboardFocus();
        previousScrollFocus = stage.getScrollFocus();

        ObjectType originalType = space == null ? null : space.objectType();
        for (ObjectType type : catalog.types()) types.putIfAbsent(type.id(), type);
        if (originalType != null) types.putIfAbsent(originalType.id(), originalType);

        String derivedId = hitboxNodeName != null && hitboxNodeName.endsWith(HITBOX_SUFFIX)
            ? hitboxNodeName.substring(0, hitboxNodeName.length() - HITBOX_SUFFIX.length()) : "";
        idField.setDisabled(space != null);
        idField.setText(space == null ? derivedId : space.id().value());
        nameField.setText(space == null ? (derivedId.isEmpty() ? "" : "а." + derivedId.replaceFirst("^main_room_", ""))
            : space.displayName());
        descriptionArea.setText(space == null || space.description() == null ? "" : space.description());
        newTypeName.setText("");
        window.getTitleLabel().setText(space == null ? "Новый объект" : "Редактор объекта — " + space.displayName());
        refreshTypeItems(originalType);
        updateType();
        setError("");

        stage.addActor(window);
        fitToStage();
        window.validate();
        body.validate();
        body.setScrollY(0f);
        body.updateVisualScroll();
        stage.setKeyboardFocus(nameField);
        stage.setScrollFocus(body);
    }

    public void hide() {
        Stage stage = window.getStage();
        if (stage == null) return;
        closeLists(window);
        activeDropdown = null;
        window.remove();
        if (stage.getKeyboardFocus() == null && belongsTo(previousKeyboardFocus, stage)) {
            stage.setKeyboardFocus(previousKeyboardFocus);
        }
        if (stage.getScrollFocus() == null && belongsTo(previousScrollFocus, stage)) {
            stage.setScrollFocus(previousScrollFocus);
        }
        previousKeyboardFocus = null;
        previousScrollFocus = null;
        viewportWidth = viewportHeight = -1f;
        attributesSlot.setActor(null);
        types.clear();
        drafts.clear();
        catalog = null;
        original = null;
    }

    private void configureInput() {
        window.addCaptureListener(new InputListener() {
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (keycode == Input.Keys.ESCAPE) {
                    hide();
                } else if (keycode == Input.Keys.TAB) {
                    List<TextField> fields = new ArrayList<>();
                    collectFields(contents, fields);
                    if (!fields.isEmpty()) {
                        int index = fields.indexOf(window.getStage().getKeyboardFocus());
                        int next = UIUtils.shift() ? (index <= 0 ? fields.size() - 1 : index - 1)
                            : (index + 1) % fields.size();
                        focus(fields.get(next));
                    }
                } else {
                    return false;
                }
                event.stop();
                return true;
            }
        });
    }

    private void keepModalFocus() {
        Stage stage = window.getStage();
        if (stage == null) return;
        Actor keyboardFocus = stage.getKeyboardFocus();
        if (keyboardFocus == null || !keyboardFocus.isDescendantOf(window)) stage.setKeyboardFocus(window);
        // The docked panels also claim wheel focus from pointer position during act().
        if (activeDropdown != null && (activeDropdown.getStage() != stage || !activeDropdown.getList().isTouchable())) {
            activeDropdown = null;
        }
        Actor scrollFocus = activeDropdown == null ? body : activeDropdown.getScrollPane();
        if (stage.getScrollFocus() != scrollFocus) stage.setScrollFocus(scrollFocus);
    }

    private void fitToStage() {
        Stage stage = window.getStage();
        if (stage == null || (stage.getWidth() == viewportWidth && stage.getHeight() == viewportHeight)) return;
        viewportWidth = stage.getWidth();
        viewportHeight = stage.getHeight();
        float width = Math.max(1f, Math.min(MAX_WIDTH, viewportWidth - 2f * Math.min(GAP, viewportWidth / 20f)));
        float height = Math.max(1f, Math.min(MAX_HEIGHT, viewportHeight - 2f * Math.min(GAP, viewportHeight / 20f)));
        window.setSize(width, height);
        window.setPosition(Math.round((viewportWidth - width) / 2f), Math.round((viewportHeight - height) / 2f));
    }

    private void refreshTypeItems(ObjectType selectedType) {
        Array<Choice<ObjectType>> entries = new Array<>();
        entries.add(TYPE_PLACEHOLDER);
        Choice<ObjectType> selected = TYPE_PLACEHOLDER;
        for (ObjectType type : types.values()) {
            Choice<ObjectType> item = new Choice<>(type.name(), type);
            entries.add(item);
            if (selectedType != null && type.id().equals(selectedType.id())) selected = item;
        }
        entries.add(NEW_TYPE);
        typeSelect.setItems(entries);
        typeSelect.setSelected(selected);
    }

    private void addType() {
        String name = newTypeName.getText().strip();
        if (name.isEmpty()) {
            setError("Введите название типа.");
            focus(newTypeName);
            return;
        }
        String key = ObjectCatalog.key(name);
        ObjectType type = types.values().stream().filter(candidate -> ObjectCatalog.key(candidate.name()).equals(key))
            .findFirst().orElseGet(() -> types.computeIfAbsent(key, ignored -> ObjectType.named(name)));
        newTypeName.setText("");
        refreshTypeItems(type);
        updateType();
    }

    private void updateType() {
        Choice<ObjectType> choice = typeSelect.getSelected();
        ObjectType type = choice.value();
        newTypeSlot.setActor(choice == NEW_TYPE ? newTypeForm : null);
        newTypeSlot.padTop(choice == NEW_TYPE ? UiTheme.SPACE_XS : 0f);
        AttributeDraft draft = type == null ? null : drafts.computeIfAbsent(type.id(), key -> {
            List<ObjectAttribute> attributes = isOriginalType(type) ? original.objectAttributes() : List.of();
            return new AttributeDraft(type, attributes);
        });
        attributesSlot.setActor(draft == null ? wrappedHint("Сначала выберите тип объекта.") : draft.table);

        boolean discardsOriginal = type != null && original != null
            && !isOriginalType(type) && !original.objectAttributes().isEmpty();
        if (discardsOriginal) {
            String names = original.objectAttributes().stream().map(attribute -> quote(attribute.name()))
                .collect(Collectors.joining(", "));
            warning.setText("Атрибуты прежнего типа не сохранятся: " + names + ".");
        }
        warningSlot.setActor(discardsOriginal ? warning : null);
        warningSlot.padBottom(discardsOriginal ? GAP : 0f);
        setError("");
        if (discardsOriginal) reveal(warning);
    }

    private boolean isOriginalType(ObjectType type) {
        return original != null && type.id().equals(original.objectType().id());
    }

    private void save() {
        try {
            String name = requiredText(nameField, "Введите название объекта.");
            ObjectType type = typeSelect.getSelected().value();
            if (type == null) {
                if (typeSelect.getSelected() == NEW_TYPE) {
                    focus(newTypeName);
                    throw new IllegalArgumentException("Впишите название и нажмите «Добавить».");
                }
                reveal(typeSelect);
                throw new IllegalArgumentException("Выберите тип объекта.");
            }
            String description = descriptionArea.getText();
            List<ObjectAttribute> attributes = drafts.get(type.id()).buildAttributes();
            Space base = original;
            if (base == null) {
                String id = requiredText(idField, "Введите ID объекта.");
                String modelNode = hitboxNodeName == null ? id + HITBOX_SUFFIX : hitboxNodeName;
                base = new Space(new RoomId(id), name, new FloorId(floorId), SpaceType.ROOM, modelNode,
                    null, null, null, null, List.of(), Map.of(), false);
            }
            saveHandler.onSave(base.withObjectDetails(name, description.isBlank() ? null : description, type, attributes), floorId);
            hide();
        } catch (Exception ex) {
            setError(ex.getMessage() == null || ex.getMessage().isBlank() ? ex.toString() : ex.getMessage());
        }
    }

    /** Holds the actual controls so switching types preserves even incomplete text and selections. */
    private final class AttributeDraft {
        private final Table table = new Table();
        private final Table rowsTable = new Table();
        private final Map<String, AttributeDefinition> definitions = new LinkedHashMap<>();
        private final Map<String, AttributeRow> rows = new LinkedHashMap<>();
        private final SelectBox<Choice<AttributeDefinition>> addSelect = selectBox();
        private final Container<Table> customSlot = new Container<Table>().fillX().minWidth(0);
        private final Table customForm = new Table();
        private final TextField customName = textField("Название атрибута");
        private final SelectBox<Choice<Kind>> customKind = selectBox();
        private final Label emptyHint = wrappedLabel("Нет заданных атрибутов. Их можно добавить ниже.", "hint");

        AttributeDraft(ObjectType type, List<ObjectAttribute> initial) {
            for (AttributeDefinition definition : catalog.attributes(type)) {
                definitions.putIfAbsent(ObjectCatalog.key(definition.name()), definition);
            }
            for (ObjectAttribute attribute : initial) {
                String key = ObjectCatalog.key(attribute.name());
                AttributeDefinition definition = definitions.computeIfAbsent(key, ignored -> new AttributeDefinition(
                    attribute.name(), attribute.kind(), attribute.kind() == Kind.ENUM ? List.of((String) attribute.value()) : List.of()));
                rows.put(key, new AttributeRow(this, definition, attribute.value()));
            }

            customKind.setItems(KIND_PLACEHOLDER, new Choice<>(kindLabel(Kind.INTEGER), Kind.INTEGER),
                new Choice<>(kindLabel(Kind.BOOLEAN), Kind.BOOLEAN), new Choice<>(kindLabel(Kind.ENUM), Kind.ENUM));
            customForm.setBackground(theme.cardBackground());
            customForm.pad(GAP);
            customForm.add(customName).colspan(2).growX().minWidth(0).height(FIELD_HEIGHT).padBottom(UiTheme.SPACE_XS);
            customForm.row();
            customForm.add(customKind).growX().minWidth(0).height(FIELD_HEIGHT);
            customForm.add(button("Добавить", "compact", this::addCustom)).height(FIELD_HEIGHT).padLeft(GAP);

            table.add(rowsTable).growX().minWidth(0);
            table.row();
            table.add(addSelect).growX().minWidth(0).height(FIELD_HEIGHT);
            table.row();
            table.add(customSlot).growX().minWidth(0);
            onChange(addSelect, this::attributeChoiceChanged);
            refreshRows();
        }

        private void refreshRows() {
            rowsTable.clearChildren();
            if (rows.isEmpty()) rowsTable.add(emptyHint).growX().minWidth(0).padBottom(GAP);
            for (AttributeRow row : rows.values()) {
                rowsTable.add(row.table).growX().minWidth(0).padBottom(GAP);
                rowsTable.row();
            }
            Array<Choice<AttributeDefinition>> entries = new Array<>();
            entries.add(ATTRIBUTE_PLACEHOLDER);
            for (Map.Entry<String, AttributeDefinition> entry : definitions.entrySet()) {
                if (!rows.containsKey(entry.getKey())) {
                    AttributeDefinition definition = entry.getValue();
                    entries.add(new Choice<>(definition.name() + " · " + kindLabel(definition.kind()), definition));
                }
            }
            entries.add(NEW_ATTRIBUTE);
            Choice<AttributeDefinition> selected = addSelect.getSelected();
            addSelect.setItems(entries);
            addSelect.setSelected(selected == NEW_ATTRIBUTE ? NEW_ATTRIBUTE : ATTRIBUTE_PLACEHOLDER);
            updateCustomForm();
        }

        private void attributeChoiceChanged() {
            setError("");
            Choice<AttributeDefinition> selected = addSelect.getSelected();
            if (selected.value() != null) {
                addRow(selected.value());
            } else {
                updateCustomForm();
                if (selected == NEW_ATTRIBUTE) focus(customName);
            }
        }

        private void updateCustomForm() {
            boolean adding = addSelect.getSelected() == NEW_ATTRIBUTE;
            customSlot.setActor(adding ? customForm : null);
            customSlot.padTop(adding ? UiTheme.SPACE_XS : 0f);
        }

        private void addCustom() {
            String name = customName.getText().strip();
            if (name.isEmpty()) {
                focus(customName);
                setError("Введите название атрибута.");
                return;
            }
            Kind kind = customKind.getSelected().value();
            if (kind == null) {
                setError("Выберите вид атрибута.");
                return;
            }
            String key = ObjectCatalog.key(name);
            AttributeRow existing = rows.get(key);
            AttributeDefinition definition = existing != null ? existing.definition : definitions.get(key);
            if (definition != null && definition.kind() != kind) {
                setError("Атрибут " + quote(definition.name()) + " уже имеет вид «" + kindLabel(definition.kind()) + "».");
                return;
            }
            if (existing != null) {
                setError("Атрибут " + quote(definition.name()) + " уже добавлен.");
                reveal(existing.table);
                return;
            }
            if (definition == null) definition = new AttributeDefinition(name, kind, List.of());
            customName.setText("");
            customKind.setSelected(KIND_PLACEHOLDER);
            addRow(definition);
        }

        private void addRow(AttributeDefinition definition) {
            AttributeRow row = new AttributeRow(this, definition, null);
            rows.put(ObjectCatalog.key(definition.name()), row);
            addSelect.setSelected(ATTRIBUTE_PLACEHOLDER);
            refreshRows();
            setError("");
            if (row.textValue != null && row.textValue.hasParent()) focus(row.textValue);
            else reveal(row.table);
        }

        private void removeRow(AttributeDefinition definition) {
            rows.remove(ObjectCatalog.key(definition.name()));
            refreshRows();
            setError("");
        }

        private List<ObjectAttribute> buildAttributes() {
            if (addSelect.getSelected() == NEW_ATTRIBUTE
                && (!customName.getText().isBlank() || customKind.getSelected().value() != null)) {
                reveal(customForm);
                throw new IllegalArgumentException("Завершите добавление атрибута или закройте его форму через список.");
            }
            List<ObjectAttribute> result = new ArrayList<>(rows.size());
            for (AttributeRow row : rows.values()) result.add(row.build());
            return result;
        }
    }

    private final class AttributeRow {
        private final AttributeDefinition definition;
        private final Table table = new Table();
        private final TextField textValue;
        private final SelectBox<Choice<Boolean>> booleanValue;
        private final SelectBox<Choice<String>> enumValue;

        AttributeRow(AttributeDraft draft, AttributeDefinition definition, Object initial) {
            this.definition = definition;
            table.setBackground(theme.cardBackground());
            table.pad(GAP);

            Label title = wrappedLabel(definition.name(), "secondary");
            TextButton remove = button("Убрать", "link", () -> draft.removeRow(definition));
            table.add(title).growX().minWidth(0).left();
            table.add(remove).right().padLeft(UiTheme.SPACE_XS);
            table.row();
            Label kind = new Label(kindLabel(definition.kind()), theme.skin(), "hint");
            table.add(kind).left().colspan(2).padBottom(UiTheme.SPACE_XS);
            table.row();

            switch (definition.kind()) {
                case INTEGER -> {
                    textValue = textField("Целое число, например 20");
                    if (initial != null) textValue.setText(initial.toString());
                    table.add(textValue).colspan(2).growX().minWidth(0).height(FIELD_HEIGHT);
                    booleanValue = null;
                    enumValue = null;
                }
                case BOOLEAN -> {
                    booleanValue = selectBox();
                    Choice<Boolean> no = new Choice<>("Нет", false);
                    Choice<Boolean> yes = new Choice<>("Да", true);
                    booleanValue.setItems(new Choice<>("Выберите значение", null), yes, no);
                    if (initial != null) booleanValue.setSelected(Boolean.TRUE.equals(initial) ? yes : no);
                    table.add(booleanValue).colspan(2).growX().minWidth(0).height(FIELD_HEIGHT);
                    textValue = null;
                    enumValue = null;
                }
                case ENUM -> {
                    booleanValue = null;
                    enumValue = selectBox();
                    textValue = textField("Новое значение");
                    Array<Choice<String>> entries = new Array<>();
                    entries.add(VALUE_PLACEHOLDER);
                    Choice<String> selected = definition.options().isEmpty() ? NEW_OPTION : VALUE_PLACEHOLDER;
                    Map<String, String> options = new LinkedHashMap<>();
                    for (String option : definition.options()) options.putIfAbsent(ObjectCatalog.key(option), option);
                    if (initial instanceof String option) options.putIfAbsent(ObjectCatalog.key(option), option);
                    for (String option : options.values()) {
                        Choice<String> item = new Choice<>(option, option);
                        entries.add(item);
                        if (initial instanceof String previous && ObjectCatalog.key(option).equals(ObjectCatalog.key(previous))) {
                            selected = item;
                        }
                    }
                    entries.add(NEW_OPTION);
                    enumValue.setItems(entries);
                    enumValue.setSelected(selected);
                    table.add(enumValue).colspan(2).growX().minWidth(0).height(FIELD_HEIGHT);
                    table.row();
                    Container<TextField> optionSlot = new Container<TextField>().fillX().minWidth(0);
                    table.add(optionSlot).colspan(2).growX().minWidth(0);
                    Runnable updateOption = () -> {
                        boolean adding = enumValue.getSelected() == NEW_OPTION;
                        optionSlot.setActor(adding ? textValue : null);
                        optionSlot.height(adding ? FIELD_HEIGHT : 0f).padTop(adding ? UiTheme.SPACE_XS : 0f);
                    };
                    updateOption.run();
                    onChange(enumValue, () -> {
                        updateOption.run();
                        if (enumValue.getSelected() == NEW_OPTION) focus(textValue);
                    });
                }
                default -> throw new IllegalArgumentException("Unsupported attribute kind: " + definition.kind());
            }
        }

        private ObjectAttribute build() {
            String attribute = quote(definition.name());
            Object value = switch (definition.kind()) {
                case INTEGER -> {
                    try {
                        yield Integer.valueOf(textValue.getText().strip());
                    } catch (NumberFormatException ex) {
                        focus(textValue);
                        throw new IllegalArgumentException("Укажите допустимое целое число для " + attribute + " или уберите атрибут.");
                    }
                }
                case BOOLEAN -> {
                    Boolean selected = booleanValue.getSelected().value();
                    if (selected == null) {
                        reveal(table);
                        throw new IllegalArgumentException("Выберите «Да» или «Нет» для " + attribute + " или уберите атрибут.");
                    }
                    yield selected;
                }
                case ENUM -> {
                    Choice<String> selected = enumValue.getSelected();
                    if (selected == NEW_OPTION) {
                        String entered = requiredText(textValue, "Введите значение для " + attribute + " или уберите атрибут.");
                        String key = ObjectCatalog.key(entered);
                        String canonical = entered;
                        for (Choice<String> option : enumValue.getItems()) {
                            if (option.value() != null && ObjectCatalog.key(option.value()).equals(key)) {
                                canonical = option.value();
                                break;
                            }
                        }
                        yield canonical;
                    }
                    if (selected.value() == null) {
                        reveal(table);
                        throw new IllegalArgumentException("Выберите значение для " + attribute + " или уберите атрибут.");
                    }
                    yield selected.value();
                }
            };
            return new ObjectAttribute(definition.name(), definition.kind(), value);
        }
    }

    private TextField textField(String hint) {
        TextField.TextFieldStyle style = new TextField.TextFieldStyle(theme.skin().get(TextField.TextFieldStyle.class));
        style.disabledBackground = style.background;
        style.disabledFontColor = UiTheme.TEXT_SECONDARY;
        TextField field = new TextField("", style);
        field.setOnlyFontChars(false);
        field.setFocusTraversal(false);
        field.setMessageText(hint);
        return field;
    }

    private <T> SelectBox<Choice<T>> selectBox() {
        SelectBox<Choice<T>> box = new SelectBox<>(selectStyle) {
            @Override public void showScrollPane() {
                super.showScrollPane();
                var listPane = getScrollPane();
                Stage stage = listPane.getStage();
                if (stage == null) return;
                activeDropdown = this;
                listPane.setWidth(Math.min(listPane.getWidth(), stage.getWidth()));
                listPane.setX(Math.max(0f, Math.min(listPane.getX(), stage.getWidth() - listPane.getWidth())));
                listPane.validate();
            }
        };
        box.getSelection().setProgrammaticChangeEvents(false);
        box.setMaxListCount(7);
        return box;
    }

    private static Drawable selectorBackground(Drawable background, Drawable chevron) {
        BaseDrawable decorated = new BaseDrawable(background) {
            @Override public void draw(Batch batch, float x, float y, float width, float height) {
                background.draw(batch, x, y, width, height);
                if (width < 24f) return;
                for (int i = 0; i < 4; i++) {
                    float arrowWidth = 7f - 2f * i;
                    chevron.draw(batch, x + width - 13f - arrowWidth / 2f, y + height / 2f + 1f - i, arrowWidth, 1f);
                }
            }
        };
        decorated.setLeftWidth(UiTheme.SPACE_M);
        decorated.setRightWidth(UiTheme.SPACE_XL);
        return decorated;
    }

    private void addField(Table table, String text, Actor input, float height) {
        table.add(new Label(text, theme.skin(), "hint")).left().padTop(UiTheme.SPACE_XS).padBottom(UiTheme.SPACE_XS);
        table.row();
        table.add(input).growX().minWidth(0).height(height).padBottom(UiTheme.SPACE_XS);
        table.row();
    }

    private Table wrappedHint(String text) {
        Table table = new Table();
        table.add(wrappedLabel(text, "hint")).growX().minWidth(0);
        return table;
    }

    private Label wrappedLabel(String text, String style) {
        Label label = new Label(text, theme.skin(), style);
        label.setWrap(true);
        label.setAlignment(Align.topLeft);
        return label;
    }

    private TextButton button(String text, String style, Runnable action) {
        TextButton button = new TextButton(text, theme.skin(), style);
        onChange(button, action);
        return button;
    }

    private static void onChange(Actor actor, Runnable action) {
        actor.addListener(new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor source) {
                action.run();
            }
        });
    }

    private void setError(String message) {
        error.setText(message);
        errorCell.height(message.isEmpty() ? 0f : 30f).padTop(message.isEmpty() ? 0f : UiTheme.SPACE_XS);
        window.invalidateHierarchy();
    }

    private void focus(TextField field) {
        if (field.getStage() != null) {
            reveal(field);
            field.getStage().setKeyboardFocus(field);
        }
    }

    private void reveal(Actor actor) {
        if (!actor.isDescendantOf(contents) || body.getStage() == null) return;
        window.validate();
        body.validate();
        Vector2 position = actor.localToAscendantCoordinates(contents, new Vector2());
        body.scrollTo(position.x, position.y, actor.getWidth(), actor.getHeight());
        body.updateVisualScroll();
    }

    private String requiredText(TextField field, String message) {
        String text = field.getText().strip();
        if (!text.isEmpty()) return text;
        focus(field);
        throw new IllegalArgumentException(message);
    }

    private static void collectFields(Actor actor, List<TextField> fields) {
        if (!actor.isVisible()) return;
        if (actor instanceof TextField field && !field.isDisabled()) fields.add(field);
        if (actor instanceof Group group) for (Actor child : group.getChildren()) collectFields(child, fields);
    }

    private static boolean belongsTo(Actor actor, Stage stage) {
        return actor != null && actor.getStage() == stage;
    }

    private static void closeLists(Actor actor) {
        if (actor instanceof SelectBox<?> box) {
            box.hideScrollPane();
            box.getScrollPane().remove();
        }
        if (actor instanceof Group group) for (Actor child : group.getChildren()) closeLists(child);
    }

    private static String kindLabel(Kind kind) {
        return switch (kind) {
            case INTEGER -> "Целое число";
            case BOOLEAN -> "Да / Нет";
            case ENUM -> "Строковый список";
        };
    }

    private static String quote(String text) {
        return "«" + text + "»";
    }
}
