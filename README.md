# LaneIsland

Плеер **SkLane** в **Origin Island** (vivo / iQOO, OriginOS 7) — нативным системным плеером,
как у Spotify или Яндекс Музыки: капсула с обложкой и эквалайзером, раскрытый плеер с прогрессом
и кнопками, та же карточка на экране блокировки и в шторке.

*English below.*

## Как это работает

Origin Island показывает нативный плеер только для приложений из своего белого списка и следит
за тем, какое приложение реально выводит звук. LaneIsland — мост:

1. Ставится под именем пакета музыкального приложения из белого списка vivo (см. варианты ниже).
2. Через доступ к уведомлениям находит медиа-сессию SkLane и **зеркалирует** её в свою:
   название, исполнитель, обложка, длительность, позиция.
3. Кнопки острова, экрана блокировки и гарнитуры уходят обратно в SkLane медиа-клавишами.
   Перемотка по шкале набирается клавишами «вперёд» и «назад», точность — ±2,5 с.
4. Пока музыка играет, звучит беззвучный зацикленный поток — для системы мост «играет», и остров
   держится. Аудиофокус не запрашивается, SkLane не прерывается.
5. Если SkLane не положил обложку в сессию, мост скачивает её по ссылке, которую даёт сам плеер.
6. Тап по острову открывает SkLane.

Из уведомлений берётся только обложка трека из карточки плеера. Интернет нужен только для обложек.

## Варианты сборки

Код у всех один, отличается только имя пакета. Origin Player пускает в остров только пакеты
из белого списка, прошитого в системе, а для Spotify, JOOX и штатной музыки vivo использует свои
протоколы. Поэтому нужен пакет, который он обслуживает через обычную медиа-сессию.

| Вариант | Пакет | Для какой прошивки |
|---|---|---|
| `poweramp` | `com.maxmpz.audioplayer` | **OriginOS 7 Global** — проверено на vivo V2515, это APK из релиза |
| `soundcloud` | `com.soundcloud.android` | Global, если уже стоит настоящий Poweramp (собирается из исходников) |
| `luna` | `com.luna.music` | китайская OriginOS (собирается из исходников) |

Если настоящее приложение с таким пакетом установлено (Poweramp, SoundCloud, Luna), выберите
другой вариант — два приложения с одним пакетом не уживаются.

## Установка

1. Скачайте `LaneIsland-0.6.apk` из [Releases](https://github.com/DenHaIz/LaneIsland/releases)
   и установите. Настоящий Poweramp при этом должен быть удалён.
2. Откройте LaneIsland и нажмите кнопку готовности вверху справа («Нужно: N»):
   - **Доступ к уведомлениям** — обязательно;
   - **Батарея без ограничений** — иначе остров пропадёт через пару минут;
   - **История использования** — по желанию: тогда остров прячется, пока SkLane открыт на экране;
   - **Автозапуск** в «Фоновой работе» — чтобы мост поднимался после перезагрузки.
3. Включите музыку в SkLane — плеер появится в острове.
4. По желанию скройте уведомления SkLane (последняя строка в «Готовности»), чтобы в шторке не было двух плееров.

### Экран

Всё на одном экране без прокрутки (рассчитан на 6,3″, 1216×2640): сверху живой остров, внизу —
под большим пальцем — магнитола с ползунком громкости, сворачивание плеера и четыре плитки-переключателя.
Редкое — разрешения и выбор магнитолы — в листах, которые открываются кнопками и закрываются свайпом вниз.

### Настройки

- **Любой плеер** — зеркалить любое играющее приложение, а не только SkLane. Плееры, которые
  остров и так поддерживает (Spotify, Яндекс Музыка, Apple Music), пропускаются.
- **Прятать на паузе** — через 5 секунд после паузы остров уходит, при продолжении возвращается.
- **Сворачивать плеер** — раскрытый плеер сам сворачивается в капсулу через 10, 20 или 30 секунд
  без нажатий (или никогда).
- **Удерживать остров** — беззвучный поток всё время воспроизведения. Если выключить, будут
  только короткие импульсы при старте (остров тогда может пропадать).
- **Прятать при звонке** — во время звонка и в режиме автомобиля плеер из острова убирается.

## Пульт магнитолы

Музыка играет на Android-магнитоле, а остров телефона ею управляет — как Spotify Connect:
трек и обложка в острове, кнопки и перемотка уходят в машину, кнопки громкости телефона меняют
громкость магнитолы. Связь — по Bluetooth, телефон и так с ней сопряжён; интернет не нужен.

1. На магнитолу поставьте `LaneIsland-Car-0.6.apk`, откройте его и выдайте доступ к уведомлениям
   и разрешение Bluetooth.
2. На телефоне нажмите карточку магнитолы и выберите свою.
3. Когда телефон соединится с магнитолой по Bluetooth, LaneIsland подключится к ней сам
   (опция «Автоподключение»; без неё — кнопка «Подключить»). Магнитолу можно закрепить первой в списке.

**Трек из Lane — в машину.** В Lane на телефоне выберите трек, альбом или плейлист →
«Поделиться» → «На магнитолу». Ссылка уходит по Bluetooth, и Lane на магнитоле её открывает.
Если связи ещё нет, LaneIsland сначала подключится сам. Чтобы Lane на магнитоле открывался сразу,
дайте LaneIsland Car разрешение «Поверх других окон» (кнопка на его экране). Без него Android 14
не пускает фоновое приложение открывать окна, и ссылка приходит уведомлением — его нужно нажать.

Перемотка в машине точная: LaneIsland Car подключается к сессии Lane как media3-пульт и прыгает
сразу в нужное место (небольшая задержка — Lane догружает трек). Обложку телефон скачивает сам по
ссылке из трека: по Bluetooth её не передаём — на Teyes большие пакеты рвут канал.

Пока на телефоне играет своя музыка, в острове она. Беззвучный поток острова в режиме магнитолы
идёт в динамик телефона, чтобы магнитола не переключилась на «Bluetooth-музыку».

На магнитолах Teyes добавьте LaneIsland Car в белый список прошивки, иначе при выключении
зажигания он закрывается: `adb shell setprop persist.whitelist.com.laneisland.car true`.

## Ограничения

- Перемотка точна до ±2,5 с: другой способ сменить позицию SkLane от постороннего приложения
  не принимает.
- После паузы дольше 5 секунд кнопка «play» на наушниках может включить не SkLane, а плеер,
  который выберет система.
- Лайк и повтор из SkLane в острове не показываются.
- Сворачивание раскрытого плеера: остров пропадает на ~0,3 с и возвращается капсулой — команды
  «свернуть» у Origin Player нет, только пересоздание сессии.

## Если остров не появляется

```bash
adb shell dumpsys media_session
```
Сессия `LaneIsland` должна быть `active=true`, `state=3` (PLAYING), `flags=3`, а `controllers`
больше двух — значит, Origin Player к ней подключился.

```bash
adb shell dumpsys audio
```
В `playback configurations` должен быть трек uid моста в состоянии `started`.

```bash
adb shell settings get secure current_island_state
```
`0` — острова нет, `2` — капсула, `4` — раскрытый плеер.

Если сессия и трек есть, а Origin Player к сессии не подключается, этого пакета нет в белом
списке вашей прошивки — попробуйте другой вариант сборки.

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

It installs under the package name of a music app that OriginOS whitelists, mirrors SkLane's
media session into its own and sends every command back to SkLane as media keys. A silent looping
stream keeps the island alive while music plays; it doesn't take audio focus, so SkLane isn't
interrupted. Seeking from the island is done with fast-forward/rewind keys, accurate to ±2.5 s.

**Setup:**
1. Install `LaneIsland-0.6.apk` from Releases (global OriginOS 7; it uses Poweramp's package
   name, so the real Poweramp must not be installed). Other variants build from source.
2. In the app, grant notification access and unrestricted battery, and allow auto-start.
   Usage access is optional: with it, the island hides while SkLane is open.
3. Start music in SkLane.

Head unit remote: install `LaneIsland-Car-0.6.apk` on an Android head unit and pick it from the
head unit card — while the car plays, the island shows its music, controls it over Bluetooth,
and the phone's volume keys (or the slider on the card) change the car's volume. To play a track in
the car, share it from Lane on the phone → "To the head unit"; give LaneIsland Car the "Display over
other apps" permission so Lane opens right away (otherwise the link arrives as a notification).

Settings: hide the island 5 s after pausing, collapse the expanded player after 10/20/30 s
without taps, mirror any player, hide during calls.

The app UI is in Russian or English, following the system language. Internet is used only to
download cover art from the player's own links; from notifications it only takes the cover art of
the player's card.
