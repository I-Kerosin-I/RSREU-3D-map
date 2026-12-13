# Структура проекта

Актуально на 12 декабря 2026 года. Здесь перечислены существующие подсистемы; полная связь классов описана в [архитектуре приложения](docs/03_Архитектура_приложения.md).

## Каталоги

```text
RSREU 3D Map/
├── pom.xml
├── domain/src/main/java/org/rsreu/map/domain/
│   ├── campus/       Campus, Building, Floor, Space, SpaceEdit,
│   │                 ObjectType, ObjectAttribute, ObjectCatalog
│   ├── model/        BuildingId, FloorId, RoomId
│   ├── geometry/     Point3, Bounds3
│   └── navigation/   NavigationNode, NavigationEdge, NavigationGraph, Route, EdgeType
├── application/src/main/java/org/rsreu/map/application/
│   ├── port/         CampusRepository, CampusStore
│   └── usecase/      FindRoomsUseCase, SaveRoomsUseCase
├── application/src/test/java/       Проверки сценариев без движка и файлов
├── core/src/main/java/org/rsreu/map/
│   ├── MapGame.java
│   ├── controller/   MapController, MapUiState
│   ├── content/      ManifestLoader, ManifestParser, ManifestStore,
│   │                 InMemoryCampusRepository, ContentValidator
│   ├── input/        CameraInputController, WorkArea, Picking, RoomPicker
│   ├── render/       SceneLoader, RoomHighlighter, RoomMaterialManager,
│   │                 BuildingRenderPasses, BuildingSceneManager,
│   │                 BuildingShaderProvider, BuildingRenderableSorter,
│   │                 EdgeHighlighter, BuildingRenderer, RouteRenderer
│   ├── ui/           MapHud, панели, дерево, SearchDropdown, UiTheme
│   └── schedule/     ScheduleSource, RsreuScheduleService, ScheduleRoomResolver,
│                     модели результата, занятий, вариантов и ссылок на аудитории
├── core/src/test/java/              Проверки данных, выделения, рендера, расписания
├── desktop/src/main/java/org/rsreu/map/desktop/
│   └── DesktopLauncher.java
├── desktop/src/test/java/           Проверки UI в окне LWJGL3
├── assets/
│   ├── manifest.json
│   ├── models/MainCampus.glb
│   ├── fonts/                       PT Sans и лицензия OFL
│   └── icons/                       PNG-иконки окна
└── docs/
    ├── 01_История_создания.md
    ├── 02_Технологический_стек.md
    ├── 03_Архитектура_приложения.md
    └── UML/                         8 схем: UML, SVG, PNG и index.html
```

## Где искать нужное поведение

| Задача | Точка входа |
|---|---|
| Понять создание зависимостей | `MapGame.create()` |
| Понять один кадр | `MapGame.render()` |
| Найти обработку выбора | `MapController.selectObject()`, `RoomHighlighter.onClick()` |
| Найти изоляцию этажа | `FloorSelector`, `MapController.selectFloor()`, `RoomMaterialManager.selectFloor()` |
| Изменение метаданных | `RoomEditorPanel`, `SaveRoomsUseCase`, `SpaceEdit`, `Campus.withUpdatedSpaces()`, `ManifestStore.save(Campus)` |
| Расписание и поисковые списки | `SchedulePanel`, `SearchDropdown`, `RsreuScheduleService` |
| Переход от занятия к карте | `MapHud`, `ScheduleRoomResolver.find()` |
| Прозрачность и видимость линий | `BuildingSceneManager`, `BuildingRenderPasses`, `BuildingShaderProvider` |

`BuildingRenderer` — прежняя обёртка над ModelBatch, основной путь MapGame её не использует. `RouteRenderer` содержит заготовку; сценарий маршрутизации ещё не реализован. Каталога с реализованным Android-приложением нет.

## Ресурсы и рабочий каталог

`core/pom.xml` включает корневой `assets/` в ресурсы под префиксом `assets`. Модель и шрифты читаются через `Gdx.files.internal`; редактируемый манифест сохраняется в локальный `assets/manifest.json`.

При запуске из IDE рабочим каталогом должен быть корень репозитория. Для упакованного приложения нужно отдельно обеспечить доступный для записи локальный файл; наличие ресурса в JAR не делает JAR редактируемым хранилищем.

Как собирать и запускать проверки — в [DEVELOPMENT.md](DEVELOPMENT.md).
