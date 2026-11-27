# LaneIsland — передача дел

Состояние на 27.11.2026, версия 0.2.

## Что это

Мост, который выводит плеер **SkLane** (`com.skiy.lane`) в нативный плеер **Origin Island**
(vivo, OriginOS 7). Приложение ставится под именем пакета музыкального приложения из белого
списка vivo и зеркалирует медиа-сессию SkLane в свою. Подробности — в README.

Целевой телефон пользователя: **vivo V2515**, Android 17, **OriginOS 7 Global**
(`PD2509DF_EX_A_17.1.17.0.W20`). На нём установлены Spotify и Яндекс Музыка.

## Статус

**Работает на телефоне пользователя** — вариант `poweramp` (`com.maxmpz.audioplayer`):
- капсула в острове с обложкой и эквалайзером;
- раскрытый нативный плеер: название, исполнитель, обложка, прогресс, кнопки;
- та же карточка в шторке (Control Panel);
- смена трека подхватывается сразу;
- тап по карточке открывает SkLane.

- остров прячется, пока SkLane открыт на экране (нужен «Доступ к истории использования»);
- через 5 секунд после паузы остров уходит, при продолжении возвращается;
- кнопки в острове и на экране блокировки управляют SkLane;
- на экране блокировки и в шторке та же карточка.

Проверено через adb со скриншотами. **Не проверено:** перемотка по шкале в острове. Синтетические
жесты adb Origin Player не принимает, нужна проверка пальцем.

## Сборка на сервере разработки

```powershell
. .\env.ps1        # JDK, SDK и кэш Gradle берутся из ..\Android TODO\.toolchain
.\gradlew.bat testPowerampDebugUnitTest lintPowerampRelease dist   # APK всех вариантов → dist/
.\gradlew.bat testPowerampDebugUnitTest -Pscreenshots              # скриншоты → app/build/outputs/roborazzi
.\gradlew.bat --stop
```

- Подпись: debug-ключ из `..\Android TODO\.toolchain\android-user-home\debug.keystore`, общий
  с Woody. Его нельзя терять, иначе обновления не встанут поверх установленной версии.
- Коммиты: автор `DenHaIz <denister173@gmail.com>`, без упоминаний ассистента.
- Релизы: `gh` из `..\Android TODO\.toolchain\gh\bin`, `GH_CONFIG_DIR` = `..\.toolchain\gh-config`.

## Как Origin Player выбирает плеер (OriginOS 7 Global, Origin Player 17.0.9.1)

1. **Белый список прошит в коде** системного приложения `com.vivo.musicwidgetmix`
   (`/system/app/VivoMusicWidgetMix`); в `settings secure` его нет. В общем списке 34 пакета,
   среди них `com.maxmpz.audioplayer`, `com.soundcloud.android`, `ru.yandex.music`,
   `com.apple.android.music`, `com.amazon.mp3`, `com.google.android.apps.youtube.music`.
   `com.hiby.music`, `com.salt.music` и `com.luna.music` в списке Global нет.
2. **Spotify, JOOX и `com.android.bbkmusic`** обслуживаются отдельными контроллерами со своими
   протоколами. Поэтому вариант `joox` давал пустой остров без данных трека. Все остальные
   пакеты из списка читаются через обычную медиа-сессию.
3. **Главная находка: Origin Player игнорирует сессию без флагов**
   `FLAG_HANDLES_MEDIA_BUTTONS | FLAG_HANDLES_TRANSPORT_CONTROLS`. Для Android эти флаги давно
   устарели и ни на что не влияют, но в `dumpsys media_session` у всех настоящих плееров
   `flags=3`. Без них Origin Player к сессии не подключался (`controllers: 2`), с ними —
   подключается (`controllers: 3`), и остров появляется. Media button receiver задаётся
   компонентом (`setMediaButtonBroadcastReceiver`), как у Яндекс Музыки.
4. Беззвучный трек моста (`AudioAnchor`) тоже нужен: Origin Player реагирует на реальный вывод
   звука от uid пакета. Когда SkLane сам заново запускает звук (смена трека, продолжение),
   Origin Player переключается на него и остров гаснет. Поэтому мост через 0,7 с перезапускает
   свой трек (`AudioAnchor.kick`), и остров возвращается.
5. **Команды.** SkLane (media3) игнорирует `transportControls` от посторонних приложений, а
   медиа-клавиши принимает. Поэтому play/pause/next/prev/stop мост отправляет через
   `dispatchMediaButtonEvent`. `seekTo` медиа-клавишей не передать — он идёт через `transportControls`.
6. **Обложка.** Для части треков SkLane кладёт в сессию свой логотип (300×300), а настоящую обложку
   держит только по ссылке `ART_URI` (`https://ru.lane-cdn.com/...`). Мост скачивает её сам
   (`ArtLoader`, кеш на 24 картинки) и для нового трека ждёт до 1,2 с, прежде чем отдать метаданные.
   Порядок источников: скачанная → из сессии → из уведомления (только если в нём то же название) →
   значок приложения.
7. **Origin Player не перерисовывает обложку того же трека.** Если в остров ушла заглушка, а потом
   пришла настоящая обложка, мост пересоздаёт сессию (`MetaChange.RealArt`).
8. **Скрыть остров** можно только уничтожив сессию: остановленную (`STOPPED`, `isActive=false`)
   Origin Player держит пустой капсулой. Поэтому при паузе и при открытом SkLane зеркало
   освобождается и потом создаётся заново.
9. Журналы процесса моста (`logcat -s LaneIsland`) прошивка пишет не всегда: после `logcat -c`
   новые строки могут не появиться.

## Известные ограничения

- Пока остров убран (пауза дольше 5 с), сессии моста нет, и кнопка «play» на гарнитуре уходит
  тому приложению, которое система выберет сама. В тесте это был Spotify.
- Перемотка зависит от того, принимает ли SkLane `seekTo` от моста (не проверено).

## История проверок

| Версия, вариант | Итог |
|---|---|
| 0.1 `hiby` | ничего: пакета нет в белом списке Global |
| 0.1 `joox` | остров пустой: у JOOX свой протокол |
| 0.1 `poweramp` (без флагов) | острова нет, Origin Player к сессии не подключился |
| 0.2 `poweramp` (`flags=3`) | **полный нативный плеер** |
| 0.2 + медиа-клавиши | кнопки в острове работают |
| 0.2 + `kick`, загрузка обложек, пересоздание сессии | остров переживает смену трека, обложка правильная |

## Доступ к телефону через adb

Напрямую по Tailscale телефон не держится: vivo усыпляет клиент Tailscale. Рабочая схема:
1. Телефон по USB подключён к компьютеру `tpad62` (Tailscale `100.126.121.55`). Туда через
   Taildrop отправлены `adb.exe`, `AdbWinApi.dll`, `AdbWinUsbApi.dll` (папка «Загрузки»).
2. На `tpad62` пользователь запускает adb-сервер, слушающий сеть, и не закрывает окно:
   `adb -a -P 5037 nodaemon server`.
3. С сервера разработки:

```powershell
& "..\Android TODO\.toolchain\android-sdk\platform-tools\adb.exe" -H 100.126.121.55 -P 5037 devices
```

Полезные команды:
- `shell dumpsys media_session` — у сессии моста должны быть `flags=3` и больше двух `controllers`;
- `shell dumpsys audio` — беззвучный трек моста среди playback configurations в состоянии `started`;
- `shell settings list secure | grep -E "island_state|music_widget"` — состояние острова;
- `shell am start -a vivo.settings.MUSIC_WIDGET_MIX_SETTINGS` — настройки Origin Player;
- `exec-out screencap -p > shot.png` — скриншот экрана;
- `logcat -s LaneIsland` — журнал моста.

## Идеи на будущее

- Проверить вариант `soundcloud` на Global (запасной, если стоит настоящий Poweramp).
- Проверить, нужны ли ещё лайк и повтор в острове: сейчас свои кнопки источника не переносятся.
- Если перемотка не работает: искать способ передать позицию в SkLane (медиа-клавишей это не сделать).
