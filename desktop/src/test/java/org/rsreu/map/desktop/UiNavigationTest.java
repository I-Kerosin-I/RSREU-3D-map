package org.rsreu.map.desktop;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Container;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.ui.Tree;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import org.rsreu.map.application.usecase.FindRoomsUseCase;
import org.rsreu.map.content.InMemoryCampusRepository;
import org.rsreu.map.controller.MapController;
import org.rsreu.map.domain.campus.Building;
import org.rsreu.map.domain.campus.Campus;
import org.rsreu.map.domain.campus.Floor;
import org.rsreu.map.domain.campus.ObjectAttribute;
import org.rsreu.map.domain.campus.ObjectType;
import org.rsreu.map.domain.campus.Space;
import org.rsreu.map.domain.model.BuildingId;
import org.rsreu.map.domain.model.FloorId;
import org.rsreu.map.domain.model.RoomId;
import org.rsreu.map.ui.ObjectBrowserPanel;
import org.rsreu.map.ui.SearchBar;
import org.rsreu.map.ui.UiTheme;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/** Обновление дерева и размеры строк, а также компактная симметричная компоновка значка поиска. */
public final class UiNavigationTest {

    public static void main(String[] args) {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("Navigation regression");
        config.setWindowedMode(640, 480);
        config.setInitialVisible(false);
        new Lwjgl3Application(new ApplicationAdapter() {
            @Override
            public void create() {
                try {
                    checkNavigation();
                    System.out.println("UiNavigationTest: all checks passed");
                } catch (Throwable error) {
                    failure.set(error);
                } finally {
                    Gdx.app.exit();
                }
            }
        }, config);
        if (failure.get() != null) throw new AssertionError(failure.get());
    }

    private static void checkNavigation() {
        UiTheme theme = new UiTheme();
        Stage stage = new Stage();
        try {
            Space first = room("346");
            Space second = room("344");
            InMemoryCampusRepository repository = new InMemoryCampusRepository(campus(first, second));
            MapController controller = new MapController(new FindRoomsUseCase(repository), repository);
            ObjectBrowserPanel browser = new ObjectBrowserPanel(theme, controller);
            ScrollPane browserPane = browser.getActor();
            Table root = new Table();
            root.setFillParent(true);
            root.add(browserPane).width(300).growY();
            stage.addActor(root);
            stage.draw();
            Container<?> firstRow = row(stage.getRoot(), "а.346");
            Container<?> secondRow = row(stage.getRoot(), "а.344");
            float x = firstRow.getX(), y = firstRow.getY();
            float width = firstRow.getWidth(), height = firstRow.getHeight(), nextY = secondRow.getY();
            Label label = (Label) firstRow.getActor();
            float labelX = label.getX();
            Object font = label.getStyle().font;
            require(labelX >= UiTheme.SPACE_S, "row text has horizontal padding");
            for (int i = 0; i < 5; i++) {
                hover(firstRow, true);
                stage.draw();
                checkRow(firstRow, secondRow, x, y, width, height, nextY);
                controller.selectObject(first);
                stage.draw();
                checkRow(firstRow, secondRow, x, y, width, height, nextY);
                require(label.getStyle().font == font && label.getStyle().fontColor.equals(UiTheme.ACCENT),
                    "selected row changes color, not typography");
                require(label.getX() == labelX, "selection never shifts text padding");
                controller.clearSelection();
                hover(firstRow, false);
                stage.draw();
                checkRow(firstRow, secondRow, x, y, width, height, nextY);
            }
            require(equalMetrics(theme.rowIdle(), theme.rowHover()) && equalMetrics(theme.rowHover(), theme.rowSelected()),
                "idle, hover and selection drawables have identical metrics");

            SearchBar search = new SearchBar(theme, controller);
            Table wrapper = (Table) search.getActor();
            wrapper.setSize(200, 36);
            wrapper.validate();
            Actor icon = wrapper.getChildren().get(0);
            require(Math.abs(icon.getX() - icon.getY()) < 0.5f, "magnifier left and vertical insets match");
            TextField field = (TextField) wrapper.getChildren().get(1);
            require(wrapper.getCell(field).getMinWidth() <= field.getPrefWidth() * 0.75f,
                "search text minimum width reduced by 25 percent");
            float iconX = icon.getX();
            wrapper.setSize(wrapper.getMinWidth(), 36);
            wrapper.validate();
            require(Math.abs(icon.getX() - iconX) < 0.5f, "search icon inset survives compression");
            checkTreeRefresh(controller, (Tree<?, ?>) browserPane.getActor());
            checkMultipleRows(controller, (Tree<?, ?>) browserPane.getActor(), stage);
            checkConfigurableGrouping(controller, (Tree<?, ?>) browserPane.getActor());
        } finally {
            stage.dispose();
            theme.dispose();
        }
    }

    private static void checkMultipleRows(MapController controller, Tree<?, ?> tree, Stage stage) {
        Space a = room("101"), b = room("102");
        controller.replaceCampus(campus(a, b));
        controller.setEditMode(true);
        controller.selectObject(a);
        stage.draw();
        com.badlogic.gdx.Input originalInput = Gdx.input;
        try {
            Gdx.input = (com.badlogic.gdx.Input) java.lang.reflect.Proxy.newProxyInstance(
                com.badlogic.gdx.Input.class.getClassLoader(), new Class<?>[]{com.badlogic.gdx.Input.class},
                (proxy, method, args) -> method.getName().equals("isKeyPressed")
                    && (args[0].equals(com.badlogic.gdx.Input.Keys.CONTROL_LEFT) || args[0].equals(com.badlogic.gdx.Input.Keys.CONTROL_RIGHT))
                    ? true : method.invoke(originalInput, args));
            clickRow(tree, row(stage.getRoot(), b.displayName()));
            require(controller.getState().selectedRoomIds().equals(List.of(a.id().value(), b.id().value())),
                "Ctrl-click in the tree extends the shared selection");
            require(tree.getSelection().size() == 2, "both tree rows stay selected");
            clickRow(tree, row(stage.getRoot(), a.displayName()));
            require(controller.getState().selectedRoomIds().equals(List.of(b.id().value())), "Ctrl-click toggles a tree row off");
        } finally {
            Gdx.input = originalInput;
            controller.setEditMode(false);
        }
    }

    private static void clickRow(Tree<?, ?> tree, Actor row) {
        com.badlogic.gdx.math.Vector2 point = row.localToAscendantCoordinates(tree,
            new com.badlogic.gdx.math.Vector2(row.getWidth() / 2, row.getHeight() / 2));
        // Настоящий обработчик дерева определяет узел по месту щелчка; передаём ему те же локальные координаты.
        for (var listener : tree.getListeners()) {
            if (listener instanceof com.badlogic.gdx.scenes.scene2d.utils.ClickListener click) {
                InputEvent event = new InputEvent();
                event.setButton(com.badlogic.gdx.Input.Buttons.LEFT);
                event.setStage(tree.getStage());
                click.clicked(event, point.x, point.y);
            }
        }
    }

    private static void checkTreeRefresh(MapController controller, Tree<?, ?> tree) {
        ObjectType laboratory = ObjectType.named("Лаборатория");
        Space room = object("001", "Старая аудитория", ObjectType.named("Аудитория").withGrouping("Кафедра"), true,
            option("Кафедра", "ЭВМ"));
        Space imported = object("002", "Импортированная", ObjectType.named("Аудитория").withGrouping("Кафедра"), false,
            option("Кафедра", "Математика"));
        Space stillImported = object("003", "Другая импортированная", ObjectType.named("Аудитория").withGrouping("Кафедра"), false,
            option("Кафедра", "ЭВМ"));
        Space wc = object("004", "Санузел", ObjectType.named("WC").withGrouping("Пол"), true,
            option("Пол", "Ж"));
        Space lab = object("005", "Лаборатория оптики", laboratory, true,
            option("Кафедра", "ЭВМ"), option("Пол", "Ж"));
        NavigationActions actions = new NavigationActions();
        controller.setMapActions(actions);
        controller.replaceCampus(campus(room, imported, stillImported, wc, lab));

        Tree.Node<?, ?, ?> department = branch(branch(tree.getRootNodes(), ObjectType.named("Аудитория").withGrouping("Кафедра").name()).getChildren(), "ЭВМ");
        require(department.getChildren().size == 1, "imported objects do not have tree rows");
        require(branch(tree.getRootNodes(), laboratory.name()).getChildren().size == 1
            && branch(branch(tree.getRootNodes(), laboratory.name()).getChildren(), lab.displayName()).getChildren().isEmpty(),
            "department and gender do not subdivide a custom type");
        Tree.Node<?, ?, ?> wcBranch = branch(tree.getRootNodes(), ObjectType.named("WC").withGrouping("Пол").name());
        branch(wcBranch.getChildren(), "Ж");
        wcBranch.setExpanded(false);
        department.setExpanded(true);
        String departmentId = MapController.objectGroupId(room);
        controller.selectCategory(ObjectType.named("Аудитория").withGrouping("Кафедра").id(), departmentId);
        controller.search("зарегистрирована");
        require(controller.getState().searchResults().isEmpty(), "active query begins with no match");
        require(actions.group.equals(Set.of(room.modelNodeName(), stillImported.modelNodeName())),
            "group visualization starts with matching objects only");

        Space registered = object("002", "Уже зарегистрирована", ObjectType.named("Аудитория").withGrouping("Кафедра"), true,
            option("Кафедра", "эвм"));
        controller.replaceCampus(campus(room, registered, stillImported, wc, lab));
        department = branch(branch(tree.getRootNodes(), ObjectType.named("Аудитория").withGrouping("Кафедра").name()).getChildren(), "ЭВМ");
        require(department.isExpanded() && selected(tree, department), "expanded, selected group survives refresh");
        require(!branch(tree.getRootNodes(), ObjectType.named("WC").withGrouping("Пол").name()).isExpanded(),
            "other collapsed type survives refresh");
        require(department.getChildren().size == 2, "first registration appears and equivalent subgroup keys merge");
        branch(department.getChildren(), registered.displayName());
        require(controller.getState().searchResults().equals(List.of(registered)), "active query refreshes after saving");
        require(actions.group.equals(Set.of(room.modelNodeName(), registered.modelNodeName(), stillImported.modelNodeName())),
            "group visualization includes imported objects without tree rows");

        controller.selectObject(room);
        Space moved = object("001", "Переименованный санузел", ObjectType.named("WC").withGrouping("Пол"), true,
            option("Пол", "Ж"));
        controller.replaceCampus(campus(moved, registered, stillImported, wc, lab));
        wcBranch = branch(tree.getRootNodes(), ObjectType.named("WC").withGrouping("Пол").name());
        Tree.Node<?, ?, ?> gender = branch(wcBranch.getChildren(), "Ж");
        require(wcBranch.isExpanded() && gender.isExpanded(), "the selected room's new path is opened");
        require(selected(tree, branch(gender.getChildren(), moved.displayName())) && actions.roomFocusCalls == 1,
            "a renamed and moved room stays selected without a new camera flight");

        controller.selectCategory(ObjectType.named("Аудитория").withGrouping("Кафедра").id(), departmentId);
        require(actions.group.equals(Set.of(registered.modelNodeName(), stillImported.modelNodeName())),
            "group visualization excludes objects moved out of the type");
        Space addedType = object("006", "Пульт", ObjectType.named("Аппаратная"), true);
        controller.replaceCampus(campus(moved, registered, stillImported, wc, lab, addedType));
        branch(tree.getRootNodes(), addedType.objectType().name());
        require(controller.getState().selectedCategoryId().equals(ObjectType.named("Аудитория").withGrouping("Кафедра").id()),
            "viewing a group survives registering a different type");
        controller.replaceCampus(campus(moved, stillImported, wc, lab, addedType));
        require(controller.getState().selectedCategoryId() == null && tree.getSelection().isEmpty()
            && actions.clearFocusCalls == 1, "removing the last edited object clears selection of its group");
        require(controller.getState().searchResults().isEmpty(), "active query drops deleted results");
    }

    private static void checkConfigurableGrouping(MapController controller, Tree<?, ?> tree) {
        controller.setEditMode(false);
        ObjectType type = ObjectType.named("Датчик").withGrouping("Включён");
        Space a = object("s1", "Первый", type, true,
            new ObjectAttribute("Включён", ObjectAttribute.Kind.BOOLEAN, false),
            new ObjectAttribute("Канал", ObjectAttribute.Kind.INTEGER, 0));
        Space b = object("s2", "Второй", type, true,
            new ObjectAttribute("Включён", ObjectAttribute.Kind.BOOLEAN, true),
            new ObjectAttribute("Канал", ObjectAttribute.Kind.INTEGER, 2));
        Space c = object("s3", "Без атрибута", type, true);
        NavigationActions actions = new NavigationActions();
        controller.setMapActions(actions);
        controller.replaceCampus(campus(a, b, c));
        var typeBranch = branch(tree.getRootNodes(), type.name());
        require(branch(typeBranch.getChildren(), "Нет").getChildren().size == 1, "false creates a group");
        require(branch(typeBranch.getChildren(), "Да").getChildren().size == 1, "true creates a group");
        branch(typeBranch.getChildren(), c.displayName());
        controller.selectCategory(type.id(), MapController.objectGroupId(a));
        require(actions.group.equals(Set.of(a.modelNodeName())), "3D selection matches the grouping attribute");
        ObjectType channel = type.withGrouping("Канал");
        controller.replaceCampus(campus(a.withObjectDetails(a.displayName(), null, channel, a.objectAttributes()),
            b.withObjectDetails(b.displayName(), null, channel, b.objectAttributes()), object("s3", c.displayName(), channel, true)));
        typeBranch = branch(tree.getRootNodes(), type.name());
        branch(typeBranch.getChildren(), "0");
        branch(typeBranch.getChildren(), "2");
        require(controller.getState().selectedCategoryId() == null, "changing grouping clears a selected group that no longer exists");
        ObjectType plain = type.withGrouping(null);
        controller.replaceCampus(campus(a.withObjectDetails(a.displayName(), null, plain, a.objectAttributes()),
            b.withObjectDetails(b.displayName(), null, plain, b.objectAttributes())));
        typeBranch = branch(tree.getRootNodes(), type.name());
        require(typeBranch.getChildren().size == 2, "without grouping the tree contains only object rows");
        branch(typeBranch.getChildren(), a.displayName());
        branch(typeBranch.getChildren(), b.displayName());
    }

    private static boolean selected(Tree<?, ?> tree, Tree.Node<?, ?, ?> node) {
        return tree.getSelection().first() == node
            && ((Label) ((Container<?>) node.getActor()).getActor()).getStyle().fontColor.equals(UiTheme.ACCENT);
    }

    private static Tree.Node<?, ?, ?> branch(Iterable<?> nodes, String text) {
        for (Object item : nodes) {
            Tree.Node<?, ?, ?> node = (Tree.Node<?, ?, ?>) item;
            Label label = (Label) ((Container<?>) node.getActor()).getActor();
            if (label.getText().toString().equals(text)) return node;
        }
        throw new AssertionError("Missing tree row: " + text);
    }

    private static Campus campus(Space... spaces) {
        BuildingId buildingId = new BuildingId("main");
        Floor floor = new Floor(new FloorId("3"), buildingId, 3, 3f, List.of(spaces));
        return new Campus(List.of(new Building(buildingId, "Главный корпус", List.of(floor))));
    }

    private static ObjectAttribute option(String name, String value) {
        return new ObjectAttribute(name, ObjectAttribute.Kind.ENUM, value);
    }

    private static Space object(String id, String name, ObjectType type, boolean edited, ObjectAttribute... attributes) {
        return new Space(new RoomId(id), name, new FloorId("3"), "main_room_" + id + "_hitbox",
            null, edited, type, List.of(attributes));
    }

    private static Space room(String number) {
        return object(number, "а." + number, ObjectType.named("Аудитория").withGrouping("Кафедра"), true);
    }

    private static final class NavigationActions implements MapController.MapActions {
        private int roomFocusCalls;
        private int clearFocusCalls;
        private Set<String> group = Set.of();

        @Override
        public void focusRoom(String hitboxNodeName) {
            roomFocusCalls++;
        }

        @Override
        public void focusCategory(List<String> hitboxNodeNames) {
            group = Set.copyOf(hitboxNodeNames);
        }

        @Override
        public void clearFocus() {
            clearFocusCalls++;
        }
    }

    private static void checkRow(Container<?> first, Container<?> second, float x, float y,
                                 float width, float height, float nextY) {
        require(first.getX() == x && first.getY() == y && first.getWidth() == width && first.getHeight() == height,
            "row bounds stay fixed during hover and selection");
        require(second.getY() == nextY, "neighboring tree rows never move");
    }

    private static Container<?> row(Group group, String text) {
        for (Actor actor : group.getChildren()) {
            if (actor instanceof Container<?> container && container.getActor() instanceof Label label
                && label.getText().toString().equals(text)) return container;
            if (actor instanceof Group child) {
                Container<?> result = row(child, text);
                if (result != null) return result;
            }
        }
        return null;
    }

    private static void hover(Actor actor, boolean entering) {
        InputEvent event = new InputEvent();
        event.setType(entering ? InputEvent.Type.enter : InputEvent.Type.exit);
        event.setStage(actor.getStage());
        event.setPointer(-1);
        actor.fire(event);
    }

    private static boolean equalMetrics(Drawable a, Drawable b) {
        return a.getMinWidth() == b.getMinWidth() && a.getMinHeight() == b.getMinHeight()
            && a.getLeftWidth() == b.getLeftWidth() && a.getRightWidth() == b.getRightWidth()
            && a.getTopHeight() == b.getTopHeight() && a.getBottomHeight() == b.getBottomHeight();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
