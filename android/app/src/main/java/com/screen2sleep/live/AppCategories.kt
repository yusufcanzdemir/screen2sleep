package com.screen2sleep.live

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Package name -> Model A category, from shared/app_categories.json ("packages"), the one mapping Python
 * and Kotlin share. A package not listed falls back to Android's own app category, then to the default.
 */
class AppCategories(
    private val context: Context,
) {
    private val spec = Json.parseToJsonElement(context.assets.open("shared/app_categories.json").bufferedReader().readText()).jsonObject
    private val default = spec.getValue("default_category").jsonPrimitive.content
    private val levels = spec.getValue("categories").jsonObject.keys
    private val byPackage: Map<String, String> =
        spec["packages"]
            ?.jsonObject
            ?.flatMap { (cat, pkgs) -> pkgs.jsonArray.map { it.jsonPrimitive.content to cat } }
            ?.toMap()
            .orEmpty()
    private val cache = HashMap<String, String>()

    fun of(packageName: String): String = cache.getOrPut(packageName) { byPackage[packageName] ?: fromAndroid(packageName) }

    private fun fromAndroid(packageName: String): String {
        val info =
            try {
                context.packageManager.getApplicationInfo(packageName, 0)
            } catch (_: PackageManager.NameNotFoundException) {
                return default
            }
        val cat =
            when (info.category) {
                ApplicationInfo.CATEGORY_GAME -> "games"
                ApplicationInfo.CATEGORY_SOCIAL, ApplicationInfo.CATEGORY_NEWS -> "social"
                ApplicationInfo.CATEGORY_VIDEO, ApplicationInfo.CATEGORY_AUDIO -> "media"
                else -> default
            }
        return if (cat in levels) cat else default
    }
}
