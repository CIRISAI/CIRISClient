package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.LocalizationHelper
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
import java.util.UUID

/**
 * A bundle in which no sentence has a Latin letter, in the place of the app's own while it is open. On a page drawn with it,
 * and with nothing Latin in what the page was given, a Latin word is one that is written in code: English for everybody.
 */
internal class NoLatinBundle : AutoCloseable {
    private val home = File(System.getProperty("java.io.tmpdir"), "ciris-no-latin-${UUID.randomUUID()}")
    private val before = LocalizationHelper.getManager()
    val manager: LocalizationManager

    init {
        val english = NoLatinBundle::class.java.classLoader.getResource("localization/en.json")!!.readText()
        home.mkdirs()
        File(home, "en.json").writeText(marked(Json.parseToJsonElement(english)).toString())
        FirstRunKit.english // read before the loader is pointed elsewhere, because it is kept for every other test
        LocalizationResourceLoader.init(home)
        manager = LocalizationManager(CoroutineScope(Dispatchers.Default), SecureStorage(), LocalizationResourceLoader()).also { runBlocking { it.initialize() } }
        LocalizationResourceLoader.init(File(home, "none"))
        LocalizationHelper.setManager(manager)
    }

    private fun marked(e: JsonElement): JsonElement = when (e) {
        is JsonObject -> JsonObject(e.mapValues { marked(it.value) })
        is JsonPrimitive -> if (!e.isString) e else JsonPrimitive(
            // What a sentence is filled with keeps its name
            Regex("""\{\w+\}|[^{]+|\{""").findAll(e.content).joinToString("") { if (it.value.startsWith("{") && it.value.endsWith("}")) it.value else LATIN.replace(it.value, "ж") },
        )
        else -> e
    }

    /** Of each page in [drawn], the words that are written in code. [content]: what is no word, and the same in every language. */
    fun writtenInCode(drawn: Map<String, List<String>>, content: List<String>): Map<String, List<String>> {
        // The longest first: one may be a part of another.
        val given = content.sortedByDescending { it.length }
        return drawn.mapValues { (_, said) -> said.filter { word -> LATIN.containsMatchIn(given.fold(word) { left, it -> left.replace(it, "") }) }.distinct() }
            .filterValues { it.isNotEmpty() }
    }

    /** Pages on which no word of the bundle was drawn: they were not drawn at all, and prove nothing. */
    fun notDrawn(drawn: Map<String, List<String>>): Set<String> = drawn.filterValues { said -> said.none { "ж" in it } }.keys

    override fun close() {
        LocalizationHelper.setManager(before)
        home.deleteRecursively()
    }

    private companion object {
        val LATIN = Regex("[A-Za-z]")
    }
}
