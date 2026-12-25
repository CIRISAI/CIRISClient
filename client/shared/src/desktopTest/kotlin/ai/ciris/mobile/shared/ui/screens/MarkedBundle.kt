package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.LocalizationResourceLoader
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

/**
 * The English bundle with every letter of its sentences turned into another alphabet's, written into [home]: a Latin word left
 * on a page that is drawn with it is written in code, and is English for everybody.
 */
internal fun markedBundle(home: File, storage: SecureStorage): LocalizationManager {
    fun turned(e: JsonElement): JsonElement = when (e) {
        is JsonObject -> JsonObject(e.mapValues { turned(it.value) })
        is JsonPrimitive -> if (!e.isString) e else JsonPrimitive(
            // The name of what a sentence is filled with stays.
            Regex("""\{\w+\}|[^{]+|\{""").findAll(e.content).joinToString("") {
                if (it.value.startsWith("{") && it.value.endsWith("}")) it.value else it.value.replace(Regex("[A-Za-z]"), "ж")
            },
        )
        else -> e
    }
    val english = LocalizationManager::class.java.classLoader.getResource("localization/en.json")!!.readText()
    home.mkdirs()
    File(home, "en.json").writeText(turned(Json.parseToJsonElement(english)).toString())
    FirstRunKit.english // read before the loader is pointed elsewhere, because it is kept for every other test
    LocalizationResourceLoader.init(home)
    return LocalizationManager(CoroutineScope(Dispatchers.Default), storage, LocalizationResourceLoader())
        .also { runBlocking { it.initialize() } }
        .also { LocalizationResourceLoader.init(File(home, "none")) }
}
