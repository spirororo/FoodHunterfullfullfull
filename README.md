# FoodHunter

## Автор
Икромова Хабибахон Умаржоновна  
Б9123-09.03.03пикд

## О проекте
Приложение для поиска блюд по названию и просмотра детальной информации о рецепте.

Стек проекта:
- Compose
- Navigation Compose
- ViewModel + StateFlow + SharedFlow + Flow
- Coroutines + viewModelScope
- Retrofit
- Room
- Hilt

Используемое API: [TheMealDB](https://www.themealdb.com/api.php)

Основные эндпоинты:
- `GET /api/json/v1/1/search.php?s=` — поиск блюд по названию
- `GET /api/json/v1/1/lookup.php?i=` — получение полной информации о блюде по `id`

## Что сделано в ДЗ 4
- Реализовано 2 основных экрана: поиск и детали блюда.
- Подключена Navigation Compose с переходом на экран `Dish/{id}`.
- Реализованы UI-состояния `Loading / Error / Retry / Empty / Success`.
- Подключён Hilt для DI.
- Подключён Room для истории просмотров.
- При открытии блюда оно сохраняется в историю, история переживает перезапуск приложения.

Как проверить сценарий из ДЗ 4:
1. Запустить приложение.
2. Найти блюдо, например `chicken`.
3. Открыть любое блюдо.
4. Перейти на вкладку истории и убедиться, что блюдо сохранилось.
5. Перезапустить приложение и проверить, что история сохранилась.

## Что сделано в ДЗ 5

Сделано:
- `11` юнит-тестов
- `3` интеграционных теста

### Юнит-тесты
Покрытые сценарии:
- корректное начальное состояние `FoodViewModel`
- пустой поисковый запрос
- успешный поиск блюда
- ошибка при поиске
- загрузка деталей для несуществующего блюда
- `retry()` после ошибки с корректной новой попыткой загрузки
- устаревший результат поиска не перетирает более новый
- устаревший результат загрузки деталей не перетирает более новый
- корректное преобразование `RawMeal -> Dish`
- корректное преобразование `RawMeal -> DishDetails`
- корректная обработка пустого ответа API

### Интеграционные тесты
Покрытые сценарии:
- `HistoryStorage + Room`: повторная запись одного и того же блюда не создаёт дубль
- `UI + Navigation`: список -> клик по элементу -> переход на экран деталей нужного `id`
- `UI`: ошибка -> нажатие `Retry` -> успешное состояние

### Flow / StateFlow
Проверяются последовательности эмиссий:
- `Empty -> Loading -> Found`
- `Empty -> Loading -> Failure`
- `Loading -> Failure`
- `Loading -> Ready` после повторной попытки

Проверяемое нетривиальное потоковое поведение:
- `retry()` действительно инициирует новую попытку запроса
- состояние после ошибки и повторной загрузки меняется в корректной последовательности
- устаревший результат не попадает в UI после нового запроса

## Что сделано в ДЗ 6

Реализована реактивная Flow-архитектура для экрана поиска.

### Источники данных (4 независимых):
1. `_query: MutableStateFlow<String>` — строка поиска (UI)
2. `_sortOrder: MutableStateFlow<SortOrder>` — режим сортировки (UI)
3. `historyStorage.watchHistory(): Flow<List<Dish>>` — история из Room (data layer)
4. `_searchTrigger: MutableSharedFlow<Unit>` — ручной поиск / retry (поток пользовательских действий)

### Реактивная цепочка

```
_query → map(trim+version) → debounce(500) → distinctUntilChanged
       → filter(versionCheck) → map(Auto) ─────────────────────────┐
                                                                     ├→ merge → flatMapLatest(buildSearchFlow)
_searchTrigger → map(Manual) ──────────────────────────────────────┘          → rawSearchState
                                                                                       │
_sortOrder ─────────────────────────────────────────────────────────────────────────────┤
                                                                                       ├→ combine → HomeScreenState
historyStorage.watchHistory() (Room) ──────────────────────────────────────────────────┘
```

- Автопоиск: пользователь вводит текст → после 500ms `debounce` запускается поиск; `filter` отсекает устаревшие авто-запросы, если пользователь уже нажал «Найти»
- Ручной поиск/retry: нажатие кнопки «Найти» / «Повторить» → поиск запускается немедленно через `_searchTrigger` (`SharedFlow`), `flatMapLatest` отменяет pending авто-запрос
- Сортировка: изменение порядка мгновенно пересортировывает результаты без повторного запроса к API
- Просмотренные блюда: карточки в результатах поиска помечаются галочкой, если блюдо есть в истории (реактивно из Room)

### Используемые операторы Flow

| Тип | Операторы |
|-----|----------|
| Объединение | `combine` (3 потока), `merge` (2 потока) |
| Преобразование | `map`, `flatMapLatest` |
| Управление потоком | `debounce`, `distinctUntilChanged`, `filter` |
| Подписка | `stateIn`, `onStart` |

### StateFlow vs SharedFlow

- **StateFlow**: `_query`, `_sortOrder`, `homeScreenState`, `history` — долгоживущее состояние с актуальным текущим значением
- **SharedFlow**: `_searchTrigger` — поток действий пользователя (retry, ручной поиск); нет «текущего значения», каждое событие обрабатывается ровно один раз

### Новая функциональность
- Поиск по мере ввода с debounce (500ms)
- Сортировка результатов: по умолчанию / А→Я / Я→А (чипы на экране поиска)
- Пометка просмотренных блюд в результатах поиска (реактивное объединение с Room-историей)

### Адаптированные тесты
- `14` юнит-тестов (8 существующих адаптированы + 3 новых + 3 Repo)
- Новые тесты:
  - `changeSortOrder_reordersFoundDishes` — проверка реактивной сортировки через `combine`
  - `viewedDishIds_updatesReactivelyFromHistory` — проверка реактивного обновления `viewedDishIds` из Room
  - `doSearch_withEmptyApiResponse_emitsEmptyState` — пустой ответ API → `SearchState.Empty` с информативным сообщением (не `Failure`)

## Что сделано в финальном ДЗ 7

Превращение приложения в персонализированный offline-first мини-продукт: поверх ранее реализованного поиска и истории добавлены профили пользователей, локальный кеш блюд, коллекции, заметки, фоновая синхронизация и развитые настройки. Все пользовательские данные изолируются по активному профилю.

### Архитектура

- Слои: `model` (домен) → `db` (Room: entities, DAO, проекции) → `net` (Retrofit/OkHttp, `NetworkMonitor`) → `settings` (DataStore) → `repo` (бизнес-логика, мапперы, offline-first) → `work` (WorkManager) → `vm` (Compose VM, `StateFlow`/`SharedFlow`) → `screens`/`components`/`navigation` (UI).
- DI — Hilt с разделёнными модулями: `DatabaseModule`, `NetworkModule`, `NetworkBindingModule`, `SettingsModule`, `AppBindingsModule`. WorkManager на `HiltWorkerFactory` через `Configuration.Provider`.
- Время инкапсулировано интерфейсом `Clock` для детерминированных тестов кеша и устаревания.

### Хранилища данных (по назначению)

- **DataStore** (`SettingsRepository`) — пользовательские настройки и состояние приложения:
  активный профиль, TTL кеша (часы), фоновая синхронизация on/off, тема (system/light/dark), сортировка по умолчанию, флаг первого запуска.
- **Room** (`AppDatabase`) — пользовательские данные и локальный кеш:
  `ProfileEntity`, `CachedDishEntity` (с `ingredientsJson` для сложного поля), `HistoryEntity` (FK на профиль и кеш, каскадное удаление), `CollectionEntity` + `CollectionDishCrossRef` (m:n), `DishNoteEntity`. Все DAO возвращают `Flow` для реактивного UI.

### Реализованные сценарии

1. **Множественные локальные профили с изоляцией данных**. Создание/переименование/удаление/смена цвета профиля, переключение активного профиля. История, коллекции и заметки строго принадлежат профилю и каскадно удаляются вместе с ним. Удаление защищено: нельзя удалить единственный профиль (UI скрывает кнопку, репозиторий возвращает `DeleteProfileResult.WasLast`), при удалении текущего активного следующий по `createdAt` автоматически становится активным — приложение не падает в подвешенное состояние. Реализуется в `ProfileRepository`, `AppGateViewModel`, `ProfileGateScreen`, `SettingsScreen`.
2. **Коллекции рецептов + заметки к блюду**. Пользователь создаёт собственные коллекции (m:n с блюдами), добавляет блюда из деталей через bottom-sheet, ведёт личные заметки. Все экраны коллекций и заметок работают целиком из локального кеша — то есть полностью offline. Карточки в поиске и в коллекциях помечаются индикаторами «просмотрено» / «в коллекции». Реализуется в `CollectionRepository`, `NoteRepository`, `DishDetailViewModel`, `CollectionsScreen`, `CollectionDetailScreen`, `NotesScreen`, `AddToCollectionSheet`, `NoteEditorDialog`.
3. **Offline-first c фоновой синхронизацией кеша**. `DishRepository` сначала ходит в сеть, при ошибке отдаёт данные из кеша с пометкой `SearchSource.Cache` / `isStale`. Открытые блюда и блюда из коллекций/истории периодически освежаются `CacheRefreshWorker` (WorkManager) с constraint `NetworkType.CONNECTED`, по TTL из настроек. Хранилище умеет `pruneOrphans` — выкидывает блюда, которые не нужны никому из профилей. Реализуется в `DishRepository`, `WorkScheduler`, `CacheRefreshWorker`.

Дополнительно к сценариям:
- Реактивный `NetworkMonitor` рисует баннер offline на главном экране и блокирует «жёсткие» провалы UX.
- Настройки (`SettingsScreen`) реально влияют на поведение: тема применяется ко всему приложению, TTL передаётся в репозитории и Worker, фоновая синхронизация включает/выключает периодическую работу.

### Реактивность

- `HomeViewModel` — `merge` авто-поиска (debounce 500ms + версионирование) и ручного триггера, `flatMapLatest` к репозиторию, `combine` результата с сортировкой, историей и коллекциями активного профиля, реактивный `isOnline` от `NetworkMonitor`.
- `DishDetailViewModel` — `combine` сетевой фазы, кеша, заметки и коллекций блюда, плюс реактивный TTL из настроек.
- Списочные экраны (коллекции, заметки, история) — `flatMapLatest` от активного профиля к Flow конкретных таблиц.

### Тесты

#### Unit-тесты (`./gradlew testDebugUnitTest`, 54 теста, зелёные)

- `MappersTest` — RawMeal → DishDetails, CachedDishEntity ↔ Dish/DishDetails, корректная (де)сериализация ингредиентов.
- `DishRepositoryTest` — offline-first контракт: успех сети возвращает `Network` и пишет кеш; сеть упала, но есть кеш — возвращается `Cache`; обновление кеша при свежей сетевой загрузке; маркировка `isStale` по TTL; сохранение деталей в кеш.
- `CollectionRepositoryTest`, `NoteRepositoryTest`, `HistoryRepositoryTest` — CRUD, изоляция по профилю, реактивные эмиссии и порядок.
- `ProfileRepositoryTest` — создание/активация, переименование с триммингом и капом по длине; удаление с тремя гарантиями: запрет удаления единственного профиля (`DeleteProfileResult.WasLast`), автоматический выбор следующего активного при удалении текущего активного, отсутствие побочных эффектов в `SettingsRepository` при удалении неактивного.
- `SettingsRepositoryTest` — DataStore через in-memory backing store, валидация и кламп TTL.
- `HomeViewModelTest` — auto-debounce vs manual trigger (versioning), сортировка через `combine`, реактивная пометка viewed/in collection из Room, изменение состояния при переключении профиля, поведение в offline.
- `DishDetailViewModelTest` — переход Network → Ready, OfflineFallback при ошибке сети с наличием кеша, реактивное обновление заметки и коллекций блюда.

Тестовая инфраструктура: `Fakes.kt` (in-memory DAO/api/network monitor с `Mutex` для конкурентного доступа), `MutableClock`, `InMemoryDataStore`, `MainDispatcherRule`, Turbine для проверки последовательностей эмиссий.

#### Instrumented-тесты (`./gradlew connectedDebugAndroidTest` при подключённом девайсе/эмуляторе)

- `db.DatabaseIntegrationTest` — Room на реальном SQLite: каскадное удаление профиля чистит историю/коллекции/заметки и не трогает общий кеш; удаление коллекции уносит только cross-ref; история скоупится по `profileId`; `pruneOrphans` выкидывает только блюда, которые никому не нужны.
- `work.CacheRefreshWorkerTest` — `TestListenableWorkerBuilder` + наш собственный `WorkerFactory`; проверка, что воркер ничего не делает без активного профиля, и что при наличии устаревшего блюда в коллекции/истории активного профиля он действительно обновляет запись в кеше из (fake) сети.
- `ui.HomeAndDetailUiIntegrationTest` — Compose UI test: клик по карточке в `HomeScreen` ведёт на детали с тем же `id`; нажатие «Повторить» из `DetailState.Failure` переключает экран в `Ready`.

### Как запустить тесты

```bash
./gradlew testDebugUnitTest                # unit, без устройства
./gradlew connectedDebugAndroidTest        # instrumented, нужен эмулятор/девайс
./gradlew assembleDebug                    # сборка APK
```

### Как проверить пользовательские сценарии

1. Первый запуск открывает `ProfileGateScreen` — создать профиль, выбрать цвет.
2. Включить airplane-mode — на главной появляется offline-баннер, поиск отдаёт результаты из кеша уже виденных блюд (`источник: кеш`).
3. Найти блюдо онлайн → открыть детали → нажать «В коллекцию» → создать коллекцию → добавить → вернуться. На карточке появляется метка «в коллекции».
4. На деталях блюда добавить личную заметку — она видна на вкладке «Заметки», изолирована от других профилей.
5. В настройках поменять TTL и переключить тему — изменения применяются сразу. Включить/выключить фоновую синхронизацию — WorkManager соответственно планирует/снимает периодическую работу.
6. Создать второй профиль, переключиться. История, коллекции и заметки первого профиля не видны — изоляция работает.

## Проверка
Локально выполнено:
- `testDebugUnitTest` — проходит (54 теста).
- `compileDebugAndroidTestKotlin` — проходит.
- `assembleDebug` — проходит.

Instrumented-тесты для полного запуска требуют подключённого устройства/эмулятора.

## Скриншоты
<img width="1080" height="2400" alt="Screenshot_20260318_011127" src="https://github.com/user-attachments/assets/56689c37-0eb9-470c-b2aa-881ad5f6b695" />
<img width="1080" height="2400" alt="Screenshot_20260318_011115" src="https://github.com/user-attachments/assets/35b253be-1846-40db-8f03-938ceb8293f8" />
<img width="1080" height="2400" alt="Screenshot_20260318_011050" src="https://github.com/user-attachments/assets/87f236bb-4cf1-44e3-87ed-9eb6b0ffcf78" />
