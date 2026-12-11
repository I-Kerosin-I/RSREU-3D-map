# Доменная модель

Актуально на 11 декабря 2026 года. Исходники: [domain](domain/src/main/java/org/rsreu/map/domain). Слой использует только JDK и не содержит libGDX, HTTP или файлового ввода-вывода.

## Основная структура

```text
Campus → List<Building> → List<Floor> → List<Space>
```

| Тип | Основные компоненты |
|---|---|
| `Campus` | `buildings` |
| `Building` | `id: BuildingId`, `name`, `floors` |
| `Floor` | `id: FloorId`, `buildingId`, `level`, `heightMeters`, `spaces` |
| `Space` | Идентичность помещения, название, этаж, метаданные и свойства объекта |

Это Java records с валидацией в конструкторах. Сам по себе record не гарантирует глубокую неизменяемость вложенных коллекций. В Space редакторские списки и map копируются; при редактировании создаётся новый Space.

`Campus.getAllSpaces()` разворачивает иерархию для поиска. Методы `findBuilding`, `findFloor`, `findSpace` и `findSpaceByNodeName` обеспечивают поиск по идентификаторам и имени узла.

## Space: помещение и его паспорт

```java
public record Space(
    RoomId id,
    String displayName,
    FloorId floorId,
    SpaceType type,
    String modelNodeName,
    String description,
    String category,
    String subcategory,
    Integer seats,
    List<String> equipment,
    Map<String, String> attributes,
    boolean edited,
    ObjectType objectType,
    List<ObjectAttribute> objectAttributes
) {}
```

- `id`, `floorId` и `modelNodeName` определяют объект и его связь с моделью. Редактор паспорта их не меняет.
- `displayName` и `description` отображаются в интерфейсе и участвуют в поиске.
- `objectType` и `objectAttributes` — текущая редакторская модель.
- `type`, `category`, `subcategory`, `seats`, `equipment`, `attributes` сохранены для чтения старых данных.
- `edited=true` включает строку объекта в дерево. Импортированные записи с `false` остаются доступны поиску, подсказке и выбору.

`withObjectDetails()` возвращает новую запись с изменёнными названием, описанием, типом и атрибутами. Геометрия и идентичность сохраняются.

В Space нет AABB хитбокса. Мировые границы для picking кеширует `RoomPicker` в core, извлекая их из GLB.

## Типы и атрибуты

`SpaceType` — прежний enum: ROOM, CORRIDOR, STAIRS, ELEVATOR, ENTRANCE, RESTROOM, OTHER.

`ObjectType(id, name)` — расширяемый тип редактора: например «Аудитория», «Аудитория-амфитеатр», «WC». Для нового типа `ObjectType.named()` формирует ID через `ObjectCatalog.key()`. В отличие от ID помещений, ключи типов могут содержать кириллицу.

`ObjectAttribute(name, kind, value)` поддерживает:

| Kind | Java-значение | Пример |
|---|---|---|
| INTEGER | Integer | Количество мест: 20 |
| BOOLEAN | Boolean | Проектор: false |
| ENUM | Непустая String | Кафедра: ЭВМ |

Отсутствующий атрибут отличается от нуля и `false`. Конструктор проверяет вид значения.

`ObjectCatalog.from(campus)` собирает используемые типы, имена свойств, их виды и варианты ENUM из присвоенных объектам значений. Отдельного хранилища справочника нет. Если больше ни один объект не использует тип или вариант, он исчезает из каталога. Несовместимые виды одного свойства в одном типе отклоняются.

`Space.objectGroup()` вычисляет подгруппу дерева: кафедра для аудитории/амфитеатра, пол для WC. Остальные типы не получают такую подгруппу.

## Массовое редактирование

`SpaceEdit(name, changeDescription, description, type, assigned, removedKeys)` — описание изменений без зависимости от UI.

`applyTo(space)` сохраняет неотмеченные поля и индивидуальные атрибуты, удаляет только явно указанные свойства, затем добавляет назначенные. При смене типа прежние атрибуты не переносятся автоматически. Отдельный `changeDescription` позволяет отличить «не менять описание» от «очистить описание».

## Идентификаторы и координаты

`BuildingId`, `FloorId`, `RoomId` — record-обёртки над непустой строкой. В текущих ассетах:

- здание: `main`;
- этаж в манифесте: `2`, соответствующий контейнер GLB: `floor2`;
- помещение: `main_room_210`, соответствующий хитбокс: `main_room_210_hitbox`.

Идентификаторы помещений стабильны при переименовании. Формат — соглашение контента; конструкторы ID не реализуют полную проверку ASCII-шаблона.

`Point3` и `Bounds3` — независимые от движка геометрические типы. Система координат контента: метры, Y вверх. Конвертация в Vector3 выполняется в core.

## Навигационная модель: подготовлено, но не подключено

`NavigationNode` содержит ID, FloorId и Point3. `NavigationEdge` связывает два узла, хранит ID, EdgeType и признак двунаправленности. `NavigationGraph` умеет выдавать соседей и строить таблицу смежности. `Route` содержит узлы и длину.

Однако `Building` сейчас не содержит NavigationGraph; ManifestParser не связывает граф из JSON с доменом. `FindRouteUseCase` не выполняет A* и возвращает пустой результат. Эти типы — основа будущей функции, а не работающая навигация.

Порт доступа к Campus находится в [application/port/CampusRepository.java](application/src/main/java/org/rsreu/map/application/port/CampusRepository.java), его реализация — в core.
