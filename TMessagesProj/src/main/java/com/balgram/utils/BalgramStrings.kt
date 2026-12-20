package com.balgram.utils

import androidx.annotation.StringRes
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.LocaleController
import org.telegram.messenger.R
import java.util.Locale

/**
 * Resolves balGram strings strictly according to Telegram's active in-app language.
 *
 * Because TMessagesProj/build.gradle sets `localeFilters += ["zz"]`, AGP strips
 * `values-ru/` XML resources from the packaged APK. Keeping explicit RU/EN tables
 * here guarantees correct instant switching with zero changes to build.gradle.
 */
object BalgramStrings {

    @JvmStatic
    fun isRussian(): Boolean {
        val code = resolveLanguageCode()
        return code == "ru" || code.startsWith("ru-") || code.startsWith("ru_")
    }

    @JvmStatic
    fun get(@StringRes resId: Int): String {
        val table = if (isRussian()) RU else EN
        table[resId]?.let { return it }
        EN[resId]?.let { return it }
        return try {
            ApplicationLoader.applicationContext?.getString(resId) ?: ""
        } catch (_: Throwable) {
            ""
        }
    }

    private fun resolveLanguageCode(): String {
        try {
            val lc = LocaleController.getInstance()
            val info = lc.currentLocaleInfo
            if (info != null) {
                val candidates = arrayOf(info.shortName, info.baseLangCode, info.pluralLangCode)
                for (c in candidates) {
                    val v = c?.trim()?.lowercase(Locale.ROOT)
                    if (!v.isNullOrEmpty()) return v
                }
            }
            lc.currentLocale?.language?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }?.let {
                return it
            }
        } catch (_: Throwable) {
        }
        return Locale.getDefault().language.lowercase(Locale.ROOT)
    }

    private val RU: Map<Int, String> = mapOf(
        R.string.BalgramPreferences to "Настройки balGram",
        R.string.BalgramBypass to "Обход блокировок",
        R.string.TgWsProxy to "TgWsProxy",
        R.string.TgWsProxyEnable to "Включить обход блокировок",
        R.string.TgWsProxyCurrentConfig to "Текущая конфигурация",
        R.string.TgWsProxyConnected to "Telegram подключён",
        R.string.TgWsProxyWaitingConnection to "Ожидание подключения",
        R.string.TgWsProxySections to "Разделы",
        R.string.TgWsProxySectionConnection to "Подключение",
        R.string.TgWsProxySectionConnectionSub to "Порт, IP, размер WS-пула",
        R.string.TgWsProxySectionRoutes to "Маршруты",
        R.string.TgWsProxySectionRoutesSub to "Wi-Fi, мобильная сеть, резервные маршруты",
        R.string.TgWsProxySectionCloudflare to "Cloudflare",
        R.string.TgWsProxySectionCloudflareSub to "Прокси-домены и Worker",
        R.string.TgWsProxySectionDiagnostics to "Диагностика и логи",
        R.string.TgWsProxySectionDiagnosticsSub to "Проверка соединения, журнал работы, экспорт",
        R.string.TgWsProxyStatus to "Статус",
        R.string.TgWsProxyReconnect to "Переподключиться",
        R.string.TgWsProxyReconnecting to "Переподключение…",
        R.string.TgWsProxyInfo to "Встроенный локальный MTProto-прокси поверх WebSocket. Работает внутри balGram и не изменяет ваш список прокси.",
        R.string.TgWsProxyStateStopped to "Выкл",
        R.string.TgWsProxyStateStarting to "Запуск…",
        R.string.TgWsProxyStateRunning to "Работает",
        R.string.TgWsProxyStatePaused to "Пауза",
        R.string.TgWsProxyStateError to "Ошибка",
        R.string.TgWsProxyStateUnavailable to "Недоступно",
        R.string.TgWsProxyListenIp to "IP-адрес",
        R.string.TgWsProxyListenPort to "Порт",
        R.string.TgWsProxyPortAuto to "0 — автоподбор свободного порта",
        R.string.TgWsProxyWsPoolSize to "Размер WS-пула",
        R.string.TgWsProxyConnectionInfo to "Изменения применяются автоматически. Если порт 1443 занят, прокси сам выберет свободный локальный порт.",
        R.string.TgWsProxyRouteMode to "Режим маршрутизации",
        R.string.TgWsProxyRouteAuto to "Авто",
        R.string.TgWsProxyRouteCloudflare to "Cloudflare",
        R.string.TgWsProxyRouteDirect to "Прямой WSS",
        R.string.TgWsProxyWifiProfile to "Профиль Wi-Fi",
        R.string.TgWsProxyMobileProfile to "Профиль мобильной сети",
        R.string.TgWsProxyPresetDefault to "По умолчанию (WSS → CF → TCP)",
        R.string.TgWsProxyPresetCfFirst to "Cloudflare первым (CF → WSS → TCP)",
        R.string.TgWsProxyPresetCfOnly to "Только Cloudflare",
        R.string.TgWsProxyPresetWssOnly to "Только прямой WSS",
        R.string.TgWsProxyTcpFallback to "Резервный TCP",
        R.string.TgWsProxyTcpFallbackSub to "Пробовать прямое TCP-подключение к DC Telegram, если WebSocket недоступен",
        R.string.TgWsProxyRoutesInfo to "Раздельные профили для Wi-Fi и мобильной сети используются в режиме «Авто» и переключаются при смене типа сети.",
        R.string.TgWsProxyCustomCf to "Свой домен / Worker",
        R.string.TgWsProxyCustomCfDefault to "По умолчанию (Flowseal)",
        R.string.TgWsProxyCustomCfHint to "Домены через запятую (example.com) или URL Worker (https://….workers.dev). Оставьте пустым для списка Flowseal.",
        R.string.TgWsProxyResetCustomCf to "Сбросить свой домен",
        R.string.TgWsProxyDomainsCache to "Кэш доменов",
        R.string.TgWsProxyDomainsEmpty to "Используется встроенный резервный список",
        R.string.TgWsProxySave to "Сохранить",
        R.string.TgWsProxyCancel to "Отмена",
        R.string.TgWsProxyUpdateDomains to "Обновить список доменов",
        R.string.TgWsProxyUpdatingDomains to "Обновление списка доменов…",
        R.string.TgWsProxyDomainsUpdated to "Список доменов обновлён",
        R.string.TgWsProxyDomainsUpdateFailed to "Не удалось обновить список доменов",
        R.string.TgWsProxyDomainsCount to "В кэше",
        R.string.TgWsProxyCloudflareInfo to "Если свой домен не задан, используются домены из кэша Flowseal (и встроенный резервный список при первом запуске).",
        R.string.TgWsProxyTelegramProxySettings to "Настройки прокси Telegram",
        R.string.TgWsProxyTechDetails to "Технические сведения",
        R.string.TgWsProxyCheckConnection to "Проверить соединение",
        R.string.TgWsProxyCheckOk to "Локальный порт доступен",
        R.string.TgWsProxyCheckFailed to "Локальный порт недоступен",
        R.string.TgWsProxyLogs to "Журнал работы",
        R.string.TgWsProxyLogsEmpty to "Записей пока нет.",
        R.string.TgWsProxyCopyLog to "Копировать",
        R.string.TgWsProxyLogCopied to "Лог скопирован в буфер обмена",
        R.string.TgWsProxyExportLog to "Экспорт",
        R.string.TgWsProxyExportFailed to "Не удалось экспортировать лог",
        R.string.TgWsProxyClearLog to "Очистить лог",
        R.string.TgWsProxyLogCleared to "Журнал очищен",
        R.string.TgWsProxyFooter to "На основе TgWsProxy Android 1.11.10 от Regstar2 (GPLv3). При обновлении список доменов загружается из репозитория Flowseal на GitHub. Обычный прокси Telegram имеет приоритет.",
        R.string.BalgramAppName to "balGram",
        R.string.BalgramTagline to "Ваш мессенджер. Ваши правила.",
        R.string.BalgramCategoryMain to "Основные",
        R.string.BalgramCategoryExtra to "Дополнительно",
        R.string.BalgramCategoryInfo to "Информация",
        R.string.BalgramGeneralSub to "Перевод, загрузки и подключение",
        R.string.BalgramAppearanceSub to "Темы, шрифты и интерфейс",
        R.string.BalgramChatsTitle to "Чаты и медиа",
        R.string.BalgramChatsSub to "Сообщения, медиа и жесты",
        R.string.BalgramBypassEnabled to "Включён",
        R.string.BalgramBypassDisabled to "Выключен",
        R.string.BalgramPluginsSub to "Управление Python-плагинами",
        R.string.BalgramExteraSub to "Другое и системные параметры",
        R.string.BalgramInfoSub to "О приложении и версии",
        R.string.BalgramInfoTitle to "О balGram",
        R.string.BalgramInfoSection to "О форке",
        R.string.BalgramInfoVersion to "Версия сборки",
        R.string.BalgramInfoBase to "База",
        R.string.BalgramInfoBaseValue to "exteraGram (full)",
        R.string.BalgramInfoDescription to "balGram — форк exteraGram со встроенным обходом блокировок TgWsProxy и дополнительными функциями приватности.",
        R.string.BalgramInfoLinksSection to "Обновления и ссылки",
        R.string.BalgramInfoCheckUpdates to "Обновления",
        R.string.BalgramInfoCheckUpdatesSub to "Раздел в разработке",
        R.string.BalgramInfoSource to "Исходный код и ссылки",
        R.string.BalgramInfoSourceSub to "Ссылки появятся позже",
        R.string.BalgramResetSettings to "Сбросить настройки balGram",
        R.string.BalgramResetSettingsConfirm to "Сбросить все настройки balGram (включая параметры TgWsProxy) к значениям по умолчанию?",
        R.string.BalgramResetSettingsDone to "Настройки balGram сброшены",
        R.string.BalgramAppIconDefault to "Базовая",
        R.string.BalgramAppIconWinter to "Зимняя",
        R.string.BalgramAppIconAmongUs to "Among Us",
        R.string.BalgramAppIconRdr2 to "RDR2",
        R.string.BalgramAppIconGta6 to "GTA 6",
        R.string.BalgramAppIconNasa to "NASA",
        R.string.BalgramAppIconGoogle to "Google",
        R.string.BalgramAppIconGoogle26 to "Google '26",
        R.string.BalgramAppIconCyberpunk to "Киберпанк",
        R.string.BalgramAppIconSunset to "Закат",
        R.string.BalgramAppIconAmethyst to "Аметист",
    )

    private val EN: Map<Int, String> = mapOf(
        R.string.BalgramPreferences to "balGram Settings",
        R.string.BalgramBypass to "Censorship bypass",
        R.string.TgWsProxy to "TgWsProxy",
        R.string.TgWsProxyEnable to "Enable censorship bypass",
        R.string.TgWsProxyCurrentConfig to "Current configuration",
        R.string.TgWsProxyConnected to "Telegram connected",
        R.string.TgWsProxyWaitingConnection to "Waiting for connection",
        R.string.TgWsProxySections to "Sections",
        R.string.TgWsProxySectionConnection to "Connection",
        R.string.TgWsProxySectionConnectionSub to "Port, IP, WS pool size",
        R.string.TgWsProxySectionRoutes to "Routes",
        R.string.TgWsProxySectionRoutesSub to "Wi-Fi, mobile data, fallback routes",
        R.string.TgWsProxySectionCloudflare to "Cloudflare",
        R.string.TgWsProxySectionCloudflareSub to "Proxy domains and Worker",
        R.string.TgWsProxySectionDiagnostics to "Diagnostics & logs",
        R.string.TgWsProxySectionDiagnosticsSub to "Connection check, runtime log, export",
        R.string.TgWsProxyStatus to "Status",
        R.string.TgWsProxyReconnect to "Reconnect",
        R.string.TgWsProxyReconnecting to "Reconnecting…",
        R.string.TgWsProxyInfo to "Built-in local MTProto-to-WebSocket proxy inside balGram. Your saved proxy list stays unchanged.",
        R.string.TgWsProxyStateStopped to "Off",
        R.string.TgWsProxyStateStarting to "Starting…",
        R.string.TgWsProxyStateRunning to "Running",
        R.string.TgWsProxyStatePaused to "Paused",
        R.string.TgWsProxyStateError to "Error",
        R.string.TgWsProxyStateUnavailable to "Unavailable",
        R.string.TgWsProxyListenIp to "Listen IP",
        R.string.TgWsProxyListenPort to "Port",
        R.string.TgWsProxyPortAuto to "0 — pick a free port automatically",
        R.string.TgWsProxyWsPoolSize to "WS pool size",
        R.string.TgWsProxyConnectionInfo to "Changes apply automatically. If port 1443 is busy, the proxy picks a free local port.",
        R.string.TgWsProxyRouteMode to "Route mode",
        R.string.TgWsProxyRouteAuto to "Auto",
        R.string.TgWsProxyRouteCloudflare to "Cloudflare",
        R.string.TgWsProxyRouteDirect to "Direct WSS",
        R.string.TgWsProxyWifiProfile to "Wi-Fi profile",
        R.string.TgWsProxyMobileProfile to "Mobile data profile",
        R.string.TgWsProxyPresetDefault to "Default (WSS → CF → TCP)",
        R.string.TgWsProxyPresetCfFirst to "Cloudflare first (CF → WSS → TCP)",
        R.string.TgWsProxyPresetCfOnly to "Cloudflare only",
        R.string.TgWsProxyPresetWssOnly to "Direct WSS only",
        R.string.TgWsProxyTcpFallback to "TCP fallback",
        R.string.TgWsProxyTcpFallbackSub to "Try direct TCP to Telegram DC when WebSocket fails",
        R.string.TgWsProxyRoutesInfo to "Separate Wi-Fi and mobile profiles apply in Auto mode and switch automatically on network changes.",
        R.string.TgWsProxyCustomCf to "Custom domain / Worker",
        R.string.TgWsProxyCustomCfDefault to "Default (Flowseal)",
        R.string.TgWsProxyCustomCfHint to "Comma-separated domains (example.com) or Worker URL (https://….workers.dev). Leave blank to use the Flowseal list.",
        R.string.TgWsProxyResetCustomCf to "Reset custom domain",
        R.string.TgWsProxyDomainsCache to "Domain cache",
        R.string.TgWsProxyDomainsEmpty to "Using built-in fallback list",
        R.string.TgWsProxySave to "Save",
        R.string.TgWsProxyCancel to "Cancel",
        R.string.TgWsProxyUpdateDomains to "Update domain list",
        R.string.TgWsProxyUpdatingDomains to "Updating domain list…",
        R.string.TgWsProxyDomainsUpdated to "Domain list updated",
        R.string.TgWsProxyDomainsUpdateFailed to "Failed to update domain list",
        R.string.TgWsProxyDomainsCount to "Cached",
        R.string.TgWsProxyCloudflareInfo to "When no custom domain is set, domains from the Flowseal cache (or built-in fallback list) are used.",
        R.string.TgWsProxyTelegramProxySettings to "Telegram proxy settings",
        R.string.TgWsProxyTechDetails to "Technical details",
        R.string.TgWsProxyCheckConnection to "Check connection",
        R.string.TgWsProxyCheckOk to "Local port is reachable",
        R.string.TgWsProxyCheckFailed to "Local port is unreachable",
        R.string.TgWsProxyLogs to "Runtime log",
        R.string.TgWsProxyLogsEmpty to "No log entries yet.",
        R.string.TgWsProxyCopyLog to "Copy",
        R.string.TgWsProxyLogCopied to "Log copied to clipboard",
        R.string.TgWsProxyExportLog to "Export",
        R.string.TgWsProxyExportFailed to "Failed to export log",
        R.string.TgWsProxyClearLog to "Clear log",
        R.string.TgWsProxyLogCleared to "Log cleared",
        R.string.TgWsProxyFooter to "Based on TgWsProxy Android 1.11.10 by Regstar2 (GPLv3). When updating, the domain list is fetched from the Flowseal repository on GitHub. Standard Telegram proxy takes priority.",
        R.string.BalgramAppName to "balGram",
        R.string.BalgramTagline to "Your messenger. Your rules.",
        R.string.BalgramCategoryMain to "Main",
        R.string.BalgramCategoryExtra to "Extra",
        R.string.BalgramCategoryInfo to "Information",
        R.string.BalgramGeneralSub to "Translation, downloads and connection",
        R.string.BalgramAppearanceSub to "Themes, fonts and interface",
        R.string.BalgramChatsTitle to "Chats and media",
        R.string.BalgramChatsSub to "Messages, media and gestures",
        R.string.BalgramBypassEnabled to "Enabled",
        R.string.BalgramBypassDisabled to "Disabled",
        R.string.BalgramPluginsSub to "Manage Python plugins",
        R.string.BalgramExteraSub to "Other and system settings",
        R.string.BalgramInfoSub to "About app and version",
        R.string.BalgramInfoTitle to "About balGram",
        R.string.BalgramInfoSection to "Fork information",
        R.string.BalgramInfoVersion to "Build version",
        R.string.BalgramInfoBase to "Base",
        R.string.BalgramInfoBaseValue to "exteraGram (full)",
        R.string.BalgramInfoDescription to "balGram is a custom fork of exteraGram with built-in TgWsProxy censorship bypass and upcoming privacy enhancements.",
        R.string.BalgramInfoLinksSection to "Updates and links",
        R.string.BalgramInfoCheckUpdates to "Updates",
        R.string.BalgramInfoCheckUpdatesSub to "Coming soon",
        R.string.BalgramInfoSource to "Source code & links",
        R.string.BalgramInfoSourceSub to "Links will be added later",
        R.string.BalgramResetSettings to "Reset balGram settings",
        R.string.BalgramResetSettingsConfirm to "Reset all balGram settings (including TgWsProxy configuration) to defaults?",
        R.string.BalgramResetSettingsDone to "balGram settings have been reset",
        R.string.BalgramAppIconDefault to "Default",
        R.string.BalgramAppIconWinter to "Winter",
        R.string.BalgramAppIconAmongUs to "Among Us",
        R.string.BalgramAppIconRdr2 to "RDR2",
        R.string.BalgramAppIconGta6 to "GTA 6",
        R.string.BalgramAppIconNasa to "NASA",
        R.string.BalgramAppIconGoogle to "Google",
        R.string.BalgramAppIconGoogle26 to "Google '26",
        R.string.BalgramAppIconCyberpunk to "Cyberpunk",
        R.string.BalgramAppIconSunset to "Sunset",
        R.string.BalgramAppIconAmethyst to "Amethyst",
    )
}
