package com.quadrant.core.data

import com.quadrant.core.json.JSONArray
import com.quadrant.core.json.JSONObject
import com.quadrant.core.time.*

/**
 * Settings as one JSON object. Android keeps each preference in its own DataStore entry
 * (that file predates the desktop and the widgets read it directly), so this is the desktop's
 * storage — and, on both platforms, the shape a backup carries settings in.
 *
 * Unknown keys are ignored and missing ones fall back to the data class's own defaults, so a
 * backup written by an older or newer version still opens.
 */
object SettingsJson {

    fun encode(s: Settings): String = JSONObject().apply {
        put("deviceId", s.deviceId)
        put("confirmDelete", s.confirmDelete)
        put("seenGuide", s.seenGuide)
        put("onboarded", s.onboarded)
        put("userName", s.userName)
        put("userLastName", s.userLastName)
        put("themeMode", s.themeMode)
        put("palette", s.palette)
        put("calendarView", s.calendarView)
        put("widgetCalendarView", s.widgetCalendarView)
        put("notesView", s.notesView)
        put("tileLook", s.tileLook)
        put("seenVersion", s.seenVersion)
        put("icsNotice", s.icsNotice)
        put("planTomorrowAt", s.planTomorrowAt)
        put("replanWatch", s.replanWatch)
        put("briefCard", s.briefCard)
        put("helpersOff", s.helpersOff)
        put("promisesSeen", s.promisesSeen)
        put("restDays", s.restDays)
        put("carryAskedOn", s.carryAskedOn)
        put("focusDay", s.focusDay)
        put("keyVerified", s.keyVerified)
        put("pendingKey", s.pendingKey)
        put("holidayRegions", JSONArray(s.holidayRegions.toList()))
        put("defaultReminder", s.defaultReminderMin)
        put("notificationsEnabled", s.notificationsEnabled)
        put("soundEnabled", s.soundEnabled)
        put("focusLength", s.focusLengthMin)
        put("breakLength", s.breakLengthMin)
        put("focusEndAt", s.focusEndAt)
        put("focusTaskId", s.focusTaskId)
        put("uiScale", s.uiScale.toDouble())
        put("font", s.font)
        put("noteFont", s.noteFont)
        put("navOrder", s.navOrder)
        put("desktopNav", s.desktopNav)
        put("desktopStyle", s.desktopStyle)
        put("pluginsOff", s.pluginsOff)
        put("touchMode", s.touchMode)
        put("claudeLink", s.claudeLink)
        put("readNotifications", s.readNotifications)
        put("phoneCalendars", s.phoneCalendars)
        put("browserLink", s.browserLink)
        put("animations", s.animations)
        put("seenTutorial", s.seenTutorial)
        put("notesAutosave", s.notesAutosave)
        put("notesOpenPreview", s.notesOpenPreview)
        put("notesCursorInBody", s.notesCursorInBody)
        put("notesScrollTopOnUncheck", s.notesScrollTopOnUncheck)
        put("allowSpeechService", s.allowSpeechService)
        put("notesDefaultColor", s.notesDefaultColor)
        put("trashKeepDays", s.trashKeepDays)
        put("morningSummary", s.morningSummary)
        put("morningSummaryTime", s.morningSummaryTime)
        put("autoBriefDays", s.autoBriefDays)
        put("autoBriefWeek", s.autoBriefWeek)
        put("moreBriefs", s.moreBriefs)
        put("imageMode", s.imageMode)
        put("matrixMode", s.matrixMode)
        put("purpose", s.purpose)
        put("plan", s.plan)
        put("licenceKey", s.licenceKey)
        put("folders", JSONArray(s.folders))
        put("freeWindowStart", s.freeWindowStart)
        put("freeAllowance", s.freeAllowance)
        put("freeUsed", s.freeUsed)
        put("quotaPlan", s.quotaPlan)
        put("savedFilters", JSONArray(SavedFilter.encodeList(s.savedFilters)))
        put("quadoProfile", s.quadoProfile)
        put("quadoHistory", JSONArray(QuadoQuery.encodeList(s.quadoHistory)))
        put("userId", s.userId)
        put("tailorAllowed", s.tailorAllowed)
        put("dayStart", s.dayStart)
        put("dayEnd", s.dayEnd)
        put("lanEnabled", s.lanEnabled)
        put("lanTrusted", JSONArray(s.lanTrusted.toList()))
        put("deviceName", s.deviceName)
        put("syncEnabled", s.syncEnabled)
        put("syncKinds", s.syncKinds)
        put("syncSince", s.syncSince)
        put("syncUrl", s.syncUrl)
        put("syncCloud", s.syncCloud)
        put("syncUser", s.syncUser)
        // Kept for the desktop's own storage; backups take these out (Content.PRIVATE_KEYS).
        put("syncPassword", s.syncPassword)
        put("lanCode", s.lanCode)
        put("lanPin", s.lanPin)
        put("syncFolder", s.syncFolder)
        put("syncTimeoutSeconds", s.syncTimeoutSeconds)
        put("syncOnStart", s.syncOnStart)
        put("syncOnChange", s.syncOnChange)
        put("syncWifiOnly", s.syncWifiOnly)
        put("syncEveryMinutes", s.syncEveryMinutes)
        put("backupEncrypt", s.backupEncrypt)
        put("backupIncludeSettings", s.backupIncludeSettings)
        put("appLock", s.appLock)
    }.toString()

    fun decode(raw: String?): Settings {
        val d = Settings()
        val o = runCatching { JSONObject(raw ?: "{}") }.getOrNull() ?: return d
        return merge(d, o)
    }

    /** Applies whatever [o] carries on top of [base], leaving anything it doesn't mention. */
    fun merge(base: Settings, o: JSONObject): Settings = base.copy(
        deviceId = o.optString("deviceId", base.deviceId),
        confirmDelete = o.optBoolean("confirmDelete", base.confirmDelete),
        seenGuide = o.optBoolean("seenGuide", base.seenGuide),
        onboarded = o.optBoolean("onboarded", base.onboarded),
        userName = o.optString("userName", base.userName),
        userLastName = o.optString("userLastName", base.userLastName),
        themeMode = o.optString("themeMode", base.themeMode),
        palette = o.optString("palette", base.palette),
        calendarView = o.optString("calendarView", base.calendarView),
        widgetCalendarView = o.optString("widgetCalendarView", base.widgetCalendarView),
        notesView = o.optString("notesView", base.notesView),
        tileLook = o.optString("tileLook", base.tileLook),
        seenVersion = o.optString("seenVersion", base.seenVersion),
        icsNotice = o.optBoolean("icsNotice", base.icsNotice),
        planTomorrowAt = o.optString("planTomorrowAt", base.planTomorrowAt),
        replanWatch = o.optBoolean("replanWatch", base.replanWatch),
        briefCard = o.optBoolean("briefCard", base.briefCard),
        helpersOff = o.optString("helpersOff", base.helpersOff),
        promisesSeen = o.optString("promisesSeen", base.promisesSeen),
        restDays = o.optString("restDays", base.restDays),
        carryAskedOn = o.optString("carryAskedOn", base.carryAskedOn),
        focusDay = o.optString("focusDay", base.focusDay),
        keyVerified = o.optString("keyVerified", base.keyVerified),
        pendingKey = o.optString("pendingKey", base.pendingKey),
        holidayRegions = o.optJSONArray("holidayRegions")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }.toSet() } ?: base.holidayRegions,
        defaultReminderMin = o.optInt("defaultReminder", base.defaultReminderMin),
        notificationsEnabled = o.optBoolean("notificationsEnabled", base.notificationsEnabled),
        soundEnabled = o.optBoolean("soundEnabled", base.soundEnabled),
        focusLengthMin = o.optInt("focusLength", base.focusLengthMin),
        breakLengthMin = o.optInt("breakLength", base.breakLengthMin),
        focusEndAt = o.optLong("focusEndAt", base.focusEndAt),
        focusTaskId = o.optString("focusTaskId", base.focusTaskId),
        uiScale = o.optDouble("uiScale", base.uiScale.toDouble()).toFloat().coerceIn(0.8f, 2f),
        font = o.optString("font", base.font),
        noteFont = o.optString("noteFont", base.noteFont),
        navOrder = o.optString("navOrder", base.navOrder),
        desktopNav = o.optString("desktopNav", base.desktopNav),
        desktopStyle = o.optString("desktopStyle", base.desktopStyle),
        pluginsOff = o.optString("pluginsOff", base.pluginsOff),
        touchMode = o.optBoolean("touchMode", base.touchMode),
        claudeLink = o.optBoolean("claudeLink", base.claudeLink),
        readNotifications = o.optBoolean("readNotifications", base.readNotifications),
        phoneCalendars = o.optBoolean("phoneCalendars", base.phoneCalendars),
        browserLink = o.optBoolean("browserLink", base.browserLink),
        animations = o.optString("animations", base.animations),
        seenTutorial = o.optBoolean("seenTutorial", base.seenTutorial),
        notesAutosave = o.optBoolean("notesAutosave", base.notesAutosave),
        notesOpenPreview = o.optBoolean("notesOpenPreview", base.notesOpenPreview),
        notesCursorInBody = o.optBoolean("notesCursorInBody", base.notesCursorInBody),
        notesScrollTopOnUncheck = o.optBoolean("notesScrollTopOnUncheck", base.notesScrollTopOnUncheck),
        allowSpeechService = o.optBoolean("allowSpeechService", base.allowSpeechService),
        notesDefaultColor = o.optString("notesDefaultColor", base.notesDefaultColor),
        trashKeepDays = o.optInt("trashKeepDays", base.trashKeepDays),
        morningSummary = o.optBoolean("morningSummary", base.morningSummary),
        morningSummaryTime = o.optString("morningSummaryTime", base.morningSummaryTime),
        autoBriefDays = o.optString("autoBriefDays", base.autoBriefDays),
        autoBriefWeek = o.optBoolean("autoBriefWeek", base.autoBriefWeek),
        moreBriefs = o.optString("moreBriefs", base.moreBriefs),
        imageMode = o.optString("imageMode", base.imageMode),
        matrixMode = o.optString("matrixMode", base.matrixMode),
        purpose = o.optString("purpose", base.purpose),
        plan = o.optString("plan", base.plan),
        licenceKey = o.optString("licenceKey", base.licenceKey),
        folders = o.optJSONArray("folders")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } } ?: base.folders,
        freeWindowStart = o.optLong("freeWindowStart", base.freeWindowStart),
        freeAllowance = o.optInt("freeAllowance", base.freeAllowance),
        freeUsed = o.optInt("freeUsed", base.freeUsed),
        quotaPlan = o.optString("quotaPlan", base.quotaPlan),
        savedFilters = o.optJSONArray("savedFilters")?.let { SavedFilter.decodeList(it.toString()) } ?: base.savedFilters,
        quadoProfile = o.optString("quadoProfile", base.quadoProfile),
        quadoHistory = o.optJSONArray("quadoHistory")?.let { QuadoQuery.decodeList(it.toString()) } ?: base.quadoHistory,
        userId = o.optString("userId", base.userId),
        tailorAllowed = o.optBoolean("tailorAllowed", base.tailorAllowed),
        dayStart = o.optString("dayStart", base.dayStart),
        dayEnd = o.optString("dayEnd", base.dayEnd),
        lanEnabled = o.optBoolean("lanEnabled", base.lanEnabled),
        lanTrusted = o.optJSONArray("lanTrusted")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: base.lanTrusted,
        deviceName = o.optString("deviceName", base.deviceName),
        syncEnabled = o.optBoolean("syncEnabled", base.syncEnabled),
        syncKinds = o.optString("syncKinds", base.syncKinds),
        syncSince = o.optLong("syncSince", base.syncSince),
        syncUrl = o.optString("syncUrl", base.syncUrl),
        // Before 7.9 every server round went to the person's own address: keep it there.
        syncCloud = if (o.has("syncCloud")) o.optBoolean("syncCloud") else o.optString("syncUrl", base.syncUrl).isBlank(),
        syncUser = o.optString("syncUser", base.syncUser),
        syncPassword = o.optString("syncPassword", base.syncPassword),
        lanCode = o.optString("lanCode", base.lanCode),
        lanPin = o.optString("lanPin", base.lanPin),
        syncFolder = o.optString("syncFolder", base.syncFolder),
        syncTimeoutSeconds = o.optInt("syncTimeoutSeconds", base.syncTimeoutSeconds),
        syncOnStart = o.optBoolean("syncOnStart", base.syncOnStart),
        syncOnChange = o.optBoolean("syncOnChange", base.syncOnChange),
        syncWifiOnly = o.optBoolean("syncWifiOnly", base.syncWifiOnly),
        syncEveryMinutes = o.optInt("syncEveryMinutes", base.syncEveryMinutes),
        backupEncrypt = o.optBoolean("backupEncrypt", base.backupEncrypt),
        backupIncludeSettings = o.optBoolean("backupIncludeSettings", base.backupIncludeSettings),
        appLock = o.optBoolean("appLock", base.appLock),
    )
}
