# Архитектура: первое знакомство

Актуально на 12 декабря 2026 года. Подробный разбор — в [архитектуре приложения](docs/03_Архитектура_приложения.md), иллюстрации — в [UML-путеводителе](docs/UML/index.html).

## Пять объектов, с которых стоит начать

| Класс | За что отвечает |
|---|---|
| `DesktopLauncher` | Создаёт окно и запускает libGDX |
| `MapGame` | Собирает приложение, соединяет callback-и и выполняет кадр |
| `MapController` | Принимает команды UI/сцены и публикует `MapUiState` |
| `MapHud` | Собирает интерфейс Scene2D и обновляет панели |
| `RoomHighlighter` | Переводит выбор и наведение в команды материалам |

Для понимания обычного клика сначала достаточно этих классов. Шейдеры и подробности буфера глубины можно открыть после них.

## Модули и зависимости

```text
desktop → core → application → domain
             └──────────────→ domain
```

| Модуль | Содержимое | Зависимости |
|---|---|---|
| `domain` | Campus, Building, Floor, Space, типы и атрибуты, заготовки навигации | JDK |
| `application` | FindRoomsUseCase, SaveRoomsUseCase, порты CampusRepository и CampusStore | domain |
| `core` | Игровой цикл, контроллер, UI, ввод, загрузка, рендеринг, расписание | application, domain, libGDX, gdx-gltf |
| `desktop` | DesktopLauncher | core, LWJGL3 backend и нативные библиотеки |

В текущем `core/pom.xml` также явно подключены LWJGL3 backend и `gdx-platform:natives-desktop`. Это существующая зависимость сборки, хотя создание окна остаётся в desktop. Android — возможное развитие, а не работающий модуль.

`CampusRepository` объявлен в application и реализован `InMemoryCampusRepository` в core. Поиск использует интерфейс; `MapController` принимает конкретную реализацию, поскольку заменяет Campus после сохранения.

`CampusStore` — порт сохранения редактора, реализованный `ManifestStore`. `SaveRoomsUseCase` применяет запрос формы и регистрирует объекты; `Campus.withUpdatedSpaces()` проверяет пакет и распространяет настройки типов. Код application не зависит от JSON или libGDX.

## Два источника данных

- `assets/models/MainCampus.glb`: геометрия, этажи `floorN`, линии и хитбоксы `*_hitbox`.
- `assets/manifest.json`: названия, описания, типы объектов, атрибуты, ссылка `modelNode`.

Связь: `Space.modelNodeName() == имя узла GLB`. Например, `main_room_210_hitbox`. Доменная модель не хранит libGDX Node; рендеринг не принимает решений о кафедрах и назначении помещений.

При запуске модель загружается раньше манифеста. Ошибка загрузки метаданных в `MapGame.loadCampus()` приводит к пустому Campus; отображение успешно загруженной модели может продолжаться.

## Один выбор комнаты

```text
CameraInputController.touchUp()
  → RoomHighlighter.onClick()
  → RoomPicker.pick(ray, lockedFloor)
  → callback в MapGame
  → MapController.findSpaceByHitbox() / selectObject()
  → новый MapUiState
  → MapActions.focusRoom(): selectRoom() + flyCameraTo()
  → notifyListeners(): дерево, инспектор, статус
```

Выбор из поиска и дерева сходится в том же `selectObject()`. Кнопка этажа вызывает `selectFloor()`. В редакторе Ctrl+клик меняет список выбранных комнат через `focusSelection()` без перелёта камеры.

## Как выбор становится изображением

`RoomHighlighter` задаёт нужное состояние, `RoomMaterialManager` анимирует прозрачность и цвет. `BuildingRenderPasses` хранит группы NodePart этажей, оболочки и хитбоксов. `BuildingSceneManager.renderColors()` выполняет отдельные проходы глубины, цвета и линий.

Для прозрачного этажа создаётся собственная временная глубина; перед следующим этажом она стирается, а непрозрачная глубина восстанавливается. Одной сортировки мешей для этой задачи недостаточно. Подробности — в разделе о рендеринге [полного описания](docs/03_Архитектура_приложения.md).

## Редактор и расписание

Редактор — `RoomEditorPanel` в правом доке. Форма передаёт запрос через `MapHud → SaveRoomsUseCase → CampusStore`. `ManifestStore` сериализует подготовленный кампус, сохраняя неизвестные поля JSON, и атомарно заменяет файл. Только после успеха контроллер получает новый Campus и обновляет UI; при ошибке форма сохраняет черновик.

Расписание — `SchedulePanel → ScheduleSource → RsreuScheduleService`. Сеть работает в daemon-потоках; callback приходит через `Gdx.app.postRunnable()`. Панель проверяет режим и `requestVersion`, чтобы поздний ответ не подменил текущий результат.

## Что ещё не подключено

`RouteRenderer` — заготовка; сценария маршрутизации пока нет. `Building` пока не содержит NavigationGraph; парсер не подключает граф к поиску маршрута. Текущий загрузчик использует путь модели из MapGame, а не автоматически загружает все `building.model` из JSON.
