# Форк exteraGram (full) — balGram

## Среда
- ОС: Windows (PowerShell), локальная сборка на i5-12400F.
- База: exteraGram (редакция full, с поддержкой плагинов/Python).

## Цели по порядку
1. Добиться стабильной локальной сборки debug APK.
2. Встроить обход блокировок TgWsProxy (ориентир — архитектура Regstar2/telegram-wsp).
3. Реализовать режим призрака (перехват TLRPC-запросов на чтение, тайпинг, сторис и онлайн + переключатель в UI).

## Ограничения для агента
- Не сканировать папки `jni/`, `build/` и подмодули без прямой просьбы.
- Перед правкой кода сначала показывать короткий план.
- Не трогать несвязанные файлы и не добавлять лишние зависимости без согласования.

$env:JAVA_HOME = "C:\Users\oworg\.gradle\jdks\eclipse_adoptium-17-amd64-windows.2"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$env:CMAKE_BUILD_PARALLEL_LEVEL = "4"
.\gradlew.bat :TMessagesProj:assembleFullArm64Debug --no-daemon --console=plain --max-workers=2 "-Dorg.gradle.parallel=false" "-Dorg.gradle.jvmargs=-Xmx4096M -XX:MaxMetaspaceSize=768m -Dfile.encoding=UTF-8 -XX:+UseG1GC" "-Pkotlin.daemon.jvmargs=-Xmx2048M"