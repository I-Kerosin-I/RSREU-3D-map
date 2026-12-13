package org.rsreu.map.ui;

import com.badlogic.gdx.Input;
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
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox;
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.UIUtils;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Array;

import org.rsreu.map.application.usecase.SaveRoomsUseCase.Request;
import org.rsreu.map.domain.campus.ObjectAttribute;
import org.rsreu.map.domain.campus.ObjectAttribute.Kind;
import org.rsreu.map.domain.campus.ObjectCatalog;
import org.rsreu.map.domain.campus.ObjectCatalog.AttributeDefinition;
import org.rsreu.map.domain.campus.ObjectType;
import org.rsreu.map.domain.campus.Space;
import org.rsreu.map.domain.campus.SpaceEdit;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Закреплённый редактор выбора. Массовые изменения затрагивают только явно включённые поля и атрибуты. */
public final class RoomEditorPanel {

    @FunctionalInterface
    public interface SaveHandler {
        /** Исключение оставляет форму и её черновик без изменений. */
        void onSave(Request request) throws Exception;
    }

    private static final float GAP = UiTheme.SPACE_S;
    private static final float FIELD_HEIGHT = UiTheme.CONTROL_H;

    private static final Choice<ObjectType> TYPE_PLACEHOLDER = new Choice<>("Выберите тип", null);
    private static final Choice<ObjectType> NEW_TYPE = new Choice<>("Добавить тип…", null);
    private static final Choice<AttributeDefinition> ATTRIBUTE_PLACEHOLDER = new Choice<>("Добавить атрибут…", null);
    private static final Choice<AttributeDefinition> NEW_ATTRIBUTE = new Choice<>("Создать атрибут…", null);
    private static final Choice<Kind> KIND_PLACEHOLDER = new Choice<>("Выберите вид", null);
    private static final Choice<String> VALUE_PLACEHOLDER = new Choice<>("Выберите значение", null);
    private static final Choice<String> NEW_OPTION = new Choice<>("Добавить значение…", null);

    // Команды и заполнители не маскируются строками под значения каталога.
    private record Choice<T>(String label, T value) {
        @Override public String toString() { return label; }
    }

    private final UiTheme theme;
    private final SaveHandler saveHandler;
    private final Table panel;
    private final Table header;
    private final Label selectionLabel;
    private final Container<Actor> formSlot = new Container<Actor>().fill().minSize(0f);
    private final Table form;
    private final CheckBox applyName;
    private final CheckBox applyDescription;
    private final CheckBox applyType;
    private final Table bulkOptions;
    private final Container<Table> bulkOptionsSlot = new Container<Table>().fillX().minWidth(0);
    private Cell<Actor> collapseCell;
    private List<Space> originals = List.of();
    private boolean loading;
    private boolean bulk;
    private boolean dirty;
    private SelectBox<?> activeDropdown;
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
    private String floorId;

    public RoomEditorPanel(UiTheme theme, SaveHandler saveHandler) {
        this.theme = theme;
        this.saveHandler = saveHandler;
        divider = theme.flat(UiTheme.BORDER);
        selectStyle = new SelectBox.SelectBoxStyle(theme.skin().get(SelectBox.SelectBoxStyle.class));
        Drawable chevron = theme.flat(UiTheme.TEXT_SECONDARY);
        selectStyle.background = selectorBackground(selectStyle.background, chevron);
        selectStyle.backgroundOver = selectorBackground(selectStyle.backgroundOver, chevron);
        selectStyle.backgroundOpen = selectorBackground(selectStyle.backgroundOpen, chevron);

        panel = new Table() {
            @Override public void act(float delta) {
                super.act(delta);
                if (activeDropdown != null && activeDropdown.getScrollPane().getStage() == getStage()
                    && activeDropdown.getList().isTouchable() && getStage() != null) {
                    getStage().setScrollFocus(activeDropdown.getScrollPane());
                }
            }
        };
        panel.setBackground(theme.rightPanelBackground());
        panel.pad(UiTheme.SPACE_M, UiTheme.SPACE_S, UiTheme.SPACE_M, UiTheme.SPACE_S);
        panel.setTouchable(com.badlogic.gdx.scenes.scene2d.Touchable.enabled);
        panel.addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) { return true; }
        });
        header = new Table();
        header.add(new Label("Редактор", theme.skin(), "title")).growX().left();
        selectionLabel = wrappedLabel("Выберите объект в дереве или на карте. Ctrl+клик — выбрать несколько.", "hint");
        panel.add(header).growX();
        panel.row();
        panel.add(selectionLabel).growX().minWidth(0).padTop(GAP).padBottom(GAP);
        panel.row();
        panel.add(formSlot).grow().minSize(0f);
        form = new Table();
        applyName = new CheckBox(" Изменить название", theme.skin());
        applyDescription = new CheckBox(" Изменить описание", theme.skin());
        applyType = new CheckBox(" Изменить тип", theme.skin());
        bulkOptions = new Table().left();
        bulkOptions.add(applyName).left().row();
        bulkOptions.add(applyType).left().row();
        bulkOptions.add(applyDescription).left();

        idField = textField("Идентификатор объекта");
        nameField = textField("Название объекта");
        descriptionArea = new TextArea("", theme.skin());
        descriptionArea.setOnlyFontChars(false);
        descriptionArea.setFocusTraversal(false);
        descriptionArea.setMessageText("Можно оставить пустым");

        typeSelect = selectBox();
        newTypeName = textField("Название типа");
        onChange(typeSelect, () -> {
            if (bulk && !loading) applyType.setChecked(true);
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
        contents.add(bulkOptionsSlot).growX().minWidth(0);
        contents.row();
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

        body = new ContentScrollPane(contents, theme.skin(), false);
        body.setScrollingDisabled(true, false);
        body.setFadeScrollBars(false);
        body.setOverscroll(false, false);
        body.setFlickScroll(false);
        form.add(new Image(divider)).growX().height(1f);
        form.row();
        form.add(body).grow().minSize(0f).prefSize(0f);
        form.row();
        form.add(new Image(divider)).growX().height(1f);
        form.row();

        error = wrappedLabel("", "error");
        Container<Label> errorClip = new Container<>(error).fill().minSize(0f).clip();
        errorCell = form.add(errorClip).growX().minWidth(0).height(0f);
        form.row();
        Table actions = new Table();
        actions.add(button("Сбросить", "default", this::reset)).height(FIELD_HEIGHT).padRight(GAP);
        actions.add(button("Сохранить", "primary", this::save)).height(FIELD_HEIGHT);
        form.add(actions).right().padTop(GAP);
        configureInput();
    }

    public Actor getActor() { return panel; }

    public void setCollapseButton(Actor button) {
        if (collapseCell == null) collapseCell = header.add(button).size(28f, 36f).padLeft(GAP);
        else collapseCell.setActor(button);
    }

    public void setVisible(boolean visible) {
        if (!visible) {
            closeLists(panel);
            activeDropdown = null;
            Stage stage = panel.getStage();
            if (stage != null && stage.getKeyboardFocus() != null && stage.getKeyboardFocus().isDescendantOf(panel)) {
                stage.setKeyboardFocus(null);
            }
        }
        panel.setVisible(visible);
        panel.setTouchable(visible ? com.badlogic.gdx.scenes.scene2d.Touchable.enabled : com.badlogic.gdx.scenes.scene2d.Touchable.disabled);
    }

    /** Поиск и несвязанные обновления интерфейса не должны заменять редактируемый черновик. */
    public void showSelection(List<Space> spaces, ObjectCatalog catalog) {
        if (originals.equals(spaces) && this.catalog != null) return;
        loadSelection(spaces, catalog);
    }

    private void reset() {
        loadSelection(originals, catalog);
    }

    private void loadSelection(List<Space> spaces, ObjectCatalog catalog) {
        closeLists(panel);
        activeDropdown = null;
        Stage stage = panel.getStage();
        if (stage != null && stage.getKeyboardFocus() != null && stage.getKeyboardFocus().isDescendantOf(panel)) {
            stage.setKeyboardFocus(null);
        }
        loading = true;
        originals = List.copyOf(spaces);
        original = spaces.isEmpty() ? null : spaces.get(0);
        this.catalog = catalog;
        bulk = spaces.size() > 1;
        bulkOptionsSlot.setActor(bulk ? bulkOptions : null);
        dirty = false;
        types.clear();
        drafts.clear();
        attributesSlot.setActor(null);
        applyName.setChecked(false);
        applyDescription.setChecked(false);
        applyType.setChecked(false);
        if (spaces.isEmpty()) {
            selectionLabel.setText("Выберите объект в дереве или на карте. Ctrl+клик — выбрать несколько.");
            formSlot.setActor(null);
            loading = false;
            return;
        }
        floorId = original.floorId().value();
        for (ObjectType type : catalog.types()) types.putIfAbsent(type.id(), type);
        for (Space space : spaces) if (space.objectType() != null) types.putIfAbsent(space.objectType().id(), space.objectType());
        ObjectType commonType = spaces.stream().allMatch(space -> java.util.Objects.equals(space.objectType(), original.objectType()))
            ? original.objectType() : null;
        idField.setDisabled(true);
        idField.setText(bulk ? "Выбрано объектов: " + spaces.size() : original.id().value());
        nameField.setText(bulk && spaces.stream().anyMatch(space -> !space.displayName().equals(original.displayName())) ? "" : original.displayName());
        nameField.setMessageText(bulk ? "Разные значения — без изменений" : "Название объекта");
        String description = original.description() == null ? "" : original.description();
        descriptionArea.setText(bulk && spaces.stream().anyMatch(space -> !java.util.Objects.equals(space.description(), original.description())) ? "" : description);
        boolean mixedDescription = bulk && spaces.stream().anyMatch(space -> !java.util.Objects.equals(space.description(), original.description()));
        descriptionArea.setMessageText(mixedDescription ? "Разные значения — без изменений" : "Можно оставить пустым");
        newTypeName.setText("");
        selectionLabel.setText(bulk ? "Выбрано объектов: " + spaces.size() + ". Отметьте поля для изменения у всех."
            : original.displayName() + " · этаж " + floorId);
        refreshTypeItems(commonType);
        updateType();
        setError("");
        formSlot.setActor(form);
        body.setScrollY(0f);
        body.updateVisualScroll();
        loading = false;
    }

    private void configureInput() {
        onChange(nameField, () -> { if (!loading && bulk) applyName.setChecked(true); });
        onChange(descriptionArea, () -> { if (!loading && bulk) applyDescription.setChecked(true); });
        form.addListener(new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) {
                if (!loading) dirty = true;
            }
        });
        form.addCaptureListener(new InputListener() {
            @Override public boolean keyDown(InputEvent event, int keycode) {
                if (keycode != Input.Keys.TAB) return false;
                List<TextField> fields = new ArrayList<>();
                collectFields(contents, fields);
                if (fields.isEmpty()) return false;
                int index = fields.indexOf(form.getStage().getKeyboardFocus());
                int next = UIUtils.shift() ? (index <= 0 ? fields.size() - 1 : index - 1) : (index + 1) % fields.size();
                focus(fields.get(next));
                event.stop();
                return true;
            }
        });
    }

    public boolean hasUnsavedChanges() { return dirty; }

    private void refreshTypeItems(ObjectType selectedType) {
        Array<Choice<ObjectType>> entries = new Array<>();
        Choice<ObjectType> placeholder = bulk && selectedType == null ? new Choice<>("Разные типы — без изменений", null) : TYPE_PLACEHOLDER;
        entries.add(placeholder);
        Choice<ObjectType> selected = placeholder;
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
        if (bulk) applyType.setChecked(true);
        updateType();
    }

    private void updateType() {
        Choice<ObjectType> choice = typeSelect.getSelected();
        ObjectType type = choice.value();
        newTypeSlot.setActor(choice == NEW_TYPE ? newTypeForm : null);
        newTypeSlot.padTop(choice == NEW_TYPE ? UiTheme.SPACE_XS : 0f);
        AttributeDraft draft = type == null ? null : drafts.computeIfAbsent(type.id(), key -> {
            List<ObjectAttribute> attributes = initialAttributes(type);
            return new AttributeDraft(type, attributes);
        });
        attributesSlot.setActor(draft == null ? wrappedHint("Сначала выберите тип объекта.") : draft.table);

        boolean discardsOriginal = type != null && originals.stream().anyMatch(space ->
            !hasType(space, type) && !space.objectAttributes().isEmpty());
        warning.setText("При смене типа атрибуты прежнего типа будут удалены у соответствующих объектов.");
        warningSlot.setActor(discardsOriginal ? warning : null);
        warningSlot.padBottom(discardsOriginal ? GAP : 0f);
        setError("");
    }

    private List<ObjectAttribute> initialAttributes(ObjectType type) {
        if (!bulk) return isOriginalType(type) ? original.objectAttributes() : List.of();
        Map<String, ObjectAttribute> union = new LinkedHashMap<>();
        originals.stream().filter(space -> hasType(space, type))
            .flatMap(space -> space.objectAttributes().stream()).forEach(attribute -> union.putIfAbsent(attribute.key(), attribute));
        return List.copyOf(union.values());
    }

    private Object commonValue(ObjectAttribute attribute) {
        return originals.stream().allMatch(space -> space.objectAttributes().contains(attribute)) ? attribute.value() : null;
    }

    private boolean isOriginalType(ObjectType type) {
        return original != null && hasType(original, type);
    }

    private static boolean hasType(Space space, ObjectType type) {
        return space.objectType() != null && type != null && space.objectType().id().equals(type.id());
    }

    private void save() {
        try {
            ObjectType type = typeSelect.getSelected().value();
            if ((!bulk || applyType.isChecked()) && type == null) {
                throw new IllegalArgumentException("Object type must be selected and fully defined.");
            }
            String description = descriptionArea.getText();
            AttributeDraft draft = type == null ? null : drafts.get(type.id());
            boolean groupingChanged = draft != null && !java.util.Objects.equals(type.groupBy(), draft.groupingAttribute);
            if (draft != null) type = type.withGrouping(draft.groupingAttribute);
            if (bulk) {
                List<ObjectAttribute> assigned = draft == null ? List.of() : draft.buildAttributes();
                java.util.Set<String> removed = draft == null ? java.util.Set.of() : draft.removedKeys;
                if (!applyName.isChecked() && !applyDescription.isChecked() && !applyType.isChecked()
                    && assigned.isEmpty() && removed.isEmpty() && !groupingChanged) {
                    throw new IllegalArgumentException("At least one change is required for the selected objects.");
                }
                SpaceEdit edit = new SpaceEdit(applyName.isChecked() ? requiredText(nameField, "Object name cannot be blank.") : null,
                    applyDescription.isChecked(), description.isBlank() ? null : description,
                    applyType.isChecked() || groupingChanged ? type : null, assigned, removed);
                saveHandler.onSave(Request.bulk(originals, edit));
            } else {
                String name = requiredText(nameField, "Object name cannot be blank.");
                saveHandler.onSave(Request.single(original, name, description.isBlank() ? null : description,
                    type, drafts.get(type.id()).buildAttributes()));
            }
            dirty = false;
            setError("");
        } catch (Exception ex) {
            setError(ex.getMessage() == null || ex.getMessage().isBlank() ? ex.toString() : ex.getMessage());
        }
    }

    /** Хранит сами элементы управления, чтобы смена типа сохраняла даже незавершённый текст и выбор. */
    private final class AttributeDraft {
        private final Table table = new Table();
        private final Table rowsTable = new Table();
        private final Map<String, AttributeDefinition> definitions = new LinkedHashMap<>();
        private final Map<String, AttributeRow> rows = new LinkedHashMap<>();
        private final java.util.Set<String> removedKeys = new java.util.LinkedHashSet<>();
        private final SelectBox<Choice<AttributeDefinition>> addSelect = selectBox();
        private final Container<Table> customSlot = new Container<Table>().fillX().minWidth(0);
        private final Table customForm = new Table();
        private final TextField customName = textField("Название атрибута");
        private final SelectBox<Choice<Kind>> customKind = selectBox();
        private final Label emptyHint = wrappedLabel("Нет заданных атрибутов. Их можно добавить ниже.", "hint");
        private final SelectBox<Choice<String>> groupingSelect = selectBox();
        private String groupingAttribute;

        AttributeDraft(ObjectType type, List<ObjectAttribute> initial) {
            groupingAttribute = type.groupBy();
            groupingSelect.setName("room-type-grouping");
            for (AttributeDefinition definition : catalog.attributes(type)) {
                definitions.putIfAbsent(ObjectCatalog.key(definition.name()), definition);
            }
            for (ObjectAttribute attribute : initial) {
                String key = ObjectCatalog.key(attribute.name());
                AttributeDefinition definition = definitions.computeIfAbsent(key, ignored -> new AttributeDefinition(
                    attribute.name(), attribute.kind(), attribute.kind() == Kind.ENUM ? List.of((String) attribute.value()) : List.of()));
                rows.put(key, new AttributeRow(this, definition, bulk ? commonValue(attribute) : attribute.value(), false));
            }

            customKind.setItems(KIND_PLACEHOLDER, new Choice<>(kindLabel(Kind.INTEGER), Kind.INTEGER),
                new Choice<>(kindLabel(Kind.BOOLEAN), Kind.BOOLEAN), new Choice<>(kindLabel(Kind.ENUM), Kind.ENUM));
            customForm.setBackground(theme.cardBackground());
            customForm.pad(GAP);
            customForm.add(customName).colspan(2).growX().minWidth(0).height(FIELD_HEIGHT).padBottom(UiTheme.SPACE_XS);
            customForm.row();
            customForm.add(customKind).growX().minWidth(0).height(FIELD_HEIGHT);
            customForm.add(button("Добавить", "compact", this::addCustom)).height(FIELD_HEIGHT).padLeft(GAP);

            addField(table, "Группировать тип по", groupingSelect, FIELD_HEIGHT);
            table.add(wrappedLabel("Общая настройка для всех объектов этого типа.", "hint")).growX().minWidth(0).padBottom(GAP);
            table.row();
            onChange(groupingSelect, () -> groupingAttribute = groupingSelect.getSelected().value());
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
            refreshGrouping();
            updateCustomForm();
        }

        private void refreshGrouping() {
            Map<String, String> names = new LinkedHashMap<>();
            definitions.values().forEach(def -> names.putIfAbsent(ObjectCatalog.key(def.name()), def.name()));
            rows.values().forEach(row -> names.putIfAbsent(ObjectCatalog.key(row.definition.name()), row.definition.name()));
            if (groupingAttribute != null) names.putIfAbsent(ObjectCatalog.key(groupingAttribute), groupingAttribute);
            Choice<String> none = new Choice<>("Без группировки", null);
            Array<Choice<String>> choices = new Array<>();
            choices.add(none);
            Choice<String> selected = none;
            for (String name : names.values()) {
                Choice<String> choice = new Choice<>(name, name);
                choices.add(choice);
                if (groupingAttribute != null && ObjectCatalog.key(name).equals(ObjectCatalog.key(groupingAttribute))) selected = choice;
            }
            groupingSelect.setItems(choices);
            groupingSelect.setSelected(selected);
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
            AttributeRow row = new AttributeRow(this, definition, null, true);
            rows.put(ObjectCatalog.key(definition.name()), row);
            removedKeys.remove(ObjectCatalog.key(definition.name()));
            addSelect.setSelected(ATTRIBUTE_PLACEHOLDER);
            refreshRows();
            setError("");
            if (row.textValue != null && row.textValue.hasParent()) focus(row.textValue);
            else reveal(row.table);
        }

        private void removeRow(AttributeDefinition definition) {
            rows.remove(ObjectCatalog.key(definition.name()));
            if (bulk) removedKeys.add(ObjectCatalog.key(definition.name()));
            dirty = true;
            refreshRows();
            setError("");
        }

        private List<ObjectAttribute> buildAttributes() {
            if (addSelect.getSelected() == NEW_ATTRIBUTE
                && (!customName.getText().isBlank() || customKind.getSelected().value() != null)) {
                reveal(customForm);
                throw new IllegalArgumentException("Attribute definition is incomplete; complete it or close its form using the list.");
            }
            List<ObjectAttribute> result = new ArrayList<>(rows.size());
            for (AttributeRow row : rows.values()) if (!bulk || row.applyToAll.isChecked()) result.add(row.build());
            return result;
        }
    }

    private final class AttributeRow {
        private final AttributeDefinition definition;
        private final CheckBox applyToAll;
        private final Table table = new Table();
        private final TextField textValue;
        private final SelectBox<Choice<Boolean>> booleanValue;
        private final SelectBox<Choice<String>> enumValue;

        AttributeRow(AttributeDraft draft, AttributeDefinition definition, Object initial, boolean added) {
            this.definition = definition;
            applyToAll = new CheckBox(" Применить ко всем", theme.skin());
            applyToAll.setChecked(added);
            table.setBackground(theme.cardBackground());
            table.pad(GAP);

            if (bulk) {
                table.add(applyToAll).colspan(2).left().padBottom(UiTheme.SPACE_XS);
                table.row();
            }
            Label title = wrappedLabel(definition.name(), "secondary");
            TextButton remove = button(bulk ? "Убрать у всех" : "Убрать", "link", () -> draft.removeRow(definition));
            table.add(title).growX().minWidth(0).left();
            table.add(remove).right().padLeft(UiTheme.SPACE_XS);
            table.row();
            Label kind = new Label(kindLabel(definition.kind()) + (bulk && initial == null ? " · разные значения" : ""), theme.skin(), "hint");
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
            if (bulk) {
                if (textValue != null) onChange(textValue, () -> applyToAll.setChecked(true));
                if (booleanValue != null) onChange(booleanValue, () -> applyToAll.setChecked(true));
                if (enumValue != null) onChange(enumValue, () -> applyToAll.setChecked(true));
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
                        throw new IllegalArgumentException("A valid integer is required for " + attribute + ". Remove the attribute if no value is intended.");
                    }
                }
                case BOOLEAN -> {
                    Boolean selected = booleanValue.getSelected().value();
                    if (selected == null) {
                        reveal(table);
                        throw new IllegalArgumentException("A boolean value is required for " + attribute + ". Remove the attribute if no value is intended.");
                    }
                    yield selected;
                }
                case ENUM -> {
                    Choice<String> selected = enumValue.getSelected();
                    if (selected == NEW_OPTION) {
                        String entered = requiredText(textValue, "A nonblank value is required for " + attribute + ". Remove the attribute if no value is intended.");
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
                        throw new IllegalArgumentException("A selected value is required for " + attribute + ". Remove the attribute if no value is intended.");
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
        form.invalidateHierarchy();
    }

    private void focus(TextField field) {
        if (field.getStage() != null) {
            reveal(field);
            field.getStage().setKeyboardFocus(field);
        }
    }

    private void reveal(Actor actor) {
        if (!actor.isDescendantOf(contents) || body.getStage() == null) return;
        form.validate();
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
