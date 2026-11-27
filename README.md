# LaneIsland

Плеер **SkLane** в **Origin Island** (vivo / iQOO, OriginOS 7) — нативным системным плеером,
как у Spotify или Яндекс Музыки: капсула с обложкой и эквалайзером, раскрытый плеер с прогрессом
и кнопками, плеер на экране блокировки, в AOD и в Control Panel.

*English below.*

## Как это работает

Origin Island показывает нативный плеер только для приложений из своего белого списка, причём
смотрит на uid, который реально выводит звук. LaneIsland — мост:

1. Ставится под именем пакета музыкального приложения из белого списка vivo (см. варианты ниже).
2. Через доступ к уведомлениям находит медиа-сессию SkLane и **зеркалирует** её в свою
   `MediaSession`: название, исполнитель, обложка, длительность, позиция, скорость, кнопки.
3. Все команды из острова, экрана блокировки и гарнитуры уходят обратно в SkLane.
4. Пока музыка играет, крутится беззвучный зацикленный поток — для системы мост «звучит»,
   и остров не гаснет. Аудиофокус не запрашивается, SkLane не прерывается.
5. Тап по острову открывает SkLane.

Уведомления не читаются и не изменяются, интернет не нужен.

## Варианты сборки

Код у всех один, отличается только имя пакета. Ставьте по одному и оставьте тот, при котором
остров держится стабильно.

| APK | Пакет | Заметки |
|---|---|---|
| `LaneIsland-joox` | `com.tencent.ibg.joox` | начните с него — для глобальной прошивки |
| `LaneIsland-salt` | `com.salt.music` | |
| `LaneIsland-hiby` | `com.hiby.music` | |
| `LaneIsland-luna` | `com.luna.music` | китайская прошивка, крупный виджет |

Если настоящее приложение с таким пакетом установлено (JOOX, Salt Player, HiBy, Luna), выберите
другой вариант — два приложения с одним пакетом не уживаются.

## Установка

1. Скачайте APK из [Releases](https://github.com/DenHaIz/LaneIsland/releases) и установите.
2. Откройте LaneIsland и пройдите блок «Готовность»:
   - **Доступ к уведомлениям** — обязательно;
   - **Батарея без ограничений** — иначе остров пропадёт через пару минут;
   - **Автозапуск** в «Фоновой работе» — чтобы мост поднимался после перезагрузки.
3. Включите музыку в SkLane — плеер появится в острове.
4. По желанию скройте уведомления SkLane (кнопка в «Совете»), чтобы в шторке не было двух плееров.

### Настройки

- **Любой плеер** — зеркалить любое играющее приложение, а не только SkLane. Плееры, которые
  остров и так поддерживает (Spotify, Яндекс Музыка, Apple Music), пропускаются.
- **Удерживать остров** — беззвучный поток всё время воспроизведения. Если выключить, будут
  только короткие импульсы при старте (на части прошивок остров тогда пропадает).
- **Прятать при звонке** — во время звонка и в режиме автомобиля плеер из острова убирается.

## Если остров не появляется

```bash
adb shell dumpsys media_session
```
Сессия `LaneIsland` должна быть `active=true`, `state=3` (PLAYING).

```bash
adb shell dumpsys audio
```
В `playback configurations` должен быть трек uid моста в состоянии `started`.

```bash
adb logcat -s LaneIsland
```

Если сессия и трек есть, а острова нет — значит, этот пакет не в белом списке вашей прошивки:
попробуйте следующий вариант сборки.

## Сборка

Нужны JDK 17+ и Android SDK (platform 37, build-tools 36). Скрипт `env.ps1` берёт их из
соседнего проекта `..\Android TODO\.toolchain`.

```powershell
. .\env.ps1
.\gradlew.bat testJooxDebugUnitTest lintJooxRelease dist
```

APK всех вариантов появятся в `dist/`. Скриншоты экрана без телефона:
`.\gradlew.bat testJooxDebugUnitTest -Pscreenshots` → `app/build/outputs/roborazzi`.

---

## English

LaneIsland shows the **SkLane** player in vivo's **Origin Island** (OriginOS 7) as the native
system player, the same way Spotify looks there.

It installs under the package name of a music app that OriginOS whitelists. It then mirrors
SkLane's media session into its own session and forwards every command back to SkLane. A
silent looping stream keeps the island alive while music plays; it doesn't take audio focus,
so SkLane isn't interrupted.

**Setup:**
1. Install one of the APKs from Releases. Start with `joox`, and try the next one if the island
   doesn't show up.
2. In the app, grant notification access and unrestricted battery, and allow auto-start.
3. Start music in SkLane.

The app UI is in Russian or English, following the system language. The app has no internet
access and doesn't read your notifications.
