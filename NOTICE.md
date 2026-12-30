# Происхождение и лицензии

- [ZXing Core 3.5.3](https://github.com/zxing/zxing/tree/zxing-3.5.3/core), Apache-2.0. Генерация и распознавание QR-кодов выполняются на телефоне. Неизменённый архив исходников из Maven Central: `third_party/zxing/core-3.5.3-sources.jar`. Контрольная сумма проверяется в `tools/build.py`; уведомление и лицензия входят в APK.

- [Roboto](https://github.com/google/fonts/tree/main/ofl/roboto) и [Roboto Mono](https://github.com/google/fonts/tree/main/ofl/robotomono), Google Fonts, SIL OFL 1.1. Неизменённые TTF с переменной насыщенностью. Уведомления и лицензии: `assets/licenses/Roboto-OFL.txt` и `assets/licenses/RobotoMono-OFL.txt`.

- [Google Material Icons Round](https://github.com/google/material-design-icons/tree/10ecc14790612ca8fd164e3f4ffe9c16fc50d5b7/src): Apache-2.0. Значки для элементов управления преобразованы из 24px SVG в Android VectorDrawable, цвет задаётся темой MOTE.

- [Значок OpenCode](https://github.com/anomalyco/opencode/blob/09dfb83c19f82aed263d667acaa94343b61feee4/packages/ui/src/assets/favicon/apple-touch-icon-v3.png): исходный PNG из проекта OpenCode, MIT, © 2025 opencode. Файл `res/drawable-nodpi/opencode.png`.
- [Debian Open Use Logo](https://www.debian.org/logos/openlogo-nd-100.png): © 1999 Software in the Public Interest, Inc., [CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0/), без изменений. Файл `res/drawable-nodpi/debian.png`.
- Значки установленных на устройстве приложений предоставляет Android. Они не включаются в APK.

OpenCode 2.7.0 — отдельная загрузка с npm по подтверждению. Архивы и программа
не входят в APK и ZIP исходников. Уведомление MIT в `assets/licenses/OpenCode-NOTICE.txt`;
release, npm-подписи, хэши и способ установки описаны в [docs/OPENCODE.md](docs/OPENCODE.md).

Optional rootfs — Debian bookworm-slim / debuerreotype 20261218, источник Docker
Official Images. Он не встроен в APK/source ZIP и скачивается с отдельного
согласия. Пакеты имеют собственные лицензии в `/usr/share/doc/*/copyright`;
закреплённые commit/SHA-256, metadata, source snapshot references и границы
доверия — `third_party/rootfs/PROVENANCE.md`. Уведомление доступно в настройках.

Оболочка Mobile Terminal написана заново с помощью ИИ. Начиная с 0.2.0 в APK включены исходные компоненты `terminal-emulator` и `terminal-view` из Termux, а также собранная нами JNI-библиотека PTY. Добавлены собранные из исходников PRoot/loader с talloc и android-shmem. Само приложение Termux и его bootstrap не требуются. Код и ресурсы Omalauncher не включены.

`tools/build.py` перенесён из прежнего созданного в этой беседе черновика PocketWorkbench и адаптирован; Android-реализация старого черновика не переносилась. SDK-кэш переиспользуется для экономии времени и трафика.

Ранее изучалась публичная документация https://github.com/SimonSchubert/omalauncher для понимания архитектуры. Это справка, не зависимость или заявление о совместимости.

Termux: https://github.com/termux/termux-app, tag `v0.118.0`, commit `6e2689f55295fa444be8ac8592c527c2c5ef3253`. Репозиторий распространяется по GPL-3.0-only с Apache-2.0 исключениями; исходные уведомления сохранены. Лицензии, происхождение и локальные изменения: `third_party/termux/PROVENANCE.md`. Полные тексты также включены в `assets/licenses` APK. Сборка с этими компонентами распространяется с соблюдением GPLv3. Исходники опубликованных версий доступны по тегам GitHub, без ключа подписи. Локальный архив: `dist/MobileTerminal-1.0.0-source.zip`.

JUnit 4.13.2 (EPL-1.0) и Hamcrest 1.3 (BSD-3-Clause) загружаются только для host-тестов, в APK и архив исходников не включены.

PRoot Android fork: commit `2977dee280e8f58643c53b3eb3d93fdf98a668e8`, GPL-2.0-or-later; talloc 2.4.3, LGPL-3.0-or-later; libandroid-shmem 0.7, BSD-3-Clause. Комбинированный PRoot/talloc распространяется по GPLv3 с сохранением исходных уведомлений. Полные исходные архивы и локальные адаптации предоставляются вместе с приложением в source ZIP. Закреплённые URL/SHA-256, лицензии, ограничения и изменения: `third_party/runtime/PROVENANCE.md`; тексты включены в APK и доступны через настройки.

Google Android SDK и JDK используются как локальные инструменты сборки, в APK не распространяются. Их условия определяются правообладателями.

Проверочный rootfs Ubuntu Base 24.04.4 не включён в APK/архив исходников. При явном согласии пользователя приложение скачивает официальный архив Canonical и проверяет закреплённый SHA-256. Происхождение, контрольные суммы и ограничения: `docs/LINUX-RUNTIME.md`. Лицензии входящих в Ubuntu пакетов находятся в самом rootfs; не приписывать единую лицензию всему образу. Выбор окончательного дистрибутива остаётся открытым.
