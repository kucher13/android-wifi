# Wi‑Fi каналы
## Russian
Простое Android-приложение для просмотра Wi‑Fi сетей поблизости.

Показывает:

- имя сети и BSSID;
- канал и диапазон (2,4/5/6/60 ГГц);
- частоту и уровень сигнала;
- тип защиты;
- количество найденных сетей на каждом канале.
- три рекомендации канала с шириной, оценкой и отметкой DFS;
- сортировку и фильтры;
- выделение подключённой сети и подробную карточку;
- автоматическое сканирование на открытом экране;
- историю уровня сигнала за текущий сеанс;
- группировку точек с одинаковым SSID.
- отдельные вкладки для списка сетей и графика каналов.
- сохранение и сравнение до 10 снимков Wi‑Fi-эфира;
- сохранение и отправку отчёта CSV.
- диагностику текущего подключения: IP, шлюз, DNS, скорости и стандарт Wi‑Fi.

## Сборка

1. Откройте корневую папку проекта в Android Studio.
2. Дождитесь синхронизации Gradle.
3. Запустите приложение на физическом устройстве с Android 8.0 или новее.

Для работы выдайте приложению запрошенные разрешения и включите Wi‑Fi и службу
геолокации. Эмулятор обычно не возвращает реальные сети поблизости.

Android ограничивает частоту вызовов Wi‑Fi-сканирования. Если новое сканирование
временно запрещено системой, приложение показывает последний доступный результат
и помечает его как сохранённые системой данные.


## English 

A simple Android app for viewing nearby Wi-Fi networks.

Displays:

* network name and BSSID;
* channel and band (2.4/5/6/60 GHz);
* frequency and signal level;
* security type;
* number of networks found on each channel;
* three channel recommendations with width, score, and DFS marker;
* sorting and filters;
* highlighting of the connected network and a detailed card;
* automatic scanning on the open screen;
* signal level history for the current session;
* grouping of access points with the same SSID;
* separate tabs for the network list and channel chart;
* saving and comparing up to 10 Wi-Fi environment snapshots;
* saving and sharing a CSV report;
* diagnostics of the current connection: IP, gateway, DNS, speeds, and Wi-Fi standard.

## Build

1. Open the project's root folder in Android Studio.
2. Wait for Gradle sync to complete.
3. Run the app on a physical device with Android 8.0 or newer.

For the app to work, grant it the requested permissions and enable Wi-Fi and the location service. An emulator usually doesn't return real nearby networks.

Android limits the frequency of Wi-Fi scan calls. If a new scan is temporarily blocked by the system, the app shows the last available result and marks it as data saved by the system.
