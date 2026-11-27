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

Из уведомлений берётся только обложка трека из карточки плеера. Интернет нужен только чтобы
скачать обложку по ссылке, которую даёт сам плеер.

## Варианты сборки

Код у всех один, отличается только имя пакета. Origin Player пускает в остров только пакеты
из белого списка, прошитого в системе. Для Spotify, JOOX и штатной музыки vivo он использует
свои протоколы, поэтому нужен пакет, который он обслуживает через обычную медиа-сессию.

| Вариант | Пакет | Для какой прошивки |
|---|---|---|
| `poweramp` | `com.maxmpz.audioplayer` | **OriginOS 7 Global** — проверено на vivo V2515, это APK из релиза |
| `soundcloud` | `com.soundcloud.android` | Global, если уже стоит настоящий Poweramp (собирается из исходников) |
| `luna` | `com.luna.music` | китайская OriginOS (собирается из исходников) |

Если настоящее приложение с таким пакетом установлено (Poweramp, SoundCloud, Luna), выберите
другой вариант — два приложения с одним пакетом не уживаются.

## Установка

1. Скачайте `LaneIsland-0.3.apk` из [Releases](https://github.com/DenHaIz/LaneIsland/releases)
   и установите. Настоящий Poweramp при этом должен быть удалён.
2. Откройте LaneIsland и пройдите блок «Готовность»:
   - **Доступ к уведомлениям** — обязательно;
   - **Батарея без ограничений** — иначе остров пропадёт через пару минут;
   - **История использования** — по желанию: тогда остров прячется, пока SkLane открыт на экране;
   - **Автозапуск** в «Фоновой работе» — чтобы мост поднимался после перезагрузки.
3. Включите музыку в SkLane — плеер появится в острове.
4. По желанию скройте уведомления SkLane (кнопка в «Совете»), чтобы в шторке не было двух плееров.

### Настройки

- **Любой плеер** — зеркалить любое играющее приложение, а не только SkLane. Плееры, которые
  остров и так поддерживает (Spotify, Яндекс Музыка, Apple Music), пропускаются.
- **Прятать на паузе** — через 5 секунд после паузы остров уходит, при продолжении возвращается.
- **Сворачивать плеер** — раскрытый плеер сам сворачивается в капсулу через 10, 20 или 30 секунд
  без нажатий (или никогда).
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

У сессии моста должно быть `flags=3`, а число `controllers` — больше двух: значит, Origin Player
к ней подключился. Если сессия и трек есть, а Origin Player не подключается, этого пакета нет
в белом списке вашей прошивки — попробуйте другой вариант сборки.

## Сборка

Нужны JDK 17+ и Android SDK (platform 37, build-tools 36). Скрипт `env.ps1` берёт их из
соседнего проекта `..\Android TODO\.toolchain`.

```powershell
. .\env.ps1
.\gradlew.bat testPowerampDebugUnitTest lintPowerampRelease dist
```

APK всех вариантов появятся в `dist/`. Скриншоты экрана без телефона:
`.\gradlew.bat testPowerampDebugUnitTest -Pscreenshots` → `app/build/outputs/roborazzi`.

---

## English

LaneIsland shows the **SkLane** player in vivo's **Origin Island** (OriginOS 7) as the native
system player, the same way Spotify looks there.

It installs under the package name of a music app that OriginOS whitelists. It then mirrors
SkLane's media session into its own session and forwards every command back to SkLane. A
silent looping stream keeps the island alive while music plays; it doesn't take audio focus,
so SkLane isn't interrupted.

**Setup:**
1. Install `LaneIsland-0.3.apk` from Releases (global OriginOS 7; it uses Poweramp's package
   name, so the real Poweramp must not be installed). Other variants build from source.
2. In the app, grant notification access and unrestricted battery, and allow auto-start.
3. Start music in SkLane.

The app UI is in Russian or English, following the system language. The app has no internet
access except to download cover art from the player's own links; from notifications it only
takes the cover art of the player's card.
