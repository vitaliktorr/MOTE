# Debian: первый рабочий дистрибутив в PTY

## Что работает

Debian 12 bookworm-slim, debuerreotype 20261218 / 0.18: настоящий `/bin/sh -i`,
glibc 2.36, coreutils env/mktemp/ln, dpkg/apt в Android 10 x86_64 эмуляторе.
Доступен отдельный [OpenCode 2.7.0](OPENCODE.md); ARM64/Honor
не проверены исполнением. Никаких модельных запросов или ключей провайдеров.

Home → Linux → Установить Linux → Открыть Linux. OpenCode устанавливается отдельно до запуска оболочки.
Запуск не требует Termux, Docker, root, Shizuku или нового фонового сервиса.
`TerminalSessions` — singleton приложения с **одним активным Linux** в общем
лимите четырёх PTY. Открытие Home/Linux само ничего не скачивает/не запускает.
Переоткрытие Linux возвращает ту же сессию, PID и экран, а не второй shell.
В меню терминала можно открыть отдельный Android shell и переключать сессии.

## Источник и доверие

Rootfs — gzip-слой из debuerreotype/docker-debian-artifacts, используемый
Docker Official Images. Это не Docker daemon/VM. Консервативный baseline
bookworm/glibc 2.36 выбран для начальной совместимости, не как самый новый Debian.
Точные immutable commits, SHA-256, размеры и сохранённые upstream metadata:
`../third_party/rootfs/PROVENANCE.md`. Rootfs не включён в APK/source ZIP.
Скачивается с raw.githubusercontent.com только после согласия.

SHA совпадает с закреплённым upstream OCI manifest, но независимой
GPG/Sigstore-проверки rootfs нет. Это не выдаётся за проверку подписи Debian.
Пакетные лицензии остаются в /usr/share/doc/*/copyright; ссылки на исходные
пакеты/снимки и package manifests сохранены рядом с provenance. Уведомление
об optional rootfs доступно в настройках приложения.

## Подготовка, окружение, хранение

- Проверка SHA-256 до извлечения, bounded tar.gz/PAX/GNU, staging и атомарная
  публикация; никакие программы/скрипты rootfs при подготовке не исполняются.
- До публикации проверяются Debian/bookworm metadata, shell/env, ELF64
  little-endian и native shell machine (AArch64 либо x86-64).
- `files/runtime/debian-bookworm-slim-20261218-{arm64,amd64}` — rootfs;
  downloads — проверенный архив. Квитанция означает подготовку, не непрерывную
  проверку целостности после пользовательских изменений.
- Старые Ubuntu-каталоги сохраняются без миграции/удаления и не считаются Debian.
  Projects/config не перезаписываются установщиком.
- Архив ≤128 МиБ, файл ≤96 МиБ, распакованные файлы/копии hardlink ≤384 МиБ,
  tar stream ≤512 МиБ, ≤30000 entries. Перед загрузкой нужно ≥640 МиБ свободно,
  перед распаковкой ≥512 МиБ; это запас, не измеренный расход RAM/размер rootfs.
- Абсолютные archive symlink переписаны внутрь rootfs; archive hardlink —
  bounded copies из-за Android SELinux. Нет device nodes/FIFO/setuid/xattrs.
- На запуске bound /dev, /proc, files/projects:/projects, cwd=/projects.
  `/usr/bin/env -i` очищает host env: guest TMPDIR=/tmp, HOME=/root, собственные
  PATH/TERM/LANG/SHELL/USER/LOGNAME. PROOT_* и host TMPDIR не попадают в программу.
- Android kernel общий. Нет обязательного desktop/systemd/локальной LLM;
  дополнительные dev-инструменты устанавливаются отдельно. Нельзя обещать
  privileged mounts, Docker, драйверы или возможности полноценной VM без root.

## DNS и пакеты

`GuestNetwork` при явном старте записывает snapshot DNS текущей Android-сети
в guest /etc/resolv.conf. Без доступных DNS shell стартует с предупреждением и
пустым snapshot, не со старым DNS и не с тайным публичным fallback. После смены
сети перезапусти Linux. Нет фонового polling или реализации Private DNS/VPN;
их политики не гарантируются. Добавлено обычное ACCESS_NETWORK_STATE.

Начальный образ не содержит curl и CA bundle. Проверенная последовательность:

```sh
apt-get -o APT::Sandbox::User=root update
DEBIAN_FRONTEND=noninteractive apt-get -o APT::Sandbox::User=root install -y --no-install-recommends ca-certificates curl
curl --fail https://deb.debian.org/debian/README
```

APT::Sandbox::User=root означает фиктивный root **в госте**, не Android root.
Все процессы остаются с UID приложения. Исходные репозитории образа используют
HTTP, но apt проверяет InRelease-подписи Debian keyring и хэши пакетов. После
установки CA проверен HTTPS с сертификатом. Нет unauthenticated/insecure flags,
отключения validity check или TLS peer verification. Пакеты из текущих
подписанных репозиториев не закреплены по версиям этим тестом.

Первый реальный apt install выявил Android SELinux-отказ при hardlink базы dpkg
status-old. Добавлен upstream `--link2symlink`; проверены ln → unlink исходного
имени → чтение оставшегося и успешная установка пакетов с maintainer scripts.
Это runtime hardlink emulation, отдельно от копирования archive hardlink.
Пакеты сетевого теста ставились **только в disposable cache**, не автоматически
в рабочий rootfs приложения. Там по-прежнему нет OpenCode/curl/CA по умолчанию.

## Остановка и безопасность

Явный stop — SIGQUIT трассировщику, не игнорируемый PRoot SIGTERM. Ownership
сохраняется до callback reaped tracer. Тайм-аут 5 с — STOP_FAILED, не ложный
успех; второй Linux до выхода запрещён. Автоматического SIGKILL нет. Close Linux
из меню и выключение ручного фонового режима тоже запрашивают managed stop.
EXITED означает выход трассировщика; уборка всех потомков проверена на эмуляторе,
но не гарантирована на неизвестном ядре Honor. Сохраняй файлы перед stop.

PRoot **не песочница**. Код гостя имеет права приложения и может обращаться к
его данным; отдельные папки не обеспечивают изоляцию. Android может убить
приложение даже с вручную включённым foreground service. После смерти процесса сессии не восстанавливаются. С 0.3.0 повторное нажатие подготовки использует Range для частичного архива; ответ 200 начинает загрузку заново. Проверяется полный SHA-256. Очистка временных файлов, удаление закреплённого OpenCode и сброс Debian доступны из Linux при остановленном госте. Подготовка не является foreground service.

## Проверки

```powershell
python tools/test_android.py --java-home <JDK17> --serial emulator-5580 --rootfs --download-rootfs
python tools/test_android.py --java-home <JDK17> --serial emulator-5580 --debian --download-rootfs --debian-network
python tools/test_linux_ui.py --serial emulator-5580 --download-rootfs
```

- **76 Android rootfs checks**: прерывание, повторный запуск, очистка и удаление с сохранением проектов, скачаны/проверены/извлечены обе архитектуры,
  без исполнения ARM64. SHA/ELF/links/permissions, неперезапись, сохранность данных.
- **38 real Debian/glibc/PTy/DNS/apt/install/HTTPS checks**, PASS на финальной APK
  и два предыдущих успешных прогона. Русский ввод, cwd/env/tmp, /dev/proc/projects,
  hardlinks, resize, exit23 и managed stop. Нет mock shell или provider calls.
- **72 offline PRoot checks**, host 23+24, terminal JUnit138, monitor17, PTY86,
  settings10, runtime consent и home/monitor4 — PASS текущего этапа.
- Полный UI-путь: prepare → отмена запуска → старт → TerminalView input → файл
  в /projects → reopen same PID → отмена stop → stop → сохранность файла.
  UI-тест оставляет rootfs только в disposable-эмуляторе. После UI отдельная
  test instrumentation проверяет и удаляет только свой UUID-файл; production
  APK не debuggable и не требует run-as. Первый вариант теста ошибочно пытался
  использовать run-as; это исправление тестового harness, не приложения.
- Сетевые instrumentation fixtures в cache удаляются после тестов. Honor,
  Samsung, ARM64 execution, OpenCode и измерения памяти гостя не выполнялись.

В следующем этапе проверены установка и TUI OpenCode, а также память процессов:
[OPENCODE.md](OPENCODE.md). Провайдеры и модельные запросы требуют отдельного разрешения.
