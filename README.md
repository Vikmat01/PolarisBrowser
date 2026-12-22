<p align="center">
  <img src="docs/banner.png" alt="Polaris Browser" width="100%">
</p>

<p align="center">
  <a href="https://github.com/Vikmat01/PolarisBrowser/releases/latest"><img src="https://img.shields.io/github/v/release/Vikmat01/PolarisBrowser?style=for-the-badge&color=4c7dff&label=версия" alt="Версия"></a>
  <a href="https://github.com/Vikmat01/PolarisBrowser/releases"><img src="https://img.shields.io/github/downloads/Vikmat01/PolarisBrowser/total?style=for-the-badge&color=2ef2b0&label=загрузки" alt="Загрузки"></a>
  <img src="https://img.shields.io/badge/Android-10%2B-3fc8ff?style=for-the-badge&logo=android&logoColor=white" alt="Android 10+">
  <img src="https://img.shields.io/badge/Kotlin-100%25-9b6bff?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin">
  <a href="LICENSE"><img src="https://img.shields.io/badge/лицензия-GPL--3.0-f5b400?style=for-the-badge" alt="GPL-3.0"></a>
</p>

<p align="center">
  <a href="https://github.com/Vikmat01/PolarisBrowser/releases/latest"><b>⬇ Скачать последнюю версию</b></a>
</p>

---

<p align="center">
  <img src="docs/screens.png" alt="Экраны Polaris Browser" width="100%">
</p>

## ✨ Возможности

| | |
|---|---|
| 🔮 **Жидкое стекло** | Нижняя панель и меню преломляют страницу под собой, блик следует за пальцем. Три режима: прозрачное, матовое, плотное |
| 🌌 **Живая главная** | Плывущее северное сияние и мерцающие звёзды или своё фото с медленным наплывом |
| 🎨 **Оформление** | Восемь цветов, светлая и тёмная тема, автоматически по восходу и закату |
| 🛡 **Без рекламы** | EasyList + RuAdList, скрытие пустых рекламных блоков, исключения для сайтов, блокировка всплывающих окон |
| 🕶 **Инкогнито** | Отдельный профиль, данные стираются при закрытии, скриншоты и запись экрана заблокированы |
| 🧩 **Расширения** | Юзерскрипты (совместимость с Tampermonkey) и стили (`.user.css`) с Greasy Fork и UserStyles.world |
| 📖 **Режим чтения** | Чистый текст статьи, размер шрифта, сепия и тёмная тема |
| 🎬 **Видео** | Скорость, жесты яркости и громкости, «картинка в картинке», свой плеер для mp4 / m3u8 |
| 🔄 **Автообновления** | Браузер сам находит новый релиз здесь и предлагает установить |

## 📲 Установка

1. Скачайте `PolarisBrowser-x.y.apk` из [последнего релиза](https://github.com/Vikmat01/PolarisBrowser/releases/latest).
2. Разрешите установку из браузера или файлового менеджера, если Android спросит.
3. Дальше обновления приходят сами (Настройки → «О приложении»).

Нужен Android 10 или новее. Стекло-линза работает на Android 13+, на более старых версиях панель матовая.

## 🛠 Сборка

```bash
./gradlew assembleRelease
```

Без `keystore.properties` релиз подписывается отладочным ключом. Для своей подписи положите в корень проекта `keystore.properties`:

```properties
storeFile=polaris.jks
storePassword=…
keyAlias=…
keyPassword=…
```

## 📄 Лицензия

Polaris Browser распространяется по лицензии [GNU GPL v3](LICENSE). Код можно изучать, менять и распространять, но изменённые версии тоже должны оставаться открытыми под GPL-3.0.

Режим чтения использует [Readability.js](https://github.com/mozilla/readability) от Mozilla (Apache-2.0).

В приложении откройте «Настройки → О приложении → Лицензии открытого ПО». Все документы доступны без подключения к сети.

- [Авторы, компоненты и фильтры](THIRD_PARTY_NOTICES.md)
- [Происхождение материалов](ASSETS.md)
- [Версии зависимостей](licenses/dependencies.txt) и [Apache License 2.0](licenses/Apache-2.0.txt)

При сборке задача `./gradlew :app:verifyLicenses` сверяет модули и версии из `releaseRuntimeClasspath` с проверенным перечнем. При расхождении проверьте лицензию и уведомления в исходном проекте, POM (включая родительский), AAR или JAR. Обновите перечень и документы. Если появилась новая лицензия, добавьте её текст, пункт в разделе лицензий и поддержку в проверке. Сверка версий сама по себе не проверяет правомерность использования кода и графики.

### Каналы обновлений

Обе версии собираются через `assembleRelease` из общего проекта с одним идентификатором приложения и сертификатом. Каждая публикация требует нового, строго возрастающего `versionCode` для обоих каналов. Например, после `2.32-debug.1` (47) можно выпустить `2.32-debug.2` (48), затем `2.32` (49).

- Теги вида `v2.32` публикуются как Stable с пометкой Latest.
- Теги вида `v2.32-debug.1` публикуются как публичные Pre-release без пометки Latest. Для получения таких обновлений отключите «Только стабильные обновления» и подтвердите выбор. Старые версии без переключателя требуют ручной установки первой тестовой версии.
- Возврат на стабильный канал не переустанавливает приложение. Браузер предложит следующую более новую стабильную версию.

Изменение файлов `release-notes/` в `main` запускает публикацию. Проверяйте версии и заметки в рабочей ветке до слияния.
