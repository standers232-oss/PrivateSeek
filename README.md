# PrivateSeek

Нативная модификация Android-приложения DeepSeek Chat (`com.deepseek.chat` 2.10.3 / versionCode 307)
от команды privateseek: кастомное оформление, системный промпт, анимации ИИ, «стеклянный»
интерфейс в духе Material 3 Expressive и приветственное окно Telegram-канала.

## Возможности

- **Стекло и M3 Expressive.** Полупрозрачные тональные палитры Compose-слоёв + анимированный
  ambient-фон (медленно дрейфующие радиальные световые поля из цветов активной темы) за всем
  интерфейсом: чат, drawer/список чатов, нижняя панель, меню модификации.
- **Темы.** 8 палитр (тёмные и светлые), включая «Сливу» и «Лёд», с тональной рампой
  `surfaceContainer*`, container-ролями и стеклянными alpha-каналами.
- **Меню «Оформление».** Сегментированные вкладки «Темы / Промпт» с пружинным скользящим
  индикатором, stagger-вход карточек, пружинное выделение с рисующейся галочкой, мини-превью
  чата в стекле, анимированные кнопки, счётчик и статус сохранения.
- **Печать текста.** Редактор промпта с анимированной кареткой-свечением, focus-ring и
  typewriter-раскрытием текста при первом открытии вкладки.
- **Анимации ИИ.** Индикаторы «Думает / Пишет / Ищет» и ускоренное плавное проявление
  стримингового ответа (fade 500 мс, порог слияния диапазонов 0.40).
- **Системный промпт.** Хранится в SharedPreferences (`privateseek`), добавляется к запросам
  и вырезается из истории/SSE-потока, в UI не отображается.
- **Welcome-окно.** Спокойное модальное окно Telegram-канала `@PrivateSeek_Mode` с размытым
  backdrop'ом: плоские поверхности, минимум движения (fade + scale + подъём).

## Установка

1. Скачайте `Privateseek.apk` из раздела [Releases](https://github.com/standers232-oss/PrivateSeek/releases/latest).
2. Разрешите установку из неизвестных источников и установите APK поверх предыдущей версии
   (подпись та же, данные сохраняются).
3. SHA-256 текущей сборки: `F7B04A99F36B02F61EC7DBC38A7D54FA8E6C3CFCBB34D7768739AC259217387E`.

Требования: Android 10+ (minSdk 29), arm64/armv7.

## Публикация

```powershell
$env:GITHUB_TOKEN = '...'   # или положите токен в work\.gh_token
powershell -File native_tools\publish.ps1
```

Скрипт пушит `main` и создаёт/обновляет релиз с APK.

## Структура

```
src_theme/privateseek/   Java-исходники мода (компилируются в classes4.dex)
  UiKit.java             пружины, press-эффекты, AmbientBackdropView
  TypingEditText.java    редактор с анимированной кареткой и typewriter-раскрытием
  ThemeEngine.java       палитры, темы, applyPalette/buildScheme (стекло + M3-роли)
  ThemeOverlay.java      подключение мода в MainActivity, FAB, backdrop, welcome
  ThemeActivity.java     экран «Оформление» (темы + промпт), SegmentedTabs, анимации
  ThemeCardView.java     карточка-превью темы
  WelcomeDialog.java     welcome-окно Telegram-канала
  PromptStore.java       хранилище системного промпта, apply/sanitize/strip
  AiFx.java / AiFxView.java  состояния и анимации ИИ
  LoginFilter.java       фильтр логина
native_tools/
  patch_smali.py         идемпотентные smali/манифест-патчи (хуки PromptStore, AiFx, fade)
  build_native.ps1       сборка: javac → d8 → apktool b → zipalign → apksigner
res_overlay/res/anim/    ps_activity_in.xml, ps_activity_out.xml (переходы экрана)
docs/CONTEXT.txt         журнал изменений и деталей реализации
```

## Сборка

Требуется рабочая папка `work` со скачанным и декодированным APK DeepSeek 2.10.3
(`native_decoded/`), JDK 21, Android build-tools 36.0.0 и `android.jar` API 36.

```powershell
python -X utf8 work\native_tools\patch_smali.py
powershell -NoProfile -ExecutionPolicy Bypass -File work\native_tools\build_native.ps1
```

Результат: `privateseek_native.apk` и копия `../Privateseek.apk`, подписанные ключом
`work/privateseek.keystore` (пароль/alias `privateseek`).

## Примечания

- minSdk 29, targetSdk 36, Java 8, dex min-api 29; classpath — только `android.jar`.
- API 30+/31+ вызовы защищены проверками `Build.VERSION.SDK_INT`.
- «Стекло» реализовано без захвата-блюра Compose-слоёв (риск и производительность):
  полупрозрачные палитры + анимированный фон под контентом.
- APK не размещён в репозитории; сборка воспроизводится скриптами выше.
