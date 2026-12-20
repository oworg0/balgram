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
        R.string.TgWsProxyStatus to "Статус",
        R.string.TgWsProxyReconnect to "Переподключиться",
        R.string.TgWsProxyReconnecting to "Переподключение TgWsProxy…",
        R.string.TgWsProxyInfo to "Встроенный локальный MTProto-прокси поверх WebSocket. Работает внутри balGram и не изменяет ваш список прокси.",
        R.string.TgWsProxyStateStopped to "Выкл",
        R.string.TgWsProxyStateStarting to "Запуск…",
        R.string.TgWsProxyStateRunning to "Работает",
        R.string.TgWsProxyStatePaused to "Пауза",
        R.string.TgWsProxyStateError to "Ошибка",
        R.string.TgWsProxyStateUnavailable to "Недоступно",
        R.string.TgWsProxyRouteMode to "Маршрут",
        R.string.TgWsProxyRouteAuto to "Авто",
        R.string.TgWsProxyRouteCloudflare to "Cloudflare",
        R.string.TgWsProxyRouteDirect to "Прямой WSS",
        R.string.TgWsProxyCustomCf to "Свой домен / Worker Cloudflare",
        R.string.TgWsProxyCustomCfDefault to "По умолчанию (Flowseal)",
        R.string.TgWsProxyCustomCfHint to "Домены через запятую (example.com) или URL Worker (https://….workers.dev). Оставьте пустым для списка Flowseal.",
        R.string.TgWsProxySave to "Сохранить",
        R.string.TgWsProxyCancel to "Отмена",
        R.string.TgWsProxyUpdateDomains to "Обновить список доменов",
        R.string.TgWsProxyUpdatingDomains to "Обновление списка доменов…",
        R.string.TgWsProxyDomainsUpdated to "Список доменов обновлён",
        R.string.TgWsProxyDomainsUpdateFailed to "Не удалось обновить список доменов",
        R.string.TgWsProxyDomainsCount to "В кэше",
        R.string.TgWsProxyTelegramProxySettings to "Настройки прокси Telegram",
        R.string.TgWsProxyLogs to "Журнал диагностики",
        R.string.TgWsProxyLogsEmpty to "Записей пока нет.",
        R.string.TgWsProxyCopyLog to "Скопировать лог",
        R.string.TgWsProxyLogCopied to "Лог скопирован в буфер обмена",
        R.string.TgWsProxyClearLog to "Очистить лог",
        R.string.TgWsProxyLogCleared to "Журнал очищен",
        R.string.TgWsProxyFooter to "На основе TgWsProxy Android 1.11.10 от Regstar2 (GPLv3). При обновлении список доменов загружается из репозитория Flowseal на GitHub. Обычный прокси Telegram имеет приоритет.",
    )

    private val EN: Map<Int, String> = mapOf(
        R.string.BalgramPreferences to "balGram Settings",
        R.string.BalgramBypass to "Censorship bypass",
        R.string.TgWsProxy to "TgWsProxy",
        R.string.TgWsProxyEnable to "Enable censorship bypass",
        R.string.TgWsProxyStatus to "Status",
        R.string.TgWsProxyReconnect to "Reconnect",
        R.string.TgWsProxyReconnecting to "Reconnecting TgWsProxy…",
        R.string.TgWsProxyInfo to "Built-in local MTProto-to-WebSocket proxy inside balGram. Your saved proxy list stays unchanged.",
        R.string.TgWsProxyStateStopped to "Off",
        R.string.TgWsProxyStateStarting to "Starting…",
        R.string.TgWsProxyStateRunning to "Running",
        R.string.TgWsProxyStatePaused to "Paused",
        R.string.TgWsProxyStateError to "Error",
        R.string.TgWsProxyStateUnavailable to "Unavailable",
        R.string.TgWsProxyRouteMode to "Route mode",
        R.string.TgWsProxyRouteAuto to "Auto",
        R.string.TgWsProxyRouteCloudflare to "Cloudflare",
        R.string.TgWsProxyRouteDirect to "Direct WSS",
        R.string.TgWsProxyCustomCf to "Custom Cloudflare domain / Worker",
        R.string.TgWsProxyCustomCfDefault to "Default (Flowseal)",
        R.string.TgWsProxyCustomCfHint to "Comma-separated domains (example.com) or Worker URL (https://….workers.dev). Leave blank to use the Flowseal list.",
        R.string.TgWsProxySave to "Save",
        R.string.TgWsProxyCancel to "Cancel",
        R.string.TgWsProxyUpdateDomains to "Update domain list",
        R.string.TgWsProxyUpdatingDomains to "Updating domain list…",
        R.string.TgWsProxyDomainsUpdated to "Domain list updated",
        R.string.TgWsProxyDomainsUpdateFailed to "Failed to update domain list",
        R.string.TgWsProxyDomainsCount to "Cached",
        R.string.TgWsProxyTelegramProxySettings to "Telegram proxy settings",
        R.string.TgWsProxyLogs to "Diagnostics log",
        R.string.TgWsProxyLogsEmpty to "No log entries yet.",
        R.string.TgWsProxyCopyLog to "Copy log",
        R.string.TgWsProxyLogCopied to "Log copied to clipboard",
        R.string.TgWsProxyClearLog to "Clear log",
        R.string.TgWsProxyLogCleared to "Log cleared",
        R.string.TgWsProxyFooter to "Based on TgWsProxy Android 1.11.10 by Regstar2 (GPLv3). When updating, the domain list is fetched from the Flowseal repository on GitHub. Standard Telegram proxy takes priority.",
    )
}
